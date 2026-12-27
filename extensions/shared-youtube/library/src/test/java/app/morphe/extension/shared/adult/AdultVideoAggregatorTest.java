package app.morphe.extension.shared.adult;
import org.junit.After;
import org.junit.Test;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import static org.junit.Assert.*;

public class AdultVideoAggregatorTest {
    private final ExecutorService executor=Executors.newFixedThreadPool(2);
    @After public void tearDown(){executor.shutdownNow();}
    private static final class GoodSource implements AdultVideoSource {
        public String getSourceId(){return "good";}
        public String getDisplayName(){return "Good";}
        public Capabilities getCapabilities(){return new Capabilities(true,true,false,false,false,true,true,false);}
        public AdultVideoPage search(String q,String token,int size){
            AdultVideo v=new AdultVideo("good","a1","Title","Creator","https://good.example/thumb.jpg",
                    "https://good.example/video/a1",1000,100,null);
            return new AdultVideoPage(Collections.singletonList(v),"good-next",true);
        }
        public List<AdultStreamCandidate> resolve(AdultVideo v){return Collections.emptyList();}
    }
    private static final class BrokenSource implements AdultVideoSource {
        public String getSourceId(){return "broken";}
        public String getDisplayName(){return "Broken";}
        public Capabilities getCapabilities(){return new Capabilities(true,true,false,false,false,false,false,false);}
        public AdultVideoPage search(String q,String token,int size)throws Exception{throw new IllegalStateException("offline");}
        public List<AdultStreamCandidate> resolve(AdultVideo v){return Collections.emptyList();}
    }
    @Test public void combinesSourcesAndKeepsIndependentContinuationTokens(){
        AdultSourceRegistry registry=new AdultSourceRegistry();
        registry.register(new GoodSource(),AdultSourceRegistry.Status.ENABLED,"test");
        registry.register(new BrokenSource(),AdultSourceRegistry.Status.ENABLED,"test");
        Map<String,String> cursor=new HashMap<>();cursor.put("good","old-token");cursor.put("broken","broken-token");
        UnifiedAdultVideoPage page=new AdultVideoAggregator(registry,executor,1500).search("test",cursor,20);
        assertEquals(1,page.getVideos().size());
        assertEquals("good-next",page.getNextPageTokens().get("good"));
        assertFalse(page.getNextPageTokens().containsKey("broken"));
        assertTrue(page.getSourceErrors().containsKey("broken"));
    }
}
