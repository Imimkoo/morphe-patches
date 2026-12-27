package app.morphe.extension.shared.adult;
import java.net.URI;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Explicitly classified, non-DRM playback option exposed by a provider. */
public final class AdultStreamCandidate {
    public enum Protocol { PROGRESSIVE, HLS, DASH, SMOOTH_STREAMING, EMBED_ONLY, EXTERNAL_ONLY }
    private final Protocol protocol;
    private final String url, mimeType, codecs, referer;
    private final int itag, width, height, fps;
    private final long bitrate, contentLength, expiresAtMs;
    private final boolean audioOnly, videoOnly;
    private final Map<String,String> headers;

    public AdultStreamCandidate(Protocol protocol, String url, String mimeType, String codecs,
            int itag, int width, int height, int fps, long bitrate, long contentLength,
            long expiresAtMs, boolean audioOnly, boolean videoOnly, String referer,
            Map<String,String> headers, boolean drmProtected) {
        if (protocol == null) throw new IllegalArgumentException("protocol is required");
        if (drmProtected) throw new IllegalArgumentException("DRM-protected streams are not supported");
        this.protocol = protocol;
        this.url = validateUrl(protocol, url);
        this.mimeType = mimeType == null || mimeType.trim().isEmpty() ? defaultMime(protocol,this.url) : mimeType.trim();
        this.codecs = codecs == null ? "" : codecs.trim();
        this.itag = Math.max(0,itag); this.width=Math.max(0,width); this.height=Math.max(0,height);
        this.fps=Math.max(0,fps); this.bitrate=Math.max(0L,bitrate);
        this.contentLength=Math.max(0L,contentLength); this.expiresAtMs=Math.max(0L,expiresAtMs);
        this.audioOnly=audioOnly; this.videoOnly=videoOnly;
        if(audioOnly && videoOnly) throw new IllegalArgumentException("Invalid audio/video flags");
        this.referer = referer != null && referer.startsWith("https://") ? referer : "";
        this.headers = safeHeaders(headers);
    }
    private static String validateUrl(Protocol p,String value) {
        if(p==Protocol.EXTERNAL_ONLY) return "";
        if(value==null || value.trim().isEmpty()) throw new IllegalArgumentException("Stream URL is blank");
        if(!value.startsWith("https://")) throw new IllegalArgumentException("Stream URL must use HTTPS");
        if(p==Protocol.EMBED_ONLY) return value.trim();
        try { URI uri=URI.create(value.trim()); if(uri.getHost()==null) throw new IllegalArgumentException(); }
        catch(Exception ex){ throw new IllegalArgumentException("Invalid stream URL",ex); }
        return value.trim();
    }
    private static String defaultMime(Protocol p,String url) {
        if(p==Protocol.HLS) return "application/x-mpegURL";
        if(p==Protocol.DASH) return "application/dash+xml";
        String s=url.toLowerCase(Locale.ROOT);
        if(s.contains(".webm")) return "video/webm";
        if(s.contains(".m4a")) return "audio/mp4";
        if(s.contains(".mp3")) return "audio/mpeg";
        if(s.contains(".mp4")||s.contains(".m4v")) return "video/mp4";
        return "application/octet-stream";
    }
    /** Cookies, authorization and arbitrary headers are deliberately rejected. */
    private static Map<String,String> safeHeaders(Map<String,String> input) {
        if(input==null || input.isEmpty()) return Collections.emptyMap();
        Map<String,String> result=new LinkedHashMap<>();
        for(Map.Entry<String,String> e:input.entrySet()) {
            String k=e.getKey(),v=e.getValue();
            if(k==null||v==null) continue;
            if("referer".equalsIgnoreCase(k)||"origin".equalsIgnoreCase(k)||"user-agent".equalsIgnoreCase(k)) result.put(k,v);
        }
        return Collections.unmodifiableMap(result);
    }
    public Protocol getProtocol(){return protocol;} public String getUrl(){return url;}
    public String getMimeType(){return mimeType;} public String getCodecs(){return codecs;}
    public int getItag(){return itag;} public int getWidth(){return width;} public int getHeight(){return height;}
    public int getFps(){return fps;} public long getBitrate(){return bitrate;}
    public long getContentLength(){return contentLength;} public long getExpiresAtMs(){return expiresAtMs;}
    public boolean isAudioOnly(){return audioOnly;} public boolean isVideoOnly(){return videoOnly;}
    public String getReferer(){return referer;} public Map<String,String> getHeaders(){return headers;}
    public boolean isNativePlayerCandidate(){
        if(protocol==Protocol.HLS || protocol==Protocol.DASH) return true;
        if(protocol!=Protocol.PROGRESSIVE) return false;
        String mime=mimeType.toLowerCase(Locale.ROOT);
        // The native YouTube player is only offered formats it can identify reliably.
        // Other containers remain visible as source capabilities but are not misreported as playable.
        return mime.startsWith("video/mp4") || mime.startsWith("video/webm")
                || mime.startsWith("audio/mp4") || mime.startsWith("audio/webm");
    }
    public boolean isExpired(long now){return expiresAtMs>0&&now>=expiresAtMs;}
}
