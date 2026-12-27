package app.morphe.extension.youtube.patches.adult;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import app.morphe.extension.shared.adult.AdultStreamCandidate;
import app.morphe.extension.shared.adult.AdultVideo;
/** Conservative public-page parser for cards, standard metadata and visible stream fields. */
final class AdultHtmlParser {
    static final class Card { final AdultVideo video; Card(AdultVideo v){video=v;} }
    private static final Pattern ANCHOR=Pattern.compile("<a\\b([^>]*?)href\\s*=\\s*(['\\\"])(.*?)\\2([^>]*)>(.*?)</a>",Pattern.CASE_INSENSITIVE|Pattern.DOTALL);
    private static final Pattern ATTR=Pattern.compile("([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(['\\\"])(.*?)\\2",Pattern.CASE_INSENSITIVE|Pattern.DOTALL);
    private static final Pattern STREAM=Pattern.compile("(?i)(?:setVideoUrlHigh|setVideoUrlLow|setVideoUrl|setVideoHLS|videoUrl|video_url|hlsManifestUrl|dashManifestUrl|manifestUrl|file|src)\\s*(?:\\(|:|=)\\s*['\\\"]((?:https?:)?\\/\\/[^'\\\"]+|/[^'\\\"]+)",Pattern.CASE_INSENSITIVE);
    private static final Pattern STREAM_URL=Pattern.compile("(?i)stream_url_[^=\\s]+\\s*=\\s*['\\\"]([^'\\\"]+)");
    private static final Pattern DURATION=Pattern.compile("(?:[0-9]{1,2}:)?[0-9]{1,2}:[0-9]{2}");
    private AdultHtmlParser(){}
    static List<Card> parseCards(String html,String pageUrl,String sourceId,Pattern videoPath,String sourceDomain){
        List<Card> out=new ArrayList<>();Map<String,Boolean> seen=new LinkedHashMap<>();
        Matcher m=ANCHOR.matcher(html==null?"":html);
        while(m.find()&&out.size()<60){
            String href=decode(m.group(3));String absolute=resolve(pageUrl,href);
            if(absolute.isEmpty()||!absolute.startsWith("https://"))continue;
            String pathQuery;
            try{URL u=new URL(absolute);if(!hostMatches(u.getHost(),sourceDomain))continue;pathQuery=u.getPath()+(u.getQuery()==null?"":"?"+u.getQuery());}
            catch(Exception ex){continue;}
            if(!videoPath.matcher(pathQuery).find()||seen.put(absolute,Boolean.TRUE)!=null)continue;
            Map<String,String> a=attributes(m.group(1)+" "+m.group(4));
            String inner=m.group(5);Map<String,String> inside=attributes(inner);
            String title=first(a.get("title"),a.get("aria-label"),inside.get("alt"),clean(inner));
            if(title.length()<3)continue;
            String thumb=first(a.get("data-thumb"),a.get("data-src"),a.get("src"),imageSource(inner));
            long duration=parseDuration(firstMatch(DURATION,inner));
            try{out.add(new Card(new AdultVideo(sourceId,videoId(absolute),title,"",resolve(pageUrl,thumb),absolute,duration,0,null)));}
            catch(Exception ignored){}
        }
        return out;
    }
    static AdultVideo parseMetadata(String html,String pageUrl,String sourceId,String id){
        String title=first(meta(html,"og:title"),meta(html,"twitter:title"),htmlTitle(html));
        String creator=first(meta(html,"author"),meta(html,"og:site_name"));
        String thumb=first(meta(html,"og:image"),meta(html,"twitter:image"));
        long duration=parseDigits(first(meta(html,"video:duration"),meta(html,"duration")))*1000L;
        return new AdultVideo(sourceId,id,title,creator,resolve(pageUrl,thumb),pageUrl,duration,0,null);
    }
    static List<AdultStreamCandidate> parseStreams(String html,String pageUrl,String mediaDomain,String referer){
        List<AdultStreamCandidate> out=new ArrayList<>();
        if(hasDrmMarker(html))return out;
        Map<String,Boolean> seen=new LinkedHashMap<>();
        collect(STREAM,html,pageUrl,mediaDomain,referer,out,seen);
        collect(STREAM_URL,html,pageUrl,mediaDomain,referer,out,seen);
        return out;
    }
    private static void collect(Pattern pattern,String html,String pageUrl,String domain,String referer,
                                List<AdultStreamCandidate> out,Map<String,Boolean> seen){
        Matcher m=pattern.matcher(html==null?"":html);
        while(m.find()&&out.size()<30){
            String raw=decode(m.group(1)).replace("\\/","/");
            if(raw.startsWith("//"))raw="https:"+raw;
            String address=resolve(pageUrl,raw);
            if(address.isEmpty()||!address.startsWith("https://")||seen.put(address,Boolean.TRUE)!=null)continue;
            String path,host;
            try{URL u=new URL(address);path=u.getPath().toLowerCase(Locale.ROOT);host=u.getHost();}
            catch(Exception ex){continue;}
            if(!hostMatches(host,domain))continue;
            AdultStreamCandidate.Protocol protocol;String mime;
            if(path.endsWith(".m3u8")){protocol=AdultStreamCandidate.Protocol.HLS;mime="application/x-mpegURL";}
            else if(path.endsWith(".mpd")){protocol=AdultStreamCandidate.Protocol.DASH;mime="application/dash+xml";}
            else if(isProgressiveContainer(path)){
                protocol=AdultStreamCandidate.Protocol.PROGRESSIVE;
                mime=progressiveMime(path);
            }else continue;
            int height=qualityHeight(m.group(0));
            try{out.add(new AdultStreamCandidate(protocol,address,mime,"",0,0,height,0,0,-1,0,
                    mime.startsWith("audio/"),false,referer,null,false));}catch(Exception ignored){}
        }
    }
    private static boolean isProgressiveContainer(String path){
        return path.endsWith(".mp4")||path.endsWith(".m4v")||path.endsWith(".webm")
                ||path.endsWith(".m4a")||path.endsWith(".mp3")||path.endsWith(".mkv")
                ||path.endsWith(".mka")||path.endsWith(".flv")||path.endsWith(".ts")
                ||path.endsWith(".m2ts")||path.endsWith(".mpg")||path.endsWith(".mpeg")
                ||path.endsWith(".ogg")||path.endsWith(".ogv")||path.endsWith(".oga")
                ||path.endsWith(".wav")||path.endsWith(".aac");
    }
    private static String progressiveMime(String path){
        if(path.endsWith(".webm"))return "video/webm";
        if(path.endsWith(".m4a"))return "audio/mp4";
        if(path.endsWith(".mp3"))return "audio/mpeg";
        if(path.endsWith(".mkv"))return "video/x-matroska";
        if(path.endsWith(".mka"))return "audio/x-matroska";
        if(path.endsWith(".flv"))return "video/x-flv";
        if(path.endsWith(".ts")||path.endsWith(".m2ts"))return "video/mp2t";
        if(path.endsWith(".mpg")||path.endsWith(".mpeg"))return "video/mp2p";
        if(path.endsWith(".ogg")||path.endsWith(".ogv"))return "video/ogg";
        if(path.endsWith(".oga"))return "audio/ogg";
        if(path.endsWith(".wav"))return "audio/wav";
        if(path.endsWith(".aac"))return "audio/aac";
        return "video/mp4";
    }
    private static boolean hasDrmMarker(String html){
        String s=html==null?"":html.toLowerCase(Locale.ROOT);
        return s.contains("\"hasdrm\":true")||s.contains("\"has_drm\":true")||
               s.contains("\"drmprotected\":true")||s.contains("widevinelicenseserver");
    }
    private static int qualityHeight(String value){
        Matcher m=Pattern.compile("(?i)(2160|1440|1080|720|540|480|360|240)p").matcher(value==null?"":value);
        return m.find()?Integer.parseInt(m.group(1)):0;
    }
    private static String meta(String html,String name){
        String s=html==null?"":html;
        Pattern p=Pattern.compile("<meta[^>]+(?:property|name)=['\\\"]"+Pattern.quote(name)+"['\\\"][^>]+content=['\\\"]([^'\\\"]+)",Pattern.CASE_INSENSITIVE);
        Matcher m=p.matcher(s);if(m.find())return clean(m.group(1));
        p=Pattern.compile("<meta[^>]+content=['\\\"]([^'\\\"]+)['\\\"][^>]+(?:property|name)=['\\\"]"+Pattern.quote(name)+"['\\\"]",Pattern.CASE_INSENSITIVE);
        m=p.matcher(s);return m.find()?clean(m.group(1)):"";
    }
    private static String htmlTitle(String html){
        Matcher m=Pattern.compile("<title[^>]*>(.*?)</title>",Pattern.CASE_INSENSITIVE|Pattern.DOTALL).matcher(html==null?"":html);
        return m.find()?clean(m.group(1)):"";
    }
    private static Map<String,String> attributes(String text){
        Map<String,String> out=new LinkedHashMap<>();Matcher m=ATTR.matcher(text==null?"":text);
        while(m.find())out.put(m.group(1).toLowerCase(Locale.ROOT),decode(m.group(3)));return out;
    }
    private static String imageSource(String html){
        Matcher m=Pattern.compile("<img[^>]+(?:src|data-src|data-thumb)=['\\\"]([^'\\\"]+)",Pattern.CASE_INSENSITIVE).matcher(html==null?"":html);
        return m.find()?decode(m.group(1)):"";
    }
    private static String videoId(String address){
        try{URL u=new URL(address);String q=u.getQuery();if(q!=null)for(String p:q.split("&"))if(p.startsWith("viewkey="))return p.substring(8);
            String[] parts=u.getPath().split("/");return parts.length==0?address:parts[parts.length-1].replaceAll("[^A-Za-z0-9_-]","");}
        catch(Exception ex){return Integer.toHexString(address.hashCode());}
    }
    private static long parseDuration(String s){
        try{if(s==null||s.isEmpty())return 0;long n=0;for(String p:s.split(":"))n=n*60+Long.parseLong(p);return n*1000;}catch(Exception ex){return 0;}
    }
    private static long parseDigits(String s){try{return Long.parseLong(s==null?"":s.replaceAll("[^0-9]",""));}catch(Exception ex){return 0;}}
    private static String resolve(String base,String value){if(value==null||value.isEmpty())return "";try{return new URL(new URL(base),value).toString();}catch(Exception ex){return "";}}
    private static boolean hostMatches(String host,String domain){
        String h=host==null?"":host.toLowerCase(Locale.ROOT),d=domain==null?"":domain.toLowerCase(Locale.ROOT);
        return h.equals(d)||h.endsWith("."+d);
    }
    private static String clean(String s){return decode(s==null?"":s.replaceAll("<[^>]*>"," ")).replaceAll("\\s+"," ").trim();}
    private static String decode(String s){return s==null?"":s.replace("&amp;","&").replace("&quot;","\\\"").replace("&#39;","'").replace("&lt;","<").replace("&gt;",">").replace("\\u0026","&").replace("\\/","/");}
    private static String first(String...values){for(String v:values)if(v!=null&&!v.trim().isEmpty())return v.trim();return "";}
    private static String firstMatch(Pattern p,String s){Matcher m=p.matcher(s==null?"":s);return m.find()?m.group():"";}
}
