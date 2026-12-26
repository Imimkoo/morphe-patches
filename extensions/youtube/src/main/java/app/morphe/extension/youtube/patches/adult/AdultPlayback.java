package app.morphe.extension.youtube.patches.adult;

/** Playback capability returned separately from discovery metadata. */
public final class AdultPlayback {
    public enum Kind { PROGRESSIVE_MP4, HLS, DASH, OFFICIAL_EMBED, EXTERNAL_ONLY }

    private final Kind kind;
    private final String url;
    private final String mimeType;
    private final String referer;
    private final int width;
    private final int height;
    private final long bitrate;
    private final long expiresAtMs;

    public AdultPlayback(Kind kind, String url, String mimeType, String referer,
                         int width, int height, long bitrate, long expiresAtMs) {
        if (kind == null) throw new IllegalArgumentException("kind must not be null");
        if (kind != Kind.EXTERNAL_ONLY && (url == null || url.trim().isEmpty())) {
            throw new IllegalArgumentException("playback URL must not be blank");
        }
        this.kind = kind;
        this.url = url == null ? "" : url;
        this.mimeType = mimeType == null ? "" : mimeType;
        this.referer = referer == null ? "" : referer;
        this.width = Math.max(0, width);
        this.height = Math.max(0, height);
        this.bitrate = Math.max(0L, bitrate);
        this.expiresAtMs = Math.max(0L, expiresAtMs);
    }

    public Kind getKind() { return kind; }
    public String getUrl() { return url; }
    public String getMimeType() { return mimeType; }
    public String getReferer() { return referer; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public long getBitrate() { return bitrate; }
    public long getExpiresAtMs() { return expiresAtMs; }
}
