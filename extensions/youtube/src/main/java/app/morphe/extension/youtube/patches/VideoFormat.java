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

    // Empty string is the cached "not found" value; null means not queried yet.
    private static volatile String softwareAv1DecoderName;
    private static volatile String lastCreatedAv1DecoderName;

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
     * Prefer AV1 only when the selected software decoder reports support for the stream size.
     * VP9 and AVC are always retained as playback fallbacks.
     */
    private static List<FormatInterface> prioritizeCodecs(List<FormatInterface> formats) {
        try {
            final String softwareDecoder = getSoftwareAv1DecoderName();
            List<FormatInterface> av1Supported = new ArrayList<>();
            List<FormatInterface> av1Deferred = new ArrayList<>();
            List<FormatInterface> vp9 = new ArrayList<>();
            List<FormatInterface> avc = new ArrayList<>();
            List<FormatInterface> other = new ArrayList<>();

            for (FormatInterface format : formats) {
                switch (codecRank(format)) {
                    case 3:
                        if (softwareDecoder != null && softwareDecoderSupportsFormat(softwareDecoder, format)) {
                            av1Supported.add(format);
                        } else {
                            av1Deferred.add(format);
                        }
                        break;
                    case 2: vp9.add(format); break;
                    case 1: avc.add(format); break;
                    default: other.add(format); break;
                }
            }

            List<FormatInterface> ordered = new ArrayList<>(formats.size());
            ordered.addAll(av1Supported);
            ordered.addAll(vp9);
            ordered.addAll(avc);
            // Unsupported or unknown-size AV1 formats are omitted; VP9/AVC remain as safe fallbacks.
            ordered.addAll(other);

            Logger.printDebug(() -> "Codec priority: softwareAV1=" + softwareDecoder
                    + ", AV1 supported=" + av1Supported.size()
                    + ", AV1 deferred=" + av1Deferred.size()
                    + ", VP9=" + vp9.size()
                    + ", AVC=" + avc.size() + ", other=" + other.size()
                    + "; VP9/AVC fallback formats retained");
            return ordered;
        } catch (Exception ex) {
            Logger.printException(() -> "Could not prioritize adaptive video formats", ex);
            return formats;
        }
    }

    /**
     * Returns the name of a registered software-only AV1 decoder.
     * On the user's device, prefer the exact codec reported by Android's codec inspector.
     */
    @Nullable
    public static String getSoftwareAv1DecoderName() {
        String cached = softwareAv1DecoderName;
        if (cached != null) {
            return cached.isEmpty() ? null : cached;
        }

        String preferred = null;
        String fallback = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                    if (info.isEncoder() || !info.isSoftwareOnly()) continue;
                    for (String type : info.getSupportedTypes()) {
                        if (!"video/av01".equalsIgnoreCase(type)) continue;
                        if ("c2.android.av1.decoder".equalsIgnoreCase(info.getName())) {
                            preferred = info.getName();
                            break;
                        }
                        if (fallback == null) fallback = info.getName();
                    }
                    if (preferred != null) break;
                }
            } catch (Exception ex) {
                Logger.printException(() -> "Could not enumerate software AV1 decoders", ex);
            }
        }

        String selected = preferred != null ? preferred : fallback;
        softwareAv1DecoderName = selected == null ? "" : selected;
        Logger.printDebug(() -> "Software-only AV1 decoder selected: "
                + (selected == null ? "none" : selected));
        return selected;
    }

    public static boolean hasSoftwareAv1Decoder() {
        return getSoftwareAv1DecoderName() != null;
    }

    /** Checks whether a name is an AV1 decoder, excluding encoders. */
    public static boolean isAv1DecoderName(@Nullable String codecName) {
        if (codecName == null || codecName.isEmpty()) return false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false;
        try {
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (!info.isEncoder() && codecName.equalsIgnoreCase(info.getName())) {
                    for (String type : info.getSupportedTypes()) {
                        if ("video/av01".equalsIgnoreCase(type)) return true;
                    }
                    return false;
                }
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Could not identify MediaCodec name: " + codecName, ex);
        }
        return false;
    }

    /** Confirms that a decoder name is both software-only and AV1-capable. */
    public static boolean isSoftwareAv1DecoderName(@Nullable String codecName) {
        if (codecName == null || codecName.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return false;
        }
        try {
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (info.isEncoder() || !info.isSoftwareOnly()
                        || !codecName.equalsIgnoreCase(info.getName())) continue;
                for (String type : info.getSupportedTypes()) {
                    if ("video/av01".equalsIgnoreCase(type)) return true;
                }
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Could not verify software AV1 decoder: " + codecName, ex);
        }
        return false;
    }

    private static boolean softwareDecoderSupportsFormat(String decoderName, FormatInterface format) {
        final int width;
        final int height;
        try {
            width = format.patch_getWidth();
            height = format.patch_getHeight();
        } catch (Exception ex) {
            return false;
        }
        // Unknown dimensions cannot be verified against this software decoder.
        if (width <= 0 || height <= 0) return false;

        try {
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (!decoderName.equalsIgnoreCase(info.getName())
                        || info.isEncoder() || !info.isSoftwareOnly()) continue;
                MediaCodecInfo.CodecCapabilities capabilities = info.getCapabilitiesForType("video/av01");
                MediaCodecInfo.VideoCapabilities videoCapabilities = capabilities.getVideoCapabilities();
                return videoCapabilities != null && (
                        videoCapabilities.isSizeSupported(width, height)
                                || videoCapabilities.isSizeSupported(height, width));
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Could not check software AV1 size support", ex);
        }
        return false;
    }

    /** Called only after MediaCodec successfully creates an AV1 decoder instance. */
    public static void recordAv1DecoderCreated(@Nullable String codecName) {
        if (codecName == null || !isSoftwareAv1DecoderName(codecName)) return;
        lastCreatedAv1DecoderName = codecName;
        Logger.printDebug(() -> "Created software-only AV1 decoder instance: " + codecName);
    }

    /** Last software AV1 MediaCodec instance created in this app process; null until one is created. */
    @Nullable
    public static String getLastCreatedAv1DecoderName() {
        return lastCreatedAv1DecoderName;
    }
}
