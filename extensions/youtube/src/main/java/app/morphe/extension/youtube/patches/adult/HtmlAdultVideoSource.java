package app.morphe.extension.youtube.patches.adult;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import app.morphe.extension.shared.adult.AdultStreamCandidate;
import app.morphe.extension.shared.adult.AdultVideo;
import app.morphe.extension.shared.adult.AdultVideoPage;
import app.morphe.extension.shared.adult.AdultVideoSource;
/** Generic public HTML source adapter. Each profile is deliberately review-gated. */
final class HtmlAdultVideoSource implements AdultVideoSource {
    static final class Profile {
        final String id,name,domain,homePath,searchPrefix,searchSuffix,mediaDomain;
        final Pattern videoPath;
        Profile(String id,String name,String domain,String home,String prefix,String suffix,String videoRegex,String cdn){
            this.id=id;this.name=name;this.domain=domain;homePath=home;searchPrefix=prefix;searchSuffix=suffix;
            videoPath=Pattern.compile(videoRegex,Pattern.CASE_INSENSITIVE);mediaDomain=cdn;
        }
    }
    private final Profile profile;
    HtmlAdultVideoSource(Profile p){profile=p;}
    public String getSourceId(){return profile.id;} public String getDisplayName(){return profile.name;}
    public Capabilities getCapabilities(){return new Capabilities(true,true,true,false,false,true,true,false);}
    public AdultVideoPage getHomePage(String token,int size)throws Exception{
        String page=page(token);
        String url="https://"+profile.domain+profile.homePath;
        if(!"1".equals(page))url+=pageSuffix(url,page);
        return listing(url,size,page);
    }
    public AdultVideoPage search(String query,String token,int size)throws Exception{
        String q=URLEncoder.encode(query,StandardCharsets.UTF_8.name());
        String page=page(token);
        String url="https://"+profile.domain+profile.searchPrefix+q+profile.searchSuffix;
        if(!"1".equals(page))url+=pageSuffix(url,page);
        return listing(url,size,page);
    }
    private AdultVideoPage listing(String url,int size,String currentPage)throws Exception{
        AdultSourceHttp.Response r=AdultSourceHttp.get(url,profile.domain,"https://"+profile.domain+"/");
        if(r.status<200||r.status>=300)throw new IllegalStateException(profile.name+" returned HTTP "+r.status);
        List<AdultHtmlParser.Card> cards=AdultHtmlParser.parseCards(r.body,r.finalUrl,profile.id,profile.videoPath,profile.domain);
        List<AdultVideo> videos=new ArrayList<>();int limit=Math.max(1,Math.min(50,size));
        for(AdultHtmlParser.Card c:cards){videos.add(c.video);if(videos.size()>=limit)break;}
        boolean more=videos.size()>=limit;
        String next=more?Integer.toString(Integer.parseInt(currentPage)+1):"";
        return new AdultVideoPage(videos,next,more);
    }
    public List<AdultStreamCandidate> resolve(AdultVideo video)throws Exception{
        if(video==null||!profile.id.equals(video.getSourceId()))return new ArrayList<>();
        AdultSourceHttp.Response r=AdultSourceHttp.get(video.getCanonicalUrl(),profile.domain,"https://"+profile.domain+"/");
        if(r.status<200||r.status>=300)throw new IllegalStateException(profile.name+" video page returned HTTP "+r.status);
        return AdultHtmlParser.parseStreams(r.body,r.finalUrl,profile.mediaDomain,r.finalUrl);
    }
    private static String page(String token){return token!=null&&token.matches("[1-9][0-9]{0,4}")?token:"1";}
    private static String pageSuffix(String url,String token){return (url.contains("?")?"&":"?")+"page="+page(token);}
}
