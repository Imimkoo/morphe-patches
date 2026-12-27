package app.morphe.extension.youtube.patches.adult;
import org.junit.Test;
import java.util.List;
import java.util.regex.Pattern;
import app.morphe.extension.shared.adult.AdultStreamCandidate;
import static org.junit.Assert.*;

public class AdultHtmlParserTest {
    @Test public void parsesPublicCardsWithoutFollowingExternalHosts(){
        String html="<a href='/view_video.php?viewkey=abc123' title='Public clip'><img src='/thumb.jpg' alt='Public clip'>2:30</a>";
        List<AdultHtmlParser.Card> cards=AdultHtmlParser.parseCards(html,"https://www.pornhub.com/video",
                "pornhub",Pattern.compile("/view_video\\.php\\?viewkey=[A-Za-z0-9]+"),"www.pornhub.com");
        assertEquals(1,cards.size());
        assertEquals("Public clip",cards.get(0).video.getTitle());
        assertEquals("https://www.pornhub.com/thumb.jpg",cards.get(0).video.getThumbnailUrl());
    }
    @Test public void findsProgressiveHlsAndDashCandidates(){
        String html="<script>html5player.setVideoUrlHigh('https://cdn.example.com/a.mp4');"
                +"html5player.setVideoHLS('https://cdn.example.com/master.m3u8');"
                +"var dashManifestUrl='https://cdn.example.com/manifest.mpd';</script>";
        List<AdultStreamCandidate> streams=AdultHtmlParser.parseStreams(html,
                "https://www.example.com/watch/1","example.com","https://www.example.com/watch/1");
        assertEquals(3,streams.size());
        assertTrue(streams.stream().anyMatch(s->s.getProtocol()==AdultStreamCandidate.Protocol.PROGRESSIVE));
        assertTrue(streams.stream().anyMatch(s->s.getProtocol()==AdultStreamCandidate.Protocol.HLS));
        assertTrue(streams.stream().anyMatch(s->s.getProtocol()==AdultStreamCandidate.Protocol.DASH));
    }
    @Test public void rejectsDrmAndForeignHosts(){
        String html="<script>var file='https://evil.example/video.mp4';</script>";
        assertTrue(AdultHtmlParser.parseStreams(html,"https://source.example/watch","source.example","").isEmpty());
        String drm="<script>{\"hasDrm\":true,\"file\":\"https://cdn.example/video.mp4\"}</script>";
        assertTrue(AdultHtmlParser.parseStreams(drm,"https://example.com/watch","example.com","").isEmpty());
    }
}
