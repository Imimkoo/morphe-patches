package app.morphe.extension.shared.adult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Bounded parallel aggregator with one total deadline and per-source failure isolation.
 * A slow provider cannot multiply the page latency by the number of registered sources.
 */
public final class AdultVideoAggregator {
    private final AdultSourceRegistry registry;
    private final ExecutorService executor;
    private final long timeoutMs;

    public AdultVideoAggregator(AdultSourceRegistry registry, ExecutorService executor) {
        this(registry, executor, 8000L);
    }

    public AdultVideoAggregator(AdultSourceRegistry registry, ExecutorService executor, long timeoutMs) {
        if (registry == null || executor == null) {
            throw new IllegalArgumentException("Registry and executor required");
        }
        this.registry = registry;
        this.executor = executor;
        this.timeoutMs = Math.max(250L, timeoutMs);
    }

    public UnifiedAdultVideoPage home(Map<String, String> cursors, int size) {
        return collect(null, cursors, size);
    }

    public UnifiedAdultVideoPage search(String query, Map<String, String> cursors, int size) {
        return query == null || query.trim().isEmpty()
                ? home(cursors, size) : collect(query.trim(), cursors, size);
    }

    private UnifiedAdultVideoPage collect(String query, Map<String, String> cursors, int size) {
        int limit = Math.max(1, Math.min(50, size));
        Map<String, String> tokens = cursors == null ? Collections.emptyMap() : cursors;
        List<AdultVideoSource> sources = registry.getEnabledSources();
        Map<String, Future<AdultVideoPage>> work = new LinkedHashMap<>();

        for (AdultVideoSource source : sources) {
            String token = tokens.getOrDefault(source.getSourceId(), "");
            work.put(source.getSourceId(), executor.submit(() ->
                    query == null
                            ? source.getHomePage(token, limit)
                            : source.search(query, token, limit)));
        }

        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        List<AdultVideo> all = new ArrayList<>();
        Map<String, String> next = new LinkedHashMap<>();
        Map<String, String> errors = new LinkedHashMap<>();

        for (AdultVideoSource source : sources) {
            String id = source.getSourceId();
            Future<AdultVideoPage> future = work.get(id);
            long remainingNanos = deadlineNanos - System.nanoTime();

            if (remainingNanos <= 0L) {
                future.cancel(true);
                errors.put(id, "Page deadline exceeded");
                registry.recordFailure(id, errors.get(id));
                continue;
            }

            try {
                AdultVideoPage page = future.get(remainingNanos, TimeUnit.NANOSECONDS);
                if (page == null) {
                    errors.put(id, "Empty provider response");
                    registry.recordFailure(id, errors.get(id));
                    continue;
                }

                for (AdultVideo video : page.getVideos()) {
                    if (video != null && id.equals(video.getSourceId())) {
                        all.add(video);
                    }
                }
                if (page.hasMore()) {
                    next.put(id, page.getNextPageToken());
                }
                registry.recordSuccess(id, System.currentTimeMillis(), "Discovery request succeeded");
            } catch (TimeoutException | CancellationException exception) {
                future.cancel(true);
                errors.put(id, "Timed out");
                registry.recordFailure(id, errors.get(id));
            } catch (ExecutionException exception) {
                Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                errors.put(id, cause.getClass().getSimpleName());
                registry.recordFailure(id, errors.get(id));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                errors.put(id, "Interrupted");
                registry.recordFailure(id, errors.get(id));
                cancelOutstanding(work);
                break;
            } catch (RuntimeException exception) {
                errors.put(id, exception.getClass().getSimpleName());
                registry.recordFailure(id, errors.get(id));
            }
        }

        Map<String, AdultVideo> unique = new LinkedHashMap<>();
        java.util.HashSet<String> canonicalUrls = new java.util.HashSet<>();
        for (AdultVideo video : all) {
            String stableId = video.getStableId();
            String canonicalUrl = video.getCanonicalUrl();
            if (unique.containsKey(stableId) || canonicalUrls.contains(canonicalUrl)) {
                continue;
            }
            unique.put(stableId, video);
            canonicalUrls.add(canonicalUrl);
        }

        List<AdultVideo> result = new ArrayList<>(unique.values());
        result.sort(Comparator.comparingLong(AdultVideo::getPublishedAtMs).reversed());
        return new UnifiedAdultVideoPage(result, next, errors);
    }

    private static void cancelOutstanding(Map<String, Future<AdultVideoPage>> work) {
        for (Future<AdultVideoPage> future : work.values()) {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
        }
    }
}
