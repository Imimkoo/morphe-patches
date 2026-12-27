package app.morphe.extension.shared.adult;

import java.util.ArrayList;

import com.google.android.libraries.youtube.media.interfaces.HttpHeader;

import app.morphe.extension.shared.patches.MediaHttpHeader;
import app.morphe.extension.shared.patches.MediaHttpRequest;

/** Adds only source-specific Referer and Origin headers for active external stream sessions. */
@SuppressWarnings("unused")
public final class AdultMediaRequestBridge {
    private AdultMediaRequestBridge() {}

    public static MediaHttpRequest rewrite(MediaHttpRequest request, Object callbacks) {
        if (request == null) return null;
        String mediaUrl = request.patch_getUrl();
        String referer = AdultPlayerResponseBridge.getRefererForMediaUrl(mediaUrl);
        String origin = AdultPlayerResponseBridge.getOriginForMediaUrl(mediaUrl);
        if ((referer == null || referer.isEmpty()) && (origin == null || origin.isEmpty())) {
            return request;
        }

        ArrayList<HttpHeader> oldHeaders = request.patch_getHeaders();
        ArrayList<HttpHeader> headers = oldHeaders == null
                ? new ArrayList<>() : new ArrayList<>(oldHeaders);
        boolean hasReferer = false;
        boolean hasOrigin = false;

        for (HttpHeader header : headers) {
            if (!(header instanceof MediaHttpHeader)) continue;
            String name = ((MediaHttpHeader) header).patch_getName();
            if (name == null) continue;
            hasReferer |= "referer".equalsIgnoreCase(name);
            hasOrigin |= "origin".equalsIgnoreCase(name);
        }

        boolean changed = false;
        if (!hasReferer && referer != null && !referer.isEmpty()) {
            headers.add(new HttpHeader("Referer", referer));
            changed = true;
        }
        if (!hasOrigin && origin != null && !origin.isEmpty()) {
            headers.add(new HttpHeader("Origin", origin));
            changed = true;
        }
        return changed
                ? request.patch_withBodyAndHeaders(request.patch_getBody(), headers)
                : request;
    }
}
