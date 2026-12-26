/*
 * Copyright 2026 Ibrahim.
 */
package app.morphe.extension.shared.sources;

import java.net.URI;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A source's declared playback option. Resolution is separate from discovery:
 * a video may be visible in a catalog without being playable in the native player.
 */
public final class PlaybackCandidate {
    public enum Kind {
        PROGRESSIVE,
        HLS,
        DASH,
        OFFICIAL_EMBED,
        EXTERNAL_ONLY
    }

    private final Kind kind;
    private final String url;
    private final String mimeType;
    private final Map<String, String> headers;
    private final int width;
    private final int height;
    private final long bitrate;
    private final long expiresAtMs;

    public PlaybackCandidate(
            Kind kind,
            String url,
            String mimeType,
            Map<String, String> headers,
            int width,
            int height,
            long bitrate,
            long expiresAtMs
    ) {
        if (kind == null) throw new IllegalArgumentException("kind must not be null");
        this.kind = kind;
        this.url = validateUrl(kind, url);
        this.mimeType = mimeType == null ? "" : mimeType.trim();
        this.headers = immutableHeaders(headers);
        if (width < 0 || height < 0 || bitrate < 0L || expiresAtMs < -1L) {
            throw new IllegalArgumentException("Playback dimensions, bitrate and expiry are invalid");
        }
        this.width = width;
        this.height = height;
        this.bitrate = bitrate;
        this.expiresAtMs = expiresAtMs;
    }

    public Kind getKind() { return kind; }
    public String getUrl() { return url; }
    public String getMimeType() { return mimeType; }
    public Map<String, String> getHeaders() { return headers; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public long getBitrate() { return bitrate; }
    public long getExpiresAtMs() { return expiresAtMs; }

    public boolean isPlayableByNativeStreamPipeline() {
        return kind == Kind.PROGRESSIVE || kind == Kind.HLS || kind == Kind.DASH;
    }

    private static String validateUrl(Kind kind, String value) {
        if (kind == Kind.EXTERNAL_ONLY && (value == null || value.trim().isEmpty())) return null;
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("A playback URL is required for " + kind);
        }
        URI uri = URI.create(value.trim());
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Playback URL must be absolute HTTPS without user info");
        }
        return uri.toString();
    }

    private static Map<String, String> immutableHeaders(Map<String, String> input) {
        if (input == null || input.isEmpty()) return Collections.emptyMap();
        Map<String, String> copy = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : input.entrySet()) {
            String name = entry.getKey();
            String value = entry.getValue();
            if (name == null || name.trim().isEmpty() || value == null
                    || name.indexOf('\r') >= 0 || name.indexOf('\n') >= 0
                    || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) {
                throw new IllegalArgumentException("Invalid HTTP header");
            }
            copy.put(name.trim(), value);
        }
        return Collections.unmodifiableMap(copy);
    }
}
