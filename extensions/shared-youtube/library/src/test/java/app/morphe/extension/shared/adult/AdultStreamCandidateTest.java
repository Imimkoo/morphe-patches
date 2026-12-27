package app.morphe.extension.shared.adult;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class AdultStreamCandidateTest {
    @Test public void recognizesNativeProtocols(){
        AdultStreamCandidate hls=new AdultStreamCandidate(AdultStreamCandidate.Protocol.HLS,
                "https://cdn.example.com/master.m3u8",null,null,0,0,0,0,0,0,0,false,false,
                "https://site.example.com/watch",null,false);
        AdultStreamCandidate dash=new AdultStreamCandidate(AdultStreamCandidate.Protocol.DASH,
                "https://cdn.example.com/manifest.mpd",null,null,0,0,0,0,0,0,0,false,false,
                "https://site.example.com/watch",null,false);
        assertEquals("application/x-mpegURL",hls.getMimeType());
        assertEquals("application/dash+xml",dash.getMimeType());
        assertTrue(hls.isNativePlayerCandidate());
        assertTrue(dash.isNativePlayerCandidate());
    }
    @Test public void rejectsDrmAndInsecureUrls(){
        try{
            new AdultStreamCandidate(AdultStreamCandidate.Protocol.PROGRESSIVE,"https://cdn.example.com/a.mp4",
                    "video/mp4","",18,640,360,30,0,0,0,false,false,"",null,true);
            fail("DRM stream must be rejected");
        }catch(IllegalArgumentException expected){}
        try{
            new AdultStreamCandidate(AdultStreamCandidate.Protocol.PROGRESSIVE,"http://cdn.example.com/a.mp4",
                    "video/mp4","",18,640,360,30,0,0,0,false,false,"",null,false);
            fail("Non-HTTPS stream must be rejected");
        }catch(IllegalArgumentException expected){}
    }
    @Test public void filtersCookieAndAuthorizationHeaders(){
        Map<String,String> input=new HashMap<>();
        input.put("Referer","https://source.example.com/watch");
        input.put("Cookie","secret=value");
        input.put("Authorization","Bearer private");
        AdultStreamCandidate c=new AdultStreamCandidate(AdultStreamCandidate.Protocol.PROGRESSIVE,
                "https://cdn.example.com/a.mp4","video/mp4","",18,640,360,30,1,1,0,false,false,
                "https://source.example.com/watch",input,false);
        assertEquals(1,c.getHeaders().size());
        assertFalse(c.getHeaders().containsKey("Cookie"));
        assertFalse(c.getHeaders().containsKey("Authorization"));
    }
}
