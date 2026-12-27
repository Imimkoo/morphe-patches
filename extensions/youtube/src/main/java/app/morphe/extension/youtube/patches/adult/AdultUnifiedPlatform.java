package app.morphe.extension.youtube.patches.adult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import app.morphe.extension.shared.adult.AdultSourceRegistry;
import app.morphe.extension.shared.adult.AdultStreamCandidate;
import app.morphe.extension.shared.adult.AdultVideo;
import app.morphe.extension.shared.adult.AdultVideoAggregator;
import app.morphe.extension.shared.adult.AdultVideoSource;
import app.morphe.extension.shared.adult.UnifiedAdultVideoPage;

/** Application-scoped catalog using public-only experimental providers. */
public final class AdultUnifiedPlatform {
    private static volatile AdultUnifiedPlatform instance;

    private final AdultSourceRegistry registry = new AdultSourceRegistry();
    private final ExecutorService sourceExecutor;
    private final ExecutorService playbackExecutor;
    private final AdultVideoAggregator aggregator;
    private final Map<String, String> homePageTokens = new LinkedHashMap<>();
    private final Map<String, String> relatedPageTokens = new LinkedHashMap<>();
    private final Map<String, Map<String, String>> searchPageTokens =
            new LinkedHashMap<>(16, 0.75f, true);
    private static final int MAX_SEARCH_SESSIONS = 12;

    private AdultUnifiedPlatform() {
        for (AdultVideoSource source : AdultSourceCatalog.createInitialAdapters()) {
            registry.register(source, AdultSourceRegistry.Status.EXPERIMENTAL,
                    "Best-effort public adapter. Provider listing and playback are not certified.");
        }

        sourceExecutor = Executors.newFixedThreadPool(6, daemonFactory("Ibrahim-adult-source"));
        playbackExecutor = Executors.newFixedThreadPool(2, daemonFactory("Ibrahim-adult-playback"));
        aggregator = new AdultVideoAggregator(registry, sourceExecutor, 8000L);
    }

    private static ThreadFactory daemonFactory(final String name) {
        return runnable -> {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            return thread;
        };
    }

    public static AdultUnifiedPlatform getInstance() {
        AdultUnifiedPlatform current = instance;
        if (current == null) {
            synchronized (AdultUnifiedPlatform.class) {
                current = instance;
                if (current == null) instance = current = new AdultUnifiedPlatform();
            }
        }
        return current;
    }

    public UnifiedAdultVideoPage loadHome(Map<String, String> pageTokens, int pageSize) {
        return aggregator.home(pageTokens, pageSize);
    }

    /** Starts a fresh Home session and remembers each provider's independent continuation token. */
    public UnifiedAdultVideoPage loadHomeInitial(int pageSize) {
        synchronized (homePageTokens) {
            homePageTokens.clear();
            return loadHomeContinuationLocked(pageSize);
        }
    }

    /** Loads the next Home page, retaining cursors for temporarily failing providers. */
    public UnifiedAdultVideoPage loadHomeContinuation(int pageSize) {
        synchronized (homePageTokens) {
            return loadHomeContinuationLocked(pageSize);
        }
    }

    private UnifiedAdultVideoPage loadHomeContinuationLocked(int pageSize) {
        UnifiedAdultVideoPage page = aggregator.home(homePageTokens, pageSize);
        advanceTokens(homePageTokens, page);
        return page;
    }

    /**
     * Related-video recommendations use an independent provider cursor so opening a watch page
     * does not reset the Home feed's pagination.
     */
    public UnifiedAdultVideoPage loadRelatedInitial(int pageSize) {
        synchronized (relatedPageTokens) {
            relatedPageTokens.clear();
            return loadRelatedContinuationLocked(pageSize);
        }
    }

    public UnifiedAdultVideoPage loadRelatedContinuation(int pageSize) {
        synchronized (relatedPageTokens) {
            return loadRelatedContinuationLocked(pageSize);
        }
    }

    private UnifiedAdultVideoPage loadRelatedContinuationLocked(int pageSize) {
        UnifiedAdultVideoPage page = aggregator.home(relatedPageTokens, pageSize);
        advanceTokens(relatedPageTokens, page);
        return page;
    }

    public UnifiedAdultVideoPage search(String query, Map<String, String> pageTokens, int pageSize) {
        return aggregator.search(query, pageTokens, pageSize);
    }

