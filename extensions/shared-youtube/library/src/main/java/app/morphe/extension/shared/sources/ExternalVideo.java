/*
 * Copyright 2026 Ibrahim.
 * External-source model for the unified video platform.
 *
 * This file is added to the user's Morphe fork. Third-party provider code must
 * retain its own license and attribution when adapted.
 */
package app.morphe.extension.shared.sources;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Provider-neutral metadata for a video discovered outside YouTube. */
public final class ExternalVideo {
    private final String sourceId;
    private final String videoId;
    private final String title;
    private final String creator;
    private final String sourceUrl;
    private final String thumbnailUrl;
    private final long durationMs;
    private final long publishedAtMs;
    private final List<String> tags;

    public ExternalVideo(
            String sourceId,
            String videoId,
            String title,
            String creator,
            String sourceUrl,
            String thumbnailUrl,
            long durationMs,
            long publishedAtMs,
            List<String> tags
    ) {
        this.sourceId = requireId(sourceId, "sourceId");
        this.videoId = requireId(videoId, "videoId");
        this.title = requireText(title, "title");
        this.creator = creator == null ? "" : creator.trim();
        this.sourceUrl = requireHttpsUrl(sourceUrl, "sourceUrl");
        this.thumbnailUrl = optionalHttpUrl(thumbnailUrl);
        if (durationMs < -1L) {
            throw new IllegalArgumentException("durationMs must be -1 (unknown) or non-negative");
        }
        if (publishedAtMs < -1L) {
            throw new IllegalArgumentException("publishedAtMs must be -1 (unknown) or non-negative");
        }
        this.durationMs = durationMs;
        this.publishedAtMs = publishedAtMs;
        List<String> safeTags = new ArrayList<>();
        if (tags != null) {
            for (String tag : tags) {
                if (tag != null && !tag.trim().isEmpty()) {
                    safeTags.add(tag.trim());
                }
            }
        }
        this.tags = Collections.unmodifiableList(safeTags);
    }

    public String getSourceId() { return sourceId; }
    public String getVideoId() { return videoId; }
    public String getTitle() { return title; }
    public String getCreator() { return creator; }
    public String getSourceUrl() { return sourceUrl; }
    public String getThumbnailUrl() { return thumbnailUrl; }
    public long getDurationMs() { return durationMs; }
    public long getPublishedAtMs() { return publishedAtMs; }
    public List<String> getTags() { return tags; }

    /** Stable identity across pages and providers; never deduplicate on title alone. */
    public String getCanonicalKey() {
        return sourceId.length() + ":" + sourceId + videoId.length() + ":" + videoId;
    }

    private static String requireId(String value, String field) {
        String id = requireText(value, field);
        if (!id.matches("[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}")) {
            throw new IllegalArgumentException(field + " contains unsupported characters");
        }
        return id;
    }

    private static String requireText(String value, String field) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value.trim();
    }

    private static String requireHttpsUrl(String value, String field) {
        String url = requireText(value, field);
        URI uri = URI.create(url);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getUserInfo() != null) {
            throw new IllegalArgumentException(field + " must be an absolute HTTPS URL without user info");
        }
        return uri.toString();
    }

    private static String optionalHttpUrl(String value) {
        if (value == null || value.trim().isEmpty()) return null;
        String url = value.trim();
        URI uri = URI.create(url);
        String scheme = uri.getScheme();
        if (uri.getHost() == null || uri.getUserInfo() != null
                || !("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException("thumbnailUrl must be an absolute HTTP(S) URL");
        }
        return uri.toString();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof ExternalVideo)) return false;
        ExternalVideo that = (ExternalVideo) other;
        return sourceId.equals(that.sourceId) && videoId.equals(that.videoId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(sourceId, videoId);
    }
}
