package app.morphe.extension.shared.adult;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Normalized metadata for one public adult video. Provider IDs remain namespaced. */
public final class AdultVideo {
    private final String sourceId, sourceVideoId, title, creator, thumbnailUrl, canonicalUrl;
    private final long durationMs, publishedAtMs;
    private final List<String> tags;
    public AdultVideo(String sourceId, String sourceVideoId, String title, String creator,
                      String thumbnailUrl, String canonicalUrl, long durationMs,
                      long publishedAtMs, List<String> tags) {
        this.sourceId = required(sourceId, "sourceId");
        this.sourceVideoId = required(sourceVideoId, "sourceVideoId");
        this.title = clean(title);
        this.creator = clean(creator);
        this.thumbnailUrl = secureOrEmpty(thumbnailUrl);
        this.canonicalUrl = secureRequired(canonicalUrl, "canonicalUrl");
        this.durationMs = Math.max(0L, durationMs);
        this.publishedAtMs = Math.max(0L, publishedAtMs);
        this.tags = tags == null ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(tags));
    }
    private static String required(String v, String n) {
        if (v == null || v.trim().isEmpty()) throw new IllegalArgumentException(n + " is blank");
        return v.trim();
    }
    private static String secureRequired(String v, String n) {
        String safe = required(v, n);
        if (!safe.startsWith("https://")) throw new IllegalArgumentException(n + " must use HTTPS");
        return safe;
    }
    private static String secureOrEmpty(String v) {
        return v == null || !v.startsWith("https://") ? "" : v;
    }
    private static String clean(String v) { return v == null ? "" : v.replaceAll("\\s+", " ").trim(); }
    public String getSourceId() { return sourceId; }
    public String getSourceVideoId() { return sourceVideoId; }
    public String getStableId() { return sourceId + ":" + sourceVideoId; }
    public String getTitle() { return title; }
    public String getCreator() { return creator; }
    public String getThumbnailUrl() { return thumbnailUrl; }
    public String getCanonicalUrl() { return canonicalUrl; }
    public long getDurationMs() { return durationMs; }
    public long getPublishedAtMs() { return publishedAtMs; }
    public List<String> getTags() { return tags; }
}
