/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.youtube.patches;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

@SuppressWarnings("unused")
public final class VideoFormat {

    public interface FormatInterface {
        // Methods are added during patching.
        String patch_getMimeType();
        int patch_getWidth();
        int patch_getHeight();
        int patch_getItag();
    }

    private static volatile Boolean softwareAv1DecoderExists;

    /**
     * Injection point.
     */
    public static List<FormatInterface> hookAdaptiveFormats(@Nullable String videoId, @NonNull List<FormatInterface> adaptiveFormats) {
        List<FormatInterface> formats = prioritizeCodecs(adaptiveFormats);
        DisableVideoCodecsPatch.observeAdaptiveFormats(videoId, false);

        return Utils.isNotEmpty(videoId) && !"zzzzzzzzzzz".equals(videoId) && !formats.isEmpty()
                ? privateHookAdaptiveFormats(videoId, formats)
                : formats;
    }

    private static List<FormatInterface> privateHookAdaptiveFormats(@NonNull String videoId, @NonNull List<FormatInterface> adaptiveFormats) {
        // Code added during patching.
        return adaptiveFormats;
    }

    /** AV1 = 3, VP9 = 2, AVC = 1, anything else = 0. */
    private static int codecRank(FormatInterface format) {
        try {
            String mime = format.patch_getMimeType();
            if (mime == null || !mime.regionMatches(true, 0, "video/", 0, 6)) return 0;
            String m = mime.toLowerCase(Locale.ROOT);
            if (m.contains("av01")) return 3;
            if (m.contains("vp09") || m.contains("vp9")) return 2;
            if (m.contains("avc")) return 1;
        } catch (Exception ignored) {
        }
        return 0;
    }

    /**
     * Prefer AV1 when Android exposes a software decoder, but NEVER discard VP9/AVC.
     * Keeping fallback formats is essential if a particular AV1 profile, resolution,
     * bit depth, or stream configuration cannot be decoded by the device.
     */
    private static List<FormatInterface> prioritizeCodecs(List<FormatInterface> formats) {
        try {
            final boolean softwareAv1 = hasSoftwareAv1Decoder();
            List<FormatInterface> av1 = new ArrayList<>();
            List<FormatInterface> vp9 = new ArrayList<>();
            List<FormatInterface> avc = new ArrayList<>();
            List<FormatInterface> other = new ArrayList<>();

            for (FormatInterface format : formats) {
                switch (codecRank(format)) {
                    case 3: av1.add(format); break;
                    case 2: vp9.add(format); break;
                    case 1: avc.add(format); break;
                    default: other.add(format); break;
                }
            }

            List<FormatInterface> ordered = new ArrayList<>(formats.size());
            if (softwareAv1) {
                ordered.addAll(av1);
                ordered.addAll(vp9);
                ordered.addAll(avc);
            } else {
                // AV1 remains visible as a last-resort candidate; the support override
                // below rejects it when no Android software AV1 decoder is present.
                ordered.addAll(vp9);
                ordered.addAll(avc);
                ordered.addAll(av1);
            }
            ordered.addAll(other);

            Logger.printDebug(() -> "Codec priority: softwareAV1=" + softwareAv1
                    + ", AV1=" + av1.size() + ", VP9=" + vp9.size()
                    + ", AVC=" + avc.size() + ", other=" + other.size()
                    + "; all fallback formats retained");
            return ordered;
        } catch (Exception ex) {
            return formats;
        }
    }

    /**
     * Returns true when Android exposes a software AV1 decoder.
     * This is capability discovery, not a guarantee of real-time playback performance.
     */
    static boolean hasSoftwareAv1Decoder() {
        Boolean cached = softwareAv1DecoderExists;
        if (cached != null) return cached;
        boolean found = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                    if (info.isEncoder() || !info.isSoftwareOnly()) continue;
                    for (String type : info.getSupportedTypes()) {
                        if ("video/av01".equalsIgnoreCase(type)) {
                            found = true;
                            break;
                        }
                    }
                    if (found) break;
                }
            } catch (Exception ignored) {
            }
        }
        softwareAv1DecoderExists = found;
        final boolean available = found;
        Logger.printDebug(() -> "AV1 software decoder available: " + available);
        return available;
    }
}
