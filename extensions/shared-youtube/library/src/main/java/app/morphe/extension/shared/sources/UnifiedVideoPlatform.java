/*
 * Copyright 2026 Ibrahim.
 */
package app.morphe.extension.shared.sources;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Application-scoped entry point for the unified external catalog.
 *
 * Call loadHomePage/search/resolve from a worker thread. The aggregator performs
 * bounded parallel provider calls and never blocks the Android UI thread itself.
 */
public final class UnifiedVideoPlatform {
    private static volatile UnifiedVideoPlatform instance;

    private final ExternalSourceRegistry registry;
    private final ExternalVideoAggregator aggregator;

    private UnifiedVideoPlatform() {
        registry = new ExternalSourceRegistry();

        PeerTubeSource peerTube = new PeerTubeSource();
        registry.register(peerTube);
        registry.setAdmissionStatus(
                PeerTubeSource.SOURCE_ID,
                ExternalSourceRegistry.AdmissionStatus.APPROVED
        );

        DailymotionSource dailymotion = new DailymotionSource();
        registry.register(dailymotion);
        registry.setAdmissionStatus(
                DailymotionSource.SOURCE_ID,
                ExternalSourceRegistry.AdmissionStatus.APPROVED
        );

        InternetArchiveSource internetArchive = new InternetArchiveSource();
        registry.register(internetArchive);
        registry.setAdmissionStatus(
                InternetArchiveSource.SOURCE_ID,
                ExternalSourceRegistry.AdmissionStatus.APPROVED
        );

        ThreadFactory threadFactory = runnable -> {
            Thread thread = new Thread(runnable, "Ibrahim-video-source");
            thread.setDaemon(true);
            return thread;
        };
        ExecutorService sourceExecutor = Executors.newFixedThreadPool(3, threadFactory);
        aggregator = new ExternalVideoAggregator(registry, sourceExecutor);
    }

    public static UnifiedVideoPlatform getInstance() {
        UnifiedVideoPlatform current = instance;
        if (current == null) {
            synchronized (UnifiedVideoPlatform.class) {
                current = instance;
                if (current == null) instance = current = new UnifiedVideoPlatform();
            }
        }
        return current;
    }

    public UnifiedVideoPage loadHomePage(Map<String, String> pageTokens, int pageSizePerSource) {
        return aggregator.loadHomePage(pageTokens, pageSizePerSource, 12_000L);
    }

    public UnifiedVideoPage search(
            String query,
            Map<String, String> pageTokens,
            int pageSizePerSource
    ) {
        return aggregator.search(query, pageTokens, pageSizePerSource, 12_000L);
    }

    public List<PlaybackCandidate> resolve(ExternalVideo video) throws Exception {
        if (video == null) return Collections.emptyList();
        ExternalSourceRegistry.Registration registration = registry.get(video.getSourceId());
        if (registration == null
                || registration.getStatus() != ExternalSourceRegistry.AdmissionStatus.APPROVED) {
            return Collections.emptyList();
        }
        return registration.getSource().resolve(video);
    }

    public List<ExternalSourceRegistry.Registration> getRegisteredSources() {
        return registry.getAll();
    }
}
