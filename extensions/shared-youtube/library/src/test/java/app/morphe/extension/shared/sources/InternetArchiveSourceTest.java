package app.morphe.extension.shared.sources;

import org.junit.Test;

import static org.junit.Assert.*;

public class InternetArchiveSourceTest {
    @Test
    public void parsesPublicMovieCatalogAndNextPage() {
        String json = "{\"response\":{\"numFound\":45,\"docs\":["
                + "{\"identifier\":\"sample_movie_01\",\"title\":\"Sample Movie\","
                + "\"creator\":\"Archive Creator\",\"date\":\"2024-03-10\"}"
                + "]}}";

        ExternalVideoPage page = InternetArchiveSource.parseCatalog(json, 1, 20);

        assertEquals(1, page.getVideos().size());
        assertEquals("internet-archive", page.getVideos().get(0).getSourceId());
        assertEquals("Archive Creator", page.getVideos().get(0).getCreator());
        assertTrue(page.getVideos().get(0).getThumbnailUrl().contains("sample_movie_01"));
        assertTrue(page.hasNextPage());
        assertEquals("2", page.getNextPageToken());
    }

    @Test
    public void missingDateStaysUnknown() {
        String json = "{\"response\":{\"numFound\":1,\"docs\":["
                + "{\"identifier\":\"sample_movie_02\",\"title\":\"Undated clip\"}"
                + "]}}";

        ExternalVideoPage page = InternetArchiveSource.parseCatalog(json, 1, 20);

        assertEquals(-1L, page.getVideos().get(0).getPublishedAtMs());
        assertFalse(page.hasNextPage());
    }
}
