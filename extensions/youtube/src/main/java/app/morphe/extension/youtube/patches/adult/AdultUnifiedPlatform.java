package app.morphe.extension.youtube.patches.adult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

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
    public synchronized UnifiedAdultVideoPage loadHomeInitial(int pageSize) {
        homePageTokens.clear();
        return loadHomeContinuation(pageSize);
    }

    /** Loads the next Home page, retaining cursors for temporarily failing providers. */
    public synchronized UnifiedAdultVideoPage loadHomeContinuation(int pageSize) {
        UnifiedAdultVideoPage page = aggregator.home(homePageTokens, pageSize);
        advanceTokens(homePageTokens, page);
        return page;
    }

    public UnifiedAdultVideoPage search(String query, Map<String, String> pageTokens, int pageSize) {
        return aggregator.search(query, pageTokens, pageSize);
    }

    /** Starts a fresh query session and remembers independent provider cursors. */
    public synchronized UnifiedAdultVideoPage searchInitial(String query, int pageSize) {
        String key = normalizeQuery(query);
        if (key.isEmpty()) return loadHomeInitial(pageSize);
        Map<String, String> tokens = new LinkedHashMap<>();
        searchPageTokens.put(key, tokens);
        trimSearchSessions();
        UnifiedAdultVideoPage page = aggregator.search(key, tokens, pageSize);
        advanceTokens(tokens, page);
        return page;
    }

    public synchronized UnifiedAdultVideoPage searchContinuation(String query, int pageSize) {
        String key = normalizeQuery(query);
        if (key.isEmpty()) return loadHomeContinuation(pageSize);
        Map<String, String> tokens = searchPageTokens.get(key);
        if (tokens == null) return searchInitial(key, pageSize);
        UnifiedAdultVideoPage page = aggregator.search(key, tokens, pageSize);
        advanceTokens(tokens, page);
        return page;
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
        return entry.getSource().resolve(video);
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
