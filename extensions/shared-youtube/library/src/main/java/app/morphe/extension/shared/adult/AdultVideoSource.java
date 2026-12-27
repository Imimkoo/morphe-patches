package app.morphe.extension.shared.adult;
import java.util.Collections;
import java.util.List;
/** Adapter contract for one public adult-video provider. */
public interface AdultVideoSource {
    final class Capabilities {
        public final boolean home,search,related,creatorPages,categories,pagination,nativePlayback,officialEmbed;
        public Capabilities(boolean home,boolean search,boolean related,boolean creatorPages,
                boolean categories,boolean pagination,boolean nativePlayback,boolean officialEmbed){
            this.home=home;this.search=search;this.related=related;this.creatorPages=creatorPages;
            this.categories=categories;this.pagination=pagination;this.nativePlayback=nativePlayback;this.officialEmbed=officialEmbed;
        }
    }
    String getSourceId(); String getDisplayName(); Capabilities getCapabilities();
    default AdultVideoPage getHomePage(String token,int size)throws Exception{return AdultVideoPage.empty();}
    default AdultVideoPage search(String query,String token,int size)throws Exception{return AdultVideoPage.empty();}
    default AdultVideoPage getRelated(AdultVideo video,String token,int size)throws Exception{return AdultVideoPage.empty();}
    default AdultVideoPage getCreatorVideos(String creatorId,String token,int size)throws Exception{return AdultVideoPage.empty();}
    default List<String> getCategories()throws Exception{return Collections.emptyList();}
    List<AdultStreamCandidate> resolve(AdultVideo video)throws Exception;
}
