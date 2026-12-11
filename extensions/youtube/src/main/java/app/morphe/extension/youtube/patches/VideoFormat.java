/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.youtube.patches;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;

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

    private static volatile Boolean av1DecoderExists;

    /**
     * Injection point.
     */
    public static List<FormatInterface> hookAdaptiveFormats(@Nullable String videoId, @NonNull List<FormatInterface> adaptiveFormats) {
        List<FormatInterface> formats = keepBestCodecOnly(adaptiveFormats);
        DisableVideoCodecsPatch.observeAdaptiveFormats(videoId, false);

        return Utils.isNotEmpty(videoId) && !"zzzzzzzzzzz".equals(videoId) && !formats.isEmpty()
                ? privateHookAdaptiveFormats(videoId, formats)
                : formats;
    }

    private static List<FormatInterface> privateHookAdaptiveFormats(@NonNull String videoId, @NonNull List<FormatInterface> adaptiveFormats) {
        // Code added during patching.
        return adaptiveFormats;
    }

    /** AV1 = 3, VP9 = 2, AVC = 1, anything else = 0 (never removed). */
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

    private static List<FormatInterface> keepBestCodecOnly(List<FormatInterface> formats) {
        try {
            int best = 0;
            for (FormatInterface f : formats) {
                best = Math.max(best, codecRank(f));
            }
            // AV1 is only forced if the device has some AV1 decoder (hardware or software).
            if (best == 3 && !hasAv1Decoder()) best = 2;
            if (best < 2) return formats;

            final int bestRank = best;
            List<FormatInterface> result = new ArrayList<>(formats.size());
            for (FormatInterface f : formats) {
                int rank = codecRank(f);
                if (rank == 0 || rank >= bestRank) result.add(f);
            }
            if (result.isEmpty()) return formats;
            Logger.printDebug(() -> "Kept best codec rank " + bestRank
                    + ": " + result.size() + "/" + formats.size() + " formats");
            return result;
        } catch (Exception ex) {
            return formats;
        }
    }

    private static boolean hasAv1Decoder() {
        Boolean cached = av1DecoderExists;
        if (cached != null) return cached;
        boolean found = false;
        try {
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (info.isEncoder()) continue;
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
        av1DecoderExists = found;
        return found;
    }
}
