package app.morphe.extension.shared.adult;
import java.util.ArrayList;
import com.google.android.libraries.youtube.media.interfaces.HttpHeader;
import app.morphe.extension.shared.patches.MediaHttpHeader;
import app.morphe.extension.shared.patches.MediaHttpRequest;
/** Adds only the source Referer needed by an active external stream; no cookies or auth. */
@SuppressWarnings("unused")
public final class AdultMediaRequestBridge {
    private AdultMediaRequestBridge(){}
    public static MediaHttpRequest rewrite(MediaHttpRequest request,Object callbacks){
        if(request==null)return null;
        String referer=AdultPlayerResponseBridge.getRefererForMediaUrl(request.patch_getUrl());
        if(referer==null||referer.isEmpty())return request;
        ArrayList<HttpHeader> old=request.patch_getHeaders();
        ArrayList<HttpHeader> headers=old==null?new ArrayList<>():new ArrayList<>(old);
        for(HttpHeader h:headers)if(h instanceof MediaHttpHeader){
            String name=((MediaHttpHeader)h).patch_getName();
            if(name!=null&&"referer".equalsIgnoreCase(name))return request;
        }
        headers.add(new HttpHeader("Referer",referer));
        return request.patch_withBodyAndHeaders(request.patch_getBody(),headers);
    }
}
