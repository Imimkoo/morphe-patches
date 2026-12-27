package app.morphe.extension.shared.adult;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
/** One provider page; its continuation token is opaque and provider-local. */
public final class AdultVideoPage {
    private final List<AdultVideo> videos; private final String nextPageToken; private final boolean hasMore;
    public AdultVideoPage(List<AdultVideo> videos,String token,boolean more) {
        this.videos=videos==null?Collections.emptyList():Collections.unmodifiableList(new ArrayList<>(videos));
        this.nextPageToken=token==null?"":token; this.hasMore=more&&!this.nextPageToken.isEmpty();
    }
    public static AdultVideoPage empty(){return new AdultVideoPage(Collections.emptyList(),"",false);}
    public List<AdultVideo> getVideos(){return videos;} public String getNextPageToken(){return nextPageToken;}
    public boolean hasMore(){return hasMore;}
}
