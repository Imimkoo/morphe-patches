/*
 * Copyright 2026 Ibrahim.
 */
package app.morphe.extension.shared.sources;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Merges approved provider pages into one feed/search page.
 *
 * Call from a worker thread. The caller owns and bounds the ExecutorService so network
 * concurrency cannot grow without limit. Failures are isolated per provider: a slow or
 * unavailable site must not blank the whole unified feed.
 */
public final class ExternalVideoAggregator {
    private static final int MAX_SOURCE_PAGE_SIZE = 50;
    private static final long MAX_TIMEOUT_MS = 30_000L;

    private static final class PageResult {
        final String sourceId;
        final ExternalVideoPage page;
        final Exception error;

        PageResult(String sourceId, ExternalVideoPage page, Exception error) {
            this.sourceId = sourceId;
            this.page = page;
            this.error = error;
        }
    }

    private final ExternalSourceRegistry registry;
    private final ExecutorService executor;

    public ExternalVideoAggregator(ExternalSourceRegistry registry, ExecutorService executor) {
        if (registry == null || executor == null) {
            throw new IllegalArgumentException("registry and executor are required");
        }
        this.registry = registry;
        this.executor = executor;
    }

    /** First page: pass null for cursors. Follow-up pages use the cursor map from the prior result. */
    public UnifiedVideoPage loadHomePage(
            Map<String, String> pageTokens,
            int pageSizePerSource,
            long timeoutMs
    ) {
        return aggregate(null, pageTokens, pageSizePerSource, timeoutMs);
    }

    /** Searches every approved source concurrently. */
    public UnifiedVideoPage search(
            String query,
            Map<String, String> pageTokens,
            int pageSizePerSource,
            long timeoutMs
    ) {
        if (query == null || query.trim().isEmpty()) {
            throw new IllegalArgumentException("query must not be blank");
        }
        return aggregate(query.trim(), pageTokens, pageSizePerSource, timeoutMs);
    }

    private UnifiedVideoPage aggregate(
            String query,
            Map<String, String> pageTokens,
            int requestedPageSize,
            long requestedTimeoutMs
    ) {
        if (requestedPageSize < 1 || requestedPageSize > MAX_SOURCE_PAGE_SIZE) {
            throw new IllegalArgumentException("pageSizePerSource must be between 1 and "
                    + MAX_SOURCE_PAGE_SIZE);
        }
        if (requestedTimeoutMs < 1L) {
            throw new IllegalArgumentException("timeoutMs must be positive");
        }
        final long timeoutMs = Math.min(requestedTimeoutMs, MAX_TIMEOUT_MS);

        List<ExternalVideoSource> sources = registry.getApprovedSources();
        if (pageTokens != null) {
            List<ExternalVideoSource> requested = new ArrayList<>();
            for (ExternalVideoSource source : sources) {
                if (pageTokens.containsKey(source.getSourceId())) requested.add(source);
            }
            sources = requested;
        }
        if (sources.isEmpty()) {
            return new UnifiedVideoPage(Collections.emptyList(),
                    Collections.emptyMap(), Collections.emptySet());
        }

        CompletionService<PageResult> completion = new ExecutorCompletionService<>(executor);
        Map<Future<PageResult>, String> pending = new HashMap<>();
        for (ExternalVideoSource source : sources) {
            final String sourceId = source.getSourceId();
            final String token = pageTokens == null ? null : pageTokens.get(sourceId);
            Future<PageResult> future = completion.submit(() -> {
                try {
                    ExternalVideoPage page = query == null
                            ? source.getHomePage(token, requestedPageSize)
                            : source.search(query, token, requestedPageSize);
                    return new PageResult(sourceId,
                            page == null ? ExternalVideoPage.empty() : page, null);
                } catch (Exception ex) {
                    return new PageResult(sourceId, ExternalVideoPage.empty(), ex);
                }
            });
            pending.put(future, sourceId);
        }

        List<ExternalVideo> videos = new ArrayList<>();
        Map<String, String> nextTokens = new LinkedHashMap<>();
        Set<String> failedSources = new HashSet<>();
        Set<String> seenVideoKeys = new HashSet<>();

        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        // Keep the initial count fixed: pending shrinks as results complete.
        // Using pending.size() as the loop bound silently stopped after the first result.
        final int expectedResults = pending.size();
        for (int completed = 0; completed < expectedResults; completed++) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0L) break;
            Future<PageResult> finished;
            try {
                finished = completion.poll(remaining, TimeUnit.NANOSECONDS);
                if (finished == null) break;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                break;
            }

            String sourceId = pending.remove(finished);
            try {
                PageResult result = finished.get();
                if (result.error != null) {
                    failedSources.add(result.sourceId);
                    continue;
                }
                for (ExternalVideo video : result.page.getVideos()) {
                    // A provider cannot inject cards under another provider's identity.
                    if (!result.sourceId.equals(video.getSourceId())) continue;
                    if (seenVideoKeys.add(video.getCanonicalKey())) videos.add(video);
                }
                if (result.page.hasNextPage()) {
                    nextTokens.put(result.sourceId, result.page.getNextPageToken());
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                if (sourceId != null) failedSources.add(sourceId);
                break;
            } catch (Exception failedTask) {
                if (sourceId != null) failedSources.add(sourceId);
            }
        }

        for (Map.Entry<Future<PageResult>, String> entry : pending.entrySet()) {
            entry.getKey().cancel(true);
            failedSources.add(entry.getValue());
        }

        videos.sort(Comparator.comparingLong(
                (ExternalVideo video) -> video.getPublishedAtMs() < 0L
                        ? Long.MIN_VALUE : video.getPublishedAtMs()
        ).reversed());

        return new UnifiedVideoPage(videos, nextTokens, failedSources);
    }
}
