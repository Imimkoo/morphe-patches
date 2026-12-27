package app.morphe.extension.youtube.patches.adult;

import java.util.ArrayList;
import java.util.Collections;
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

/** Application-scoped adult-only catalog. Providers stay disabled until independently verified. */
public final class AdultUnifiedPlatform {
    private static volatile AdultUnifiedPlatform instance;

    private final AdultSourceRegistry registry = new AdultSourceRegistry();
    private final ExecutorService sourceExecutor;
    private final ExecutorService playbackExecutor;
    private final AdultVideoAggregator aggregator;

    private AdultUnifiedPlatform() {
        for (AdultVideoSource source : AdultSourceCatalog.createInitialAdapters()) {
            registry.register(source, AdultSourceRegistry.Status.PENDING_REVIEW,
                    "Awaiting live listing, pagination, and playback verification.");
        }

        ThreadFactory sourceFactory = daemonFactory("Ibrahim-adult-source");
        ThreadFactory playbackFactory = daemonFactory("Ibrahim-adult-playback");
        sourceExecutor = Executors.newFixedThreadPool(6, sourceFactory);
        playbackExecutor = Executors.newFixedThreadPool(2, playbackFactory);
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

    public UnifiedAdultVideoPage search(String query, Map<String, String> pageTokens, int pageSize) {
        return aggregator.search(query, pageTokens, pageSize);
    }

    public List<AdultStreamCandidate> resolve(AdultVideo video, long timeoutMs) throws Exception {
        if (video == null) return Collections.emptyList();
        AdultSourceRegistry.Entry entry = registry.get(video.getSourceId());
        if (entry == null || entry.getStatus() != AdultSourceRegistry.Status.ENABLED) {
            return Collections.emptyList();
        }
        return entry.getSource().resolve(video);
    }

    /** Explicit admission entry point used only after provider smoke tests pass. */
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
