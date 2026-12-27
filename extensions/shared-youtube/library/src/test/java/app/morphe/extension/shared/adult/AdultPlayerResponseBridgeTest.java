package app.morphe.extension.shared.adult;
import org.junit.Test;
import java.util.Arrays;
import java.util.List;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.PlayerResponse;
import static org.junit.Assert.*;

public class AdultPlayerResponseBridgeTest {
    @Test public void mapsProgressiveHlsAndDashIntoPlayerResponse() throws Exception {
        AdultVideo video=new AdultVideo("sample","v1","Sample title","Creator",
                "https://site.example.com/thumb.jpg","https://site.example.com/watch/v1",120000,0,null);
        List<AdultStreamCandidate> streams=Arrays.asList(
            new AdultStreamCandidate(AdultStreamCandidate.Protocol.PROGRESSIVE,
                "https://cdn.example.com/video.mp4","video/mp4","avc1.64001F, mp4a.40.2",
                22,1280,720,30,1200000,12000000,0,false,false,
                "https://site.example.com/watch/v1",null,false),
            new AdultStreamCandidate(AdultStreamCandidate.Protocol.HLS,
                "https://cdn.example.com/master.m3u8",null,null,0,0,0,0,0,0,0,false,false,
                "https://site.example.com/watch/v1",null,false),
            new AdultStreamCandidate(AdultStreamCandidate.Protocol.DASH,
                "https://cdn.example.com/manifest.mpd",null,null,0,0,0,0,0,0,0,false,false,
                "https://site.example.com/watch/v1",null,false));
        String id=AdultPlayerResponseBridge.register(video,streams);
        byte[] rewritten=AdultPlayerResponseBridge.rewrite(new byte[0],id,true);
        PlayerResponse response=PlayerResponse.parseFrom(rewritten);
        assertEquals(id,response.getVideoDetails().getVideoId());
        assertEquals("Sample title",response.getVideoDetails().getTitle());
        assertEquals(1,response.getStreamingData().getFormatsCount());
        assertTrue(response.getStreamingData().hasHlsManifestUrl());
        assertTrue(response.getStreamingData().hasDashManifestUrl());
        assertEquals("https://cdn.example.com/master.m3u8",response.getStreamingData().getHlsManifestUrl());
        assertEquals("https://cdn.example.com/manifest.mpd",response.getStreamingData().getDashManifestUrl());
        assertEquals("https://site.example.com",
                AdultPlayerResponseBridge.getOriginForMediaUrl("https://cdn.example.com/video.mp4"));
        AdultPlayerResponseBridge.unregister(id);
    }
    @Test public void leavesNormalYoutubeResponsesUntouched(){
        byte[] original=new byte[]{1,2,3};
        assertSame(original,AdultPlayerResponseBridge.rewrite(original,"abcdefghijk",true));
    }
}
