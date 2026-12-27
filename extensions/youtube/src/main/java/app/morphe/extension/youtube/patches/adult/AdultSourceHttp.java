package app.morphe.extension.youtube.patches.adult;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
/** Bounded HTTPS client. No cookies, credentials, challenge solvers or cross-site redirects. */
final class AdultSourceHttp {
    static final class Response {
        final int status; final String body; final String finalUrl;
        Response(int status,String body,String finalUrl){this.status=status;this.body=body;this.finalUrl=finalUrl;}
    }
    private static final int MAX_BYTES=4*1024*1024;
    private AdultSourceHttp(){}
    static Response get(String address,String allowedDomain,String referer)throws Exception{
        URL url=new URL(address);
        if(!"https".equalsIgnoreCase(url.getProtocol())||!hostMatches(url.getHost(),allowedDomain))
            throw new IllegalArgumentException("Request host is not an approved HTTPS source");
        HttpURLConnection c=(HttpURLConnection)url.openConnection();
        c.setRequestMethod("GET");c.setConnectTimeout(8000);c.setReadTimeout(10000);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36");
        c.setRequestProperty("Accept","text/html,application/json;q=0.9,*/*;q=0.5");
        if(referer!=null&&referer.startsWith("https://"))c.setRequestProperty("Referer",referer);
        try{
            int status=c.getResponseCode();
            if(status>=300&&status<400)throw new IllegalStateException("Source redirected the request; cross-site redirects are not followed");
            InputStream in=status>=400?c.getErrorStream():c.getInputStream();
            return new Response(status,in==null?"":read(in),c.getURL().toString());
        }finally{c.disconnect();}
    }
    private static String read(InputStream stream)throws Exception{
        try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[8192];int n,total=0;
            while((n=in.read(buffer))!=-1){total+=n;if(total>MAX_BYTES)throw new IllegalStateException("Source response exceeded 4 MB");out.write(buffer,0,n);}
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
    private static boolean hostMatches(String host,String domain){
        String h=host==null?"":host.toLowerCase(Locale.ROOT),d=domain==null?"":domain.toLowerCase(Locale.ROOT);
        return h.equals(d)||h.endsWith("."+d);
    }
}
