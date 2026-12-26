package app.morphe.extension.shared.sources;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.*;

public class ExternalVideoTest {
    @Test
    public void identityUsesProviderAndProviderItemIdNotTitle() {
        ExternalVideo first = new ExternalVideo(
                "dailymotion", "x123", "Same title", "Creator",
                "https://www.dailymotion.com/video/x123", null, 90_000L, -1L,
                Arrays.asList("music", " live ")
        );
        ExternalVideo second = new ExternalVideo(
                "peerTube", "x123", "Same title", "Creator",
                "https://video.example/videos/watch/x123", null, 90_000L, -1L,
                null
        );

        assertNotEquals(first.getCanonicalKey(), second.getCanonicalKey());
        assertEquals(Arrays.asList("music", "live"), first.getTags());
        assertEquals(-1L, first.getPublishedAtMs());
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNonHttpsSourcePage() {
        new ExternalVideo("source", "id1", "Title", "", "http://example.com/v/1",
                null, -1L, -1L, null);
    }
}
