package app.morphe.extension.shared.sources;

import org.junit.Test;

import static org.junit.Assert.*;

public class DailymotionSourceTest {
    @Test
    public void parsesPublicCatalogRowsAndPagination() {
        String json = "{\"list\":["
                + "{\"id\":\"x123abc\",\"title\":\"Public clip\","
                + "\"thumbnail_360_url\":\"https://www.dailymotion.com/thumbnail/video/x123abc\","
                + "\"duration\":125,\"created_time\":1700000000,"
                + "\"owner\":{\"screenname\":\"Uploader\"}},"
                + "{\"id\":\"x456def\",\"title\":\"No date clip\",\"duration\":0}"
                + "]}";

        ExternalVideoPage page = DailymotionSource.parseCatalog(json, 1, 2);

        assertEquals(2, page.getVideos().size());
        assertEquals("Dailymotion", page.getVideos().get(1).getCreator());
        assertEquals(-1L, page.getVideos().get(1).getPublishedAtMs());
        assertEquals(125_000L, page.getVideos().get(0).getDurationMs());
        assertEquals("2", page.getNextPageToken());
    }

    @Test
    public void parsesDataShapeAndStopsPaginationWhenPageIsShort() {
        String json = "{\"data\":[{\"id\":\"x123abc\",\"title\":\"Public clip\"}]}";

        ExternalVideoPage page = DailymotionSource.parseCatalog(json, 1, 20);

        assertEquals(1, page.getVideos().size());
        assertFalse(page.hasNextPage());
    }
}
