package app.morphe.extension.youtube.patches.adult;

import org.junit.Test;

import java.util.List;
import java.util.regex.Pattern;

import app.morphe.extension.shared.adult.AdultStreamCandidate;

import static org.junit.Assert.*;

public class AdultHtmlParserTest {
    @Test
    public void parsesPublicPornhubCardsWithoutFollowingForeignHosts() {
        String html = "<a href='/view_video.php?viewkey=abc123' title='Public clip'>"
                + "<img src='/thumb.jpg' alt='Public clip'>2:30</a>"
                + "<a href='https://foreign.example/view_video.php?viewkey=bad123'>Foreign</a>";
        List<AdultHtmlParser.Card> cards = AdultHtmlParser.parseCards(html,
                "https://www.pornhub.com/video", "pornhub",
                Pattern.compile("/view_video\\.php\\?viewkey=[A-Za-z0-9]+"), "pornhub.com");
        assertEquals(1, cards.size());
        assertEquals("abc123", cards.get(0).video.getSourceVideoId());
        assertEquals("Public clip", cards.get(0).video.getTitle());
        assertEquals("https://www.pornhub.com/thumb.jpg", cards.get(0).video.getThumbnailUrl());
        assertEquals(150000L, cards.get(0).video.getDurationMs());
    }

    @Test
    public void recognizesCurrentXvideosAndEpornerLinkShapes() {
        String xvideos = "<a href='/video.ucuvbkfda4e/a-title' title='A title'></a>";
        List<AdultHtmlParser.Card> xv = AdultHtmlParser.parseCards(xvideos,
                "https://www.xvideos.com/", "xvideos",
                Pattern.compile("/video(?:[0-9]+|\\.[A-Za-z0-9]+)/[^/?#]+"), "xvideos.com");
        assertEquals(1, xv.size());
        assertEquals("ucuvbkfda4e", xv.get(0).video.getSourceVideoId());

        String eporner = "<a href='/hd-porn/95008/a-title' title='A title'></a>";
        List<AdultHtmlParser.Card> ep = AdultHtmlParser.parseCards(eporner,
                "https://www.eporner.com/", "eporner",
                Pattern.compile("/(?:hd-porn/[^/]+/[^/?#]+|video-[^/]+/[^/?#]+)"), "eporner.com");
        assertEquals(1, ep.size());
        assertEquals("95008", ep.get(0).video.getSourceVideoId());
    }

    @Test
    public void extractsSourceIdsFromNonFinalPathSegments() {
        String xnxx = "<a href='/video-55awb78/skyrim_test_video' title='XNXX clip'></a>";
        List<AdultHtmlParser.Card> xnxxCards = AdultHtmlParser.parseCards(xnxx,
                "https://www.xnxx.com/", "xnxx",
                Pattern.compile("/video-[^/]+/[^/?#]+"), "xnxx.com");
        assertEquals(1, xnxxCards.size());
        assertEquals("55awb78", xnxxCards.get(0).video.getSourceVideoId());

        String xhamster = "<a href='/videos/femaleagent-shy-beauty-1509445' title='xHamster clip'></a>";
        List<AdultHtmlParser.Card> xhamsterCards = AdultHtmlParser.parseCards(xhamster,
                "https://xhamster.com/videos", "xhamster",
                Pattern.compile("/videos/[^/?#]+"), "xhamster.com");
        assertEquals(1, xhamsterCards.size());
        assertEquals("1509445", xhamsterCards.get(0).video.getSourceVideoId());

        String spankbang = "<a href='/56b3d/video/the+slut+maker' title='SpankBang clip'></a>";
        List<AdultHtmlParser.Card> spankbangCards = AdultHtmlParser.parseCards(spankbang,
                "https://spankbang.com/", "spankbang",
                Pattern.compile("/[a-z0-9]+/(?:video|play)/[^?#]*"), "spankbang.com");
        assertEquals(1, spankbangCards.size());
        assertEquals("56b3d", spankbangCards.get(0).video.getSourceVideoId());
    }

