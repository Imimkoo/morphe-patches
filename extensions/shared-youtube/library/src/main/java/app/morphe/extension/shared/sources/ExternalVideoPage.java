/*
 * Copyright 2026 Ibrahim.
 */
package app.morphe.extension.shared.sources;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One page returned by a source adapter. The continuation token remains source-owned. */
public final class ExternalVideoPage {
    private final List<ExternalVideo> videos;
    private final String nextPageToken;

    public ExternalVideoPage(List<ExternalVideo> videos, String nextPageToken) {
        List<ExternalVideo> copy = new ArrayList<>();
        if (videos != null) {
            for (ExternalVideo video : videos) {
                if (video != null) copy.add(video);
            }
        }
        this.videos = Collections.unmodifiableList(copy);
        this.nextPageToken = nextPageToken == null || nextPageToken.trim().isEmpty()
                ? null : nextPageToken;
    }

    public List<ExternalVideo> getVideos() { return videos; }
    public String getNextPageToken() { return nextPageToken; }
    public boolean hasNextPage() { return nextPageToken != null; }

    public static ExternalVideoPage empty() {
        return new ExternalVideoPage(Collections.emptyList(), null);
    }
}
