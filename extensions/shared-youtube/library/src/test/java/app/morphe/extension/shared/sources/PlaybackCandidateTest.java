package app.morphe.extension.shared.sources;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class PlaybackCandidateTest {
    @Test
    public void retainsSourceRequestHeadersForNativeResolver() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Referer", "https://video.example/");
        PlaybackCandidate candidate = new PlaybackCandidate(
                PlaybackCandidate.Kind.HLS,
                "https://cdn.example/master.m3u8",
                "application/vnd.apple.mpegurl",
                headers, 1920, 1080, 4_000_000L, 123_456L
        );

        headers.put("Referer", "https://attacker.example/");
        assertEquals("https://video.example/", candidate.getHeaders().get("Referer"));
        assertTrue(candidate.isPlayableByNativeStreamPipeline());
        assertEquals(PlaybackCandidate.Kind.HLS, candidate.getKind());
    }

    @Test
    public void embedIsNotReportedAsNativeStream() {
        PlaybackCandidate candidate = new PlaybackCandidate(
                PlaybackCandidate.Kind.OFFICIAL_EMBED,
                "https://player.example/embed/abc",
                "text/html", Collections.emptyMap(), 0, 0, 0L, -1L
        );
        assertFalse(candidate.isPlayableByNativeStreamPipeline());
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsHeaderNewlineInjection() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Referer", "https://example.com/\r\nX-Evil: true");
        new PlaybackCandidate(PlaybackCandidate.Kind.PROGRESSIVE,
                "https://cdn.example/v.mp4", "video/mp4", headers, 1280, 720, 0L, -1L);
    }
}