    @Test
    public void findsProgressiveHlsAndDashCandidates() {
        String html = "<script>html5player.setVideoUrlHigh('https://cdn.example.com/a.mp4');"
                + "html5player.setVideoHLS('https://cdn.example.com/master.m3u8');"
                + "var dashManifestUrl='https://cdn.example.com/manifest.mpd';</script>";
        List<AdultStreamCandidate> streams = AdultHtmlParser.parseStreams(html,
                "https://www.example.com/watch/1", "example.com",
                "https://www.example.com/watch/1");
        assertEquals(3, streams.size());
        assertTrue(streams.stream().anyMatch(s ->
                s.getProtocol() == AdultStreamCandidate.Protocol.PROGRESSIVE));
        assertTrue(streams.stream().anyMatch(s ->
                s.getProtocol() == AdultStreamCandidate.Protocol.HLS));
        assertTrue(streams.stream().anyMatch(s ->
                s.getProtocol() == AdultStreamCandidate.Protocol.DASH));
    }

    @Test
    public void extractsJsonBackedProviderStreamsAndQuality() {
        String html = "<script>window.initials={\"videoModel\":{\"sources\":{"
                + "\"standard\":{\"720p\":[{\"url\":\"https://cdn.example.com/v.mp4\"}]}}}};</script>"
                + "<script>var flashvars_123={\"mediaDefinitions\":["
                + "{\"quality\":\"1080p\",\"videoUrl\":\"https://cdn.example.com/h.mp4\"}]};</script>"
                + "<script>var hls='https:\\/\\/cdn.example.com/master.m3u8';</script>";
        List<AdultStreamCandidate> streams = AdultHtmlParser.parseStreams(html,
                "https://www.example.com/watch/1", "example.com",
                "https://www.example.com/watch/1");
        assertEquals(3, streams.size());
        assertTrue(streams.stream().anyMatch(s ->
                s.getProtocol() == AdultStreamCandidate.Protocol.PROGRESSIVE && s.getHeight() == 720));
        assertTrue(streams.stream().anyMatch(s ->
                s.getProtocol() == AdultStreamCandidate.Protocol.PROGRESSIVE && s.getHeight() == 1080));
        assertTrue(streams.stream().anyMatch(s ->
                s.getProtocol() == AdultStreamCandidate.Protocol.HLS));
    }

    @Test
    public void extractsSpankbangPublicStreamKeyAndApiUrls() {
        String page = "<div class='player' data-streamkey='public-key-123'></div>";
        assertEquals("public-key-123", AdultHtmlParser.spankbangStreamKey(page));

        String api = "{\\"480p\\":\\"https:\\\\/\\\\/cdn.sb-cd.com\\\\/clip.mp4\\"}";
        List<AdultStreamCandidate> streams = AdultHtmlParser.parseStreams(api,
                "https://spankbang.com/api/videos/stream", "sb-cd.com",
                "https://spankbang.com/abc/video/title");
        assertEquals(1, streams.size());
        assertEquals("https://cdn.sb-cd.com/clip.mp4", streams.get(0).getUrl());
    }

    @Test
    public void calculatesEpornerHashTokenDeterministically() {
        assertEquals("1234",
                AdultHtmlParser.epornerHashToken("00000001000000020000000300000004"));
        assertEquals("", AdultHtmlParser.epornerHashToken("not-a-hash"));
    }

    @Test
    public void rejectsDrmAndForeignMediaHosts() {
        String foreign = "<script>var file='https://evil.example/video.mp4';</script>";
        assertTrue(AdultHtmlParser.parseStreams(foreign,
                "https://source.example/watch", "source.example", "").isEmpty());
        String drm = "<script>{\"hasDrm\":true,\"file\":\"https://cdn.example/video.mp4\"}</script>";
        assertTrue(AdultHtmlParser.parseStreams(drm,
                "https://example.com/watch", "example.com", "").isEmpty());
    }
}
