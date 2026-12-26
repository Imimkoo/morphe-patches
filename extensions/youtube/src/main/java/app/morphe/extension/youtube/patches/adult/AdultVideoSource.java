package app.morphe.extension.youtube.patches.adult;

import java.util.Collections;
import java.util.List;

/** Adapter contract for one adult-video provider. Implementations must not bypass access controls. */
public interface AdultVideoSource {
    final class Capabilities {
        public final boolean home;
        public final boolean search;
        public final boolean categories;
        public final boolean creatorPages;
        public final boolean related;
        public final boolean pagination;
        public final boolean nativePlayback;
        public final boolean officialEmbed;

        public Capabilities(boolean home, boolean search, boolean categories,
                            boolean creatorPages, boolean related, boolean pagination,
                            boolean nativePlayback, boolean officialEmbed) {
            this.home = home;
            this.search = search;
            this.categories = categories;
            this.creatorPages = creatorPages;
            this.related = related;
            this.pagination = pagination;
            this.nativePlayback = nativePlayback;
            this.officialEmbed = officialEmbed;
        }
    }

    String getSourceId();
    String getDisplayName();
    Capabilities getCapabilities();

    default AdultVideoPage getHomePage(String pageToken, int pageSize) throws Exception {
        return AdultVideoPage.empty();
    }

    default AdultVideoPage search(String query, String pageToken, int pageSize) throws Exception {
        return AdultVideoPage.empty();
    }

    default AdultVideoPage getRelated(AdultVideo video, String pageToken, int pageSize)
            throws Exception {
        return AdultVideoPage.empty();
    }

    default AdultVideoPage getCreatorVideos(String creatorId, String pageToken, int pageSize)
            throws Exception {
        return AdultVideoPage.empty();
    }

    List<AdultPlayback> resolve(AdultVideo video) throws Exception;

    default List<String> getCategories() throws Exception {
        return Collections.emptyList();
    }
}
