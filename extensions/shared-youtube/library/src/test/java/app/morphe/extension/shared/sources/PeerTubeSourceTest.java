/*
 * Copyright 2026 Ibrahim.
 */
package app.morphe.extension.shared.sources;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class PeerTubeSourceTest {
    @Test
    public void parsesPublicVideoMetadataAndContinuation() {
        String json = "{"
                + "\"total\": 2,"
                + "\"data\":[{"
                + "\"uuid\":\"123e4567-e89b-12d3-a456-426614174000\","
                + "\"name\":\"Open video sample\","
                + "\"url\":\"https://videos.example/videos/watch/abc123\","
                + "\"thumbnailPath\":\"/lazy-static/thumbnails/sample.jpg\","
                + "\"duration\":125,"
                + "\"publishedAt\":\"2026-12-20T10:15:00.000Z\","
                + "\"channel\":{\"displayName\":\"Example Channel\"},"
                + "\"tags\":[\"opensource\",\"demo\"]"
                + "}]"
                + "}";

        ExternalVideoPage page = PeerTubeSource.parsePage(
                json, "https://videos.example", 0, 1
        );

        assertEquals(1, page.getVideos().size());
        ExternalVideo video = page.getVideos().get(0);
        assertEquals("peertube", video.getSourceId());
        assertEquals("123e4567-e89b-12d3-a456-426614174000", video.getVideoId());
        assertEquals("Open video sample", video.getTitle());
        assertEquals("Example Channel", video.getCreator());
        assertEquals("https://videos.example/lazy-static/thumbnails/sample.jpg",
                video.getThumbnailUrl());
        assertEquals(125_000L, video.getDurationMs());
        assertEquals("opensource", video.getTags().get(0));
        assertTrue(page.hasNextPage());
        assertEquals("1", page.getNextPageToken());
    }

    @Test
    public void ignoresMalformedRowsAndDoesNotInventNextPage() {
        String json = "{\"data\":["
                + "{\"name\":\"Missing UUID\",\"url\":\"https://videos.example/watch/1\"},"
                + "{\"uuid\":\"abc-123\",\"name\":\"Valid row\","
                + "\"url\":\"https://videos.example/videos/watch/abc-123\"}"
                + "]}";

        ExternalVideoPage page = PeerTubeSource.parsePage(
                json, "https://videos.example", 10, 20
        );

        assertEquals(1, page.getVideos().size());
        assertFalse(page.hasNextPage());
        assertNull(page.getNextPageToken());
        assertNotNull(page.getVideos().get(0).getSourceUrl());
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsNonHttpsInstance() {
        new PeerTubeSource("http://videos.example");
    }
}
