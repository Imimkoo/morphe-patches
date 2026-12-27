package app.morphe.extension.youtube.patches.adult;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import app.morphe.extension.shared.adult.AdultSourceRegistry;
import app.morphe.extension.shared.adult.AdultVideoSource;
/** Initial adult-only source set plus a separate discovery backlog. */
public final class AdultSourceCatalog {
    private AdultSourceCatalog(){}
    public static List<AdultVideoSource> createInitialAdapters(){
        List<AdultVideoSource> list=new ArrayList<>();
        list.add(new HtmlAdultVideoSource(new HtmlAdultVideoSource.Profile("pornhub","Pornhub","www.pornhub.com","/video","/video/search?search=","","/view_video\\.php\\?viewkey=[A-Za-z0-9]+","phncdn.com")));
        list.add(new HtmlAdultVideoSource(new HtmlAdultVideoSource.Profile("xvideos","XVideos","www.xvideos.com","/","/?k=","","/video[0-9]+/[^/?#]+","xvideos-cdn.com")));
        list.add(new HtmlAdultVideoSource(new HtmlAdultVideoSource.Profile("xnxx","XNXX","www.xnxx.com","/","/search/","","/video-[^/]+/[^/?#]+","xnxx-cdn.com")));
        list.add(new HtmlAdultVideoSource(new HtmlAdultVideoSource.Profile("xhamster","xHamster","xhamster.com","/videos","/search/","","/videos/[^/?#]+","xhcdn.com")));
        list.add(new HtmlAdultVideoSource(new HtmlAdultVideoSource.Profile("spankbang","SpankBang","spankbang.com","/","/s/","/","/[a-z0-9]+/(?:video|play)/[^?#]*","sb-cd.com")));
        list.add(new HtmlAdultVideoSource(new HtmlAdultVideoSource.Profile("eporner","Eporner","www.eporner.com","/","/search/","/","/video-[^/]+/[^/?#]+","epornercdn.com")));
        return Collections.unmodifiableList(list);
    }
    public static void registerCandidates(AdultSourceRegistry registry){
        if(registry==null)throw new IllegalArgumentException("Registry required");
        for(AdultVideoSource s:createInitialAdapters())
            registry.register(s,AdultSourceRegistry.Status.PENDING_REVIEW,
              "Adapter added; live listing, pagination and playback checks are still required.");
    }
    public static List<String> referenceOnlyProviders(){
        List<String> names=new ArrayList<>();
        Collections.addAll(names,"YouPorn","RedTube","Tube8","Thumbzilla","91porn","91porna","HQPorner",
          "Porntrex","YouJizz","Beeg","Jable","MissAV","Bellesa","RedGifs","ThisVid","Motherless",
          "TNAFlix","EMPFlix");
        return Collections.unmodifiableList(names);
    }
}
