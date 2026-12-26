package app.morphe.extension.youtube.patches.adult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Provider-neutral adult video metadata. No YouTube ID is used as provider identity. */
public final class AdultVideo {
    private final String sourceId;
    private final String sourceVideoId;
    private final String title;
    private final String creator;
    private final String thumbnailUrl;
    private final String canonicalUrl;
    private final long durationMs;
    private final long publishedAtMs;
    private final List<String> tags;

    public AdultVideo(String sourceId, String sourceVideoId, String title, String creator,
                      String thumbnailUrl, String canonicalUrl, long durationMs,
                      long publishedAtMs, List<String> tags) {
        this.sourceId = required(sourceId, "sourceId");
        this.sourceVideoId = required(sourceVideoId, "sourceVideoId");
        this.title = title == null ? "" : title;
        this.creator = creator == null ? "" : creator;
        this.thumbnailUrl = thumbnailUrl == null ? "" : thumbnailUrl;
        this.canonicalUrl = required(canonicalUrl, "canonicalUrl");
        this.durationMs = Math.max(0L, durationMs);
        this.publishedAtMs = Math.max(0L, publishedAtMs);
        this.tags = tags == null ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(tags));
    }

    private static String required(String value, String name) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }

    public String getSourceId() { return sourceId; }
    public String getSourceVideoId() { return sourceVideoId; }
    public String getTitle() { return title; }
    public String getCreator() { return creator; }
    public String getThumbnailUrl() { return thumbnailUrl; }
    public String getCanonicalUrl() { return canonicalUrl; }
    public long getDurationMs() { return durationMs; }
    public long getPublishedAtMs() { return publishedAtMs; }
    public List<String> getTags() { return tags; }
}
