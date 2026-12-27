package app.morphe.extension.shared.adult;
import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import androidx.annotation.Nullable;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.Format;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.PlayabilityStatus;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.PlayerResponse;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.Status;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.StreamingData;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.ThumbnailEntry;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.ThumbnailList;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.VideoDetails;

/** Maps a normalized external item into YouTube's player-response protobuf. */
@SuppressWarnings("unused")
public final class AdultPlayerResponseBridge {
    private static final long TTL_MS=30L*60L*1000L;
    private static final int MAX_SESSIONS=300;
    private static final AtomicLong NEXT_ID=new AtomicLong(1L);
    private static final Map<String,Session> SESSIONS=new ConcurrentHashMap<>();
    private AdultPlayerResponseBridge(){}
    private static final class Session {
        final AdultVideo video;final List<AdultStreamCandidate> streams;final long expiresAt;
        Session(AdultVideo v,List<AdultStreamCandidate> s){video=v;streams=s;expiresAt=System.currentTimeMillis()+TTL_MS;}
    }
    /** Returns an internal 11-character ID that can be carried through a YouTube video card. */
    public static String register(AdultVideo video,List<AdultStreamCandidate> streams){
        String id=createId(NEXT_ID.getAndIncrement());
        registerForVideoId(id,video,streams);
        return id;
    }
    public static void registerForVideoId(String videoId,AdultVideo video,List<AdultStreamCandidate> streams){
        if(videoId==null||!videoId.matches("IBR[A-Z0-9]{8}"))throw new IllegalArgumentException("Invalid internal video ID");
        if(video==null||streams==null||streams.isEmpty())throw new IllegalArgumentException("Video and streams are required");
        List<AdultStreamCandidate> valid=new ArrayList<>();
        for(AdultStreamCandidate s:streams)if(s!=null&&s.isNativePlayerCandidate()&&!s.isExpired(System.currentTimeMillis()))valid.add(s);
        if(valid.isEmpty())throw new IllegalArgumentException("No compatible non-DRM stream");
        SESSIONS.put(videoId,new Session(video,valid));trim();
    }
    public static boolean hasSession(String videoId){
        Session s=videoId==null?null:SESSIONS.get(videoId);
        if(s==null)return false;
        if(System.currentTimeMillis()>=s.expiresAt){SESSIONS.remove(videoId,s);return false;}
        return true;
    }
    public static void unregister(String videoId){if(videoId!=null)SESSIONS.remove(videoId);}
    /** Rewrites only IDs previously registered by this bridge; ordinary YouTube responses pass through. */
    @Nullable public static byte[] rewrite(byte[] original,String videoId,boolean openingOrPlaying){
        if(videoId==null)return original;
        Session s=SESSIONS.get(videoId);if(s==null)return original;
        long now=System.currentTimeMillis();if(now>=s.expiresAt){SESSIONS.remove(videoId,s);return original;}
        try{
            StreamingData.Builder data=StreamingData.newBuilder();
            data.setExpiresInSeconds((int)Math.max(1L,Math.min(86400L,(s.expiresAt-now)/1000L)));
            AdultStreamCandidate hls=best(s.streams,AdultStreamCandidate.Protocol.HLS);
            AdultStreamCandidate dash=best(s.streams,AdultStreamCandidate.Protocol.DASH);
            for(AdultStreamCandidate c:s.streams){
                if(c.getProtocol()==AdultStreamCandidate.Protocol.PROGRESSIVE){
                    if(c.isAudioOnly()||c.isVideoOnly())data.addAdaptiveFormats(toFormat(c,s.video.getDurationMs()));
                    else data.addFormats(toFormat(c,s.video.getDurationMs()));
                }
            }
            if(hls!=null)data.setHlsManifestUrl(hls.getUrl());
            if(dash!=null)data.setDashManifestUrl(dash.getUrl());
            if(data.getFormatsCount()==0&&!data.hasHlsManifestUrl()&&!data.hasDashManifestUrl())return original;
            VideoDetails.Builder details=VideoDetails.newBuilder()
                    .setVideoId(videoId).setTitle(s.video.getTitle()).setOwnerChannelName(s.video.getCreator());
            if(s.video.getDurationMs()>0)details.setLengthSeconds((int)Math.min(Integer.MAX_VALUE,s.video.getDurationMs()/1000L));
            if(!s.video.getThumbnailUrl().isEmpty()){
                ThumbnailEntry thumb=ThumbnailEntry.newBuilder().setUrl(s.video.getThumbnailUrl()).setWidth(1280).setHeight(720).build();
                details.setThumbnail(ThumbnailList.newBuilder().addThumbnails(thumb).build());
            }
            return PlayerResponse.newBuilder()
                    .setPlayabilityStatus(PlayabilityStatus.newBuilder().setStatus(Status.OK).build())
                    .setVideoDetails(details.build()).setStreamingData(data.build()).build().toByteArray();
        }catch(Exception ignored){return original;}
    }
    /** Derives the Origin header from the Referer of an active stream session. */
    @Nullable public static String getOriginForMediaUrl(String mediaUrl){
        String referer=getRefererForMediaUrl(mediaUrl);
        if(referer==null||referer.isEmpty())return null;
        try{
            URI uri=URI.create(referer);
            String scheme=uri.getScheme(),host=uri.getHost();
            if(scheme==null||host==null)return null;
            int port=uri.getPort();
            return scheme+"://"+host+(port<0?"":":"+port);
        }catch(Exception ex){return null;}
    }
    /** Looks up the page Referer only for a URL inside an active stream session. */
    @Nullable public static String getRefererForMediaUrl(String mediaUrl){
        if(mediaUrl==null)return null;String host;
        try{host=URI.create(mediaUrl).getHost();}catch(Exception ex){return null;}
        if(host==null)return null;
        long now=System.currentTimeMillis();
        for(Map.Entry<String,Session> e:SESSIONS.entrySet()){
            Session s=e.getValue();if(now>=s.expiresAt){SESSIONS.remove(e.getKey(),s);continue;}
            for(AdultStreamCandidate c:s.streams){
                if(c.getReferer().isEmpty())continue;
                try{if(host.equalsIgnoreCase(URI.create(c.getUrl()).getHost()))return c.getReferer();}catch(Exception ignored){}
            }
        }
        return null;
    }
    private static Format toFormat(AdultStreamCandidate c,long durationMs){
        String mime=c.getMimeType();
        if(!c.getCodecs().isEmpty()&&!mime.toLowerCase().contains("codecs="))mime+="; codecs=\""+c.getCodecs()+"\"";
        int itag=c.getItag()>0?c.getItag():guessItag(c);
        Format.Builder b=Format.newBuilder().setItag(itag).setUrl(c.getUrl()).setMimeType(mime)
                .setBitrate((int)Math.min(Integer.MAX_VALUE,c.getBitrate()))
                .setWidth(c.getWidth()).setHeight(c.getHeight()).setFps(c.getFps());
        if(c.getContentLength()>0)b.setContentLength(c.getContentLength());
        if(durationMs>0)b.setApproxDurationMs(durationMs);
        if(c.isAudioOnly())b.setAudioChannels(2);
        return b.build();
    }
    private static int guessItag(AdultStreamCandidate c){
        String mime=c.getMimeType().toLowerCase();
        if(mime.contains("webm"))return c.isAudioOnly()?251:(c.isVideoOnly()?248:43);
        if(c.isAudioOnly())return 140;
        if(c.isVideoOnly())return 137;
        if(c.getHeight()>=2160)return 313;
        if(c.getHeight()>=1440)return 264;
        if(c.getHeight()>=1080)return 37;
        if(c.getHeight()>=720)return 22;
        return 18;
    }
    private static AdultStreamCandidate best(List<AdultStreamCandidate> streams,AdultStreamCandidate.Protocol p){
        return streams.stream().filter(s->s.getProtocol()==p)
                .max(Comparator.comparingLong(AdultStreamCandidate::getBitrate)
                        .thenComparingInt(AdultStreamCandidate::getHeight)).orElse(null);
    }
    private static String createId(long n){
        String s=Long.toString(n,36).toUpperCase(java.util.Locale.ROOT);
        String padded="00000000"+s;
        return "IBR"+padded.substring(padded.length()-8);
    }
    private static void trim(){
        if(SESSIONS.size()<=MAX_SESSIONS)return;
        long now=System.currentTimeMillis();
        SESSIONS.entrySet().removeIf(e->now>=e.getValue().expiresAt);
        if(SESSIONS.size()>MAX_SESSIONS)SESSIONS.keySet().stream().limit(SESSIONS.size()-MAX_SESSIONS).forEach(SESSIONS::remove);
    }
}