    /** Starts a fresh query session and remembers independent provider cursors. */
    public UnifiedAdultVideoPage searchInitial(String query, int pageSize) {
        String key = normalizeQuery(query);
        if (key.isEmpty()) return loadHomeInitial(pageSize);

        Map<String, String> tokens = new LinkedHashMap<>();
        synchronized (this) {
            searchPageTokens.put(key, tokens);
            trimSearchSessions();
        }

        // Serialize pagination only for this query. Network waits for one search must not block
        // Home requests or unrelated search sessions on the application-scoped platform.
        synchronized (tokens) {
            UnifiedAdultVideoPage page = aggregator.search(key, tokens, pageSize);
            advanceTokens(tokens, page);
            return page;
        }
    }

    public UnifiedAdultVideoPage searchContinuation(String query, int pageSize) {
        String key = normalizeQuery(query);
        if (key.isEmpty()) return loadHomeContinuation(pageSize);

        Map<String, String> tokens;
        synchronized (this) {
            tokens = searchPageTokens.get(key);
        }
        if (tokens == null) return searchInitial(key, pageSize);

        synchronized (tokens) {
            UnifiedAdultVideoPage page = aggregator.search(key, tokens, pageSize);
            advanceTokens(tokens, page);
            return page;
        }
    }

    private static String normalizeQuery(String query) {
        return query == null ? "" : query.trim();
    }

    private static void advanceTokens(Map<String, String> tokens, UnifiedAdultVideoPage page) {
        Map<String, String> next = new LinkedHashMap<>();
        for (Map.Entry<String, String> item : tokens.entrySet()) {
            if (page.getSourceErrors().containsKey(item.getKey())) {
                next.put(item.getKey(), item.getValue());
            }
        }
        next.putAll(page.getNextPageTokens());
        tokens.clear();
        tokens.putAll(next);
    }

    private void trimSearchSessions() {
        while (searchPageTokens.size() > MAX_SEARCH_SESSIONS) {
            Iterator<String> iterator = searchPageTokens.keySet().iterator();
            if (!iterator.hasNext()) return;
            iterator.next();
            iterator.remove();
        }
    }

    public List<AdultStreamCandidate> resolve(AdultVideo video, long timeoutMs) throws Exception {
        if (video == null) return Collections.emptyList();
        AdultSourceRegistry.Entry entry = registry.get(video.getSourceId());
        if (entry == null || (entry.getStatus() != AdultSourceRegistry.Status.ENABLED
                && entry.getStatus() != AdultSourceRegistry.Status.EXPERIMENTAL)) {
            return Collections.emptyList();
        }
        return resolveWithTimeout(sourceExecutor, entry.getSource(), video, timeoutMs);
    }

    /**
     * Resolves a provider stream on the source pool and enforces the caller's playback deadline.
     * This pool is separate from playbackExecutor, so the caller can safely await this operation.
     */
    static List<AdultStreamCandidate> resolveWithTimeout(
            ExecutorService executor, AdultVideoSource source, AdultVideo video, long timeoutMs)
            throws Exception {
        if (executor == null || source == null || video == null) return Collections.emptyList();

        Future<List<AdultStreamCandidate>> request =
                executor.submit(() -> source.resolve(video));
        try {
            List<AdultStreamCandidate> result = request.get(
                    Math.max(250L, timeoutMs), TimeUnit.MILLISECONDS);
            return result == null ? Collections.emptyList() : result;
        } catch (TimeoutException exception) {
            request.cancel(true);
            throw exception;
        } catch (InterruptedException exception) {
            request.cancel(true);
            Thread.currentThread().interrupt();
            throw exception;
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause() == null ? exception : exception.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            throw new IllegalStateException("Provider playback resolution failed", cause);
        }
    }

    public void setProviderStatus(String sourceId, AdultSourceRegistry.Status status,
                                  long verifiedAtMs, String note) {
        registry.setStatus(sourceId, status, verifiedAtMs, note);
    }

    public List<AdultSourceRegistry.Entry> getSources() {
        return registry.getAll();
    }

    public ExecutorService getPlaybackExecutor() {
        return playbackExecutor;
    }

    public static String videoIdentity(AdultVideo video) {
        return video == null ? "" : video.getStableId();
    }
}
