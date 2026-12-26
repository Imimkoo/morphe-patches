package app.morphe.extension.shared.sources;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

public class ExternalVideoAggregatorTest {
    private static final class FakeSource implements ExternalVideoSource {
        private final String id;
        private final long publishedAt;
        private final boolean fail;

        FakeSource(String id, long publishedAt, boolean fail) {
            this.id = id;
            this.publishedAt = publishedAt;
            this.fail = fail;
        }

        @Override public String getSourceId() { return id; }
        @Override public String getDisplayName() { return id; }

        @Override
        public ExternalVideoPage getHomePage(String token, int pageSize) throws Exception {
            if (fail) throw new Exception("offline");
            ExternalVideo video = new ExternalVideo(id, "item-1", id + " title", "",
                    "https://example.com/" + id, null, 10_000L, publishedAt,
                    Collections.emptyList());
            return new ExternalVideoPage(Collections.singletonList(video),
                    token == null ? "next-" + id : null);
        }

        @Override
        public java.util.List<PlaybackCandidate> resolve(ExternalVideo video) {
            return Collections.emptyList();
        }
    }

    @Test
    public void mergesApprovedSourcesAndKeepsSourceCursors() throws Exception {
        ExternalSourceRegistry registry = new ExternalSourceRegistry();
        registry.register(new FakeSource("source-a", 100L, false));
        registry.register(new FakeSource("source-b", 200L, false));
        registry.setAdmissionStatus("source-a", ExternalSourceRegistry.AdmissionStatus.APPROVED);
        registry.setAdmissionStatus("source-b", ExternalSourceRegistry.AdmissionStatus.APPROVED);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            ExternalVideoAggregator aggregator = new ExternalVideoAggregator(registry, executor);
            UnifiedVideoPage page = aggregator.loadHomePage(null, 10, 2_000L);

            assertEquals(2, page.getVideos().size());
            assertEquals("source-b", page.getVideos().get(0).getSourceId());
            assertEquals("next-source-a", page.getNextPageTokens().get("source-a"));
            assertEquals("next-source-b", page.getNextPageTokens().get("source-b"));
            assertTrue(page.getFailedSources().isEmpty());
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(2, TimeUnit.SECONDS);
        }
    }

    @Test
    public void isolatesProviderFailureAndDoesNotStopOtherSources() throws Exception {
        ExternalSourceRegistry registry = new ExternalSourceRegistry();
        registry.register(new FakeSource("good", 100L, false));
        registry.register(new FakeSource("bad", 200L, true));
        registry.setAdmissionStatus("good", ExternalSourceRegistry.AdmissionStatus.APPROVED);
        registry.setAdmissionStatus("bad", ExternalSourceRegistry.AdmissionStatus.APPROVED);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            UnifiedVideoPage page = new ExternalVideoAggregator(registry, executor)
                    .loadHomePage(null, 10, 2_000L);
            assertEquals(1, page.getVideos().size());
            assertTrue(page.getFailedSources().contains("bad"));
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(2, TimeUnit.SECONDS);
        }
    }

    @Test
    public void continuationOnlyQueriesSourcesWithRemainingCursors() throws Exception {
        ExternalSourceRegistry registry = new ExternalSourceRegistry();
        registry.register(new FakeSource("source-a", 100L, false));
        registry.register(new FakeSource("source-b", 200L, false));
        registry.setAdmissionStatus("source-a", ExternalSourceRegistry.AdmissionStatus.APPROVED);
        registry.setAdmissionStatus("source-b", ExternalSourceRegistry.AdmissionStatus.APPROVED);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            ExternalVideoAggregator aggregator = new ExternalVideoAggregator(registry, executor);
            UnifiedVideoPage page = aggregator.loadHomePage(
                    Collections.singletonMap("source-a", "page-2"), 10, 2_000L);
            assertEquals(1, page.getVideos().size());
            assertEquals("source-a", page.getVideos().get(0).getSourceId());
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(2, TimeUnit.SECONDS);
        }
    }
}
