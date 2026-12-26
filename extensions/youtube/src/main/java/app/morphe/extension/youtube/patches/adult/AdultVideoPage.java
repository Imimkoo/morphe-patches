package app.morphe.extension.youtube.patches.adult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One provider's page; continuation tokens are opaque and never shared across providers. */
public final class AdultVideoPage {
    private final List<AdultVideo> videos;
    private final String nextPageToken;
    private final boolean hasMore;

    public AdultVideoPage(List<AdultVideo> videos, String nextPageToken, boolean hasMore) {
        this.videos = videos == null ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(videos));
        this.nextPageToken = nextPageToken == null ? "" : nextPageToken;
        this.hasMore = hasMore && !this.nextPageToken.isEmpty();
    }

    public static AdultVideoPage empty() {
        return new AdultVideoPage(Collections.emptyList(), "", false);
    }

    public List<AdultVideo> getVideos() { return videos; }
    public String getNextPageToken() { return nextPageToken; }
    public boolean hasMore() { return hasMore; }
}
