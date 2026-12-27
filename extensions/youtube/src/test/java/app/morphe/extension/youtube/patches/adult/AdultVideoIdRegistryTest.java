package app.morphe.extension.youtube.patches.adult;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import app.morphe.extension.shared.adult.AdultVideo;

import static org.junit.Assert.*;

public class AdultVideoIdRegistryTest {
    private static AdultVideo video(String provider, String id) {
        return new AdultVideo(provider, id, "Registry test " + id, "Creator",
                "https://thumb.example/" + id + ".jpg",
                "https://source.example/watch/" + id, 60_000L, 0L, null);
    }

    @Test
    public void returnsTheSameCarrierIdForTheSameProviderVideo() {
        AdultVideo video = video("registry-test", "stable-id");
        String first = AdultVideoIdRegistry.getOrCreate(video);
        String second = AdultVideoIdRegistry.getOrCreate(video);

        assertEquals(first, second);
        assertEquals(11, first.length());
        assertTrue(first.startsWith("IBR"));
        assertSame(video, AdultVideoIdRegistry.find(first));
    }

    @Test
    public void createsDistinctCarrierIdsForDifferentProviderVideos() {
        String first = AdultVideoIdRegistry.getOrCreate(video("registry-test-a", "same-video-id"));
        String second = AdultVideoIdRegistry.getOrCreate(video("registry-test-b", "same-video-id"));
        assertNotEquals(first, second);
    }

    @Test
    public void concurrentRequestsCannotCreateCompetingIdsForOneVideo() throws Exception {
        final AdultVideo video = video("registry-race-test", "one-video");
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < 64; i++) {
                results.add(pool.submit(() -> AdultVideoIdRegistry.getOrCreate(video)));
            }

            String expected = results.get(0).get();
            for (Future<String> result : results) {
                assertEquals(expected, result.get());
            }
            assertSame(video, AdultVideoIdRegistry.find(expected));
        } finally {
            pool.shutdownNow();
        }
    }
}
