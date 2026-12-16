/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches/pull/2634
 *
 * Original hard forked code:
 * https://github.com/ReVanced/revanced-patches/commit/724e6d61b2ecd868c1a9a37d465a688e83a74799
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.youtube.patches;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.view.Display;

import androidx.annotation.Nullable;

import java.util.List;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.settings.SharedYouTubeSettings;
import app.morphe.extension.shared.spoof.ClientType;
import app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch;
import app.morphe.extension.youtube.settings.Settings;

@SuppressWarnings({"unused", "deprecation", "RedundantSuppression"})
public class DisableVideoCodecsPatch {

    public enum VideoCodec {
        DEFAULT,
        VP9,
        AVC
    }

    /**
     * Same as MediaFormat.MIMETYPE_VIDEO_AV1, which is only available with Android 10 and newer.
     */
    private static final String MIMETYPE_VIDEO_AV1 = "video/av01";

    /**
     * Resolved on first use and not in a static initializer, because the default value of
     * {@link Settings#VIDEO_CODEC} comes from this class.
     */
    @Nullable
    private static volatile VideoCodec videoCodec;

    private static final int[] EMPTY_ARRAY_INT = new int[0];

    /**
     * HDR types YouTube checks via {@link Display.HdrCapabilities#getSupportedHdrTypes()}.
     * HLG is the type HyperOS often omits even when the decoder can play YouTube HDR.
     */
    private static final int[] HDR_TYPES = getHdrTypes();

    /**
     * @return Equivalent of Display.HdrCapabilities.HDR_TYPES
     */
    private static int[] getHdrTypes() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return new int[]{
                    Display.HdrCapabilities.HDR_TYPE_HLG,
                    Display.HdrCapabilities.HDR_TYPE_HDR10,
                    Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS,
                    Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION
            };
        }

        return new int[]{
                Display.HdrCapabilities.HDR_TYPE_HLG,
                Display.HdrCapabilities.HDR_TYPE_HDR10,
                Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION
        };
    }

    /**
     * Injection point.
     */
    public static int[] overrideSupportedHdrTypes(Display.HdrCapabilities capabilities) {
        if (Settings.DISABLE_HDR_VIDEO.get()) {
            return EMPTY_ARRAY_INT;
        }

        int[] original = capabilities == null
                ? EMPTY_ARRAY_INT
                : capabilities.getSupportedHdrTypes();
        if (!Settings.FORCE_HDR_VIDEO.get()) {
            return original;
        }

        return unionHdrTypes(original);
    }

    private static int[] unionHdrTypes(int[] original) {
        if (original.length == 0) {
            return HDR_TYPES.clone();
        }

        int missingCount = 0;
        for (int forced : HDR_TYPES) {
            if (!containsHdrType(original, forced)) {
                missingCount++;
            }
        }
        if (missingCount == 0) {
            return original;
        }

        int[] result = new int[original.length + missingCount];
        System.arraycopy(original, 0, result, 0, original.length);
        int index = original.length;
        for (int forced : HDR_TYPES) {
            if (!containsHdrType(original, forced)) {
                result[index++] = forced;
            }
        }
        return result;
    }

    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    private static boolean containsHdrType(int[] types, int type) {
        for (int existing : types) {
            if (existing == type) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return If AVC can be forced, which needs spoofing to be off or a spoof client that has AVC formats.
     */
    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    public static boolean isAvcAvailable() {
        return !SpoofVideoStreamsPatch.isPatchIncluded()
                || !SharedYouTubeSettings.SPOOF_VIDEO_STREAMS.get() || List.of(
                ClientType.ANDROID_CREATOR,
                ClientType.ANDROID_VR_DASH,
                ClientType.ANDROID_VR_SABR,
                ClientType.ANDROID_VR_EXPERIMENTAL,
                ClientType.VISIONOS_1_02,
                ClientType.VISIONOS_1_06).contains(Settings.SPOOF_VIDEO_STREAMS_CLIENT_TYPE.get());
    }

    /**
     * @return DEFAULT when Ibrahim's bundled dav1d bridge is available, or Android exposes
     *         a usable AV1 MediaCodec decoder. VP9 is only the fallback when neither path exists.
     */
    public static VideoCodec getDefaultVideoCodec() {
        return hasAv1Decoder() ? VideoCodec.DEFAULT : VideoCodec.VP9;
    }

    private static boolean hasAv1Decoder() {
        // Prefer Ibrahim Player's app-bundled VideoLAN dav1d. The target phone may have no
        // AV1 MediaCodec decoder at all; that must not force YouTube to discard AV1 streams.
        if (IbrahimDav1dRendererFactory.isAvailable()) {
            Logger.printDebug(() -> "Using Ibrahim bundled VideoLAN dav1d as the AV1 decoder");
            return true;
        }

        // AV1 decoder capability reporting in Android MediaCodec starts at Android 10.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return false;
        }

        try {
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (info.isEncoder() || info.isAlias()) {
                    continue;
                }
                for (String type : info.getSupportedTypes()) {
                    if (!MIMETYPE_VIDEO_AV1.equalsIgnoreCase(type)) {
                        continue;
                    }
                    try {
                        info.getCapabilitiesForType(type);
                    } catch (Exception unsupported) {
                        continue;
                    }

                    final String kind = info.isHardwareAccelerated()
                            ? "hardware"
                            : info.isSoftwareOnly() ? "software" : "unclassified";
                    Logger.printDebug(() -> "Found AV1 decoder (" + kind + "): " + info.getName());
                    return true;
                }
            }
        } catch (Exception ex) {
            Logger.printException(() -> "hasAv1Decoder failure", ex);
        }

        Logger.printDebug(() -> "No usable AV1 decoder found");
        return false;
    }

    /**
     * Prioritize Android's dav1d AV1 software decoder. Other codec order is preserved,
     * so this affects only AV1 decoder selection in ExoPlayer.
     */
    public static MediaCodecInfo[] preferDav1dAv1Decoder(MediaCodecInfo[] codecInfos) {
        if (codecInfos == null || codecInfos.length < 2 || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return codecInfos;
        }

        java.util.ArrayList<MediaCodecInfo> preferred = new java.util.ArrayList<>();
        java.util.ArrayList<MediaCodecInfo> remaining = new java.util.ArrayList<>();

        for (MediaCodecInfo info : codecInfos) {
            boolean dav1dAv1 = false;
            try {
                if (!info.isEncoder() && !info.isAlias() && info.isSoftwareOnly()
                        && info.getName().toLowerCase(java.util.Locale.ROOT).contains("dav1d")) {
                    for (String type : info.getSupportedTypes()) {
                        if (MIMETYPE_VIDEO_AV1.equalsIgnoreCase(type)) {
                            info.getCapabilitiesForType(type);
                            dav1dAv1 = true;
                            break;
                        }
                    }
                }
            } catch (Exception ignored) {
                dav1dAv1 = false;
            }

            if (dav1dAv1) preferred.add(info);
            else remaining.add(info);
        }

        if (preferred.isEmpty()) return codecInfos;
        preferred.addAll(remaining);
        Logger.printDebug(() -> "Prioritizing Android dav1d AV1 decoder: " + preferred.get(0).getName());
        return preferred.toArray(new MediaCodecInfo[0]);
    }

    private static VideoCodec resolveVideoCodec() {
        VideoCodec codec = Settings.VIDEO_CODEC.get();
        if (codec == VideoCodec.AVC && !isAvcAvailable()) {
            return VideoCodec.VP9;
        }
        return codec;
    }

    /**
     * @return The codec in use, which is VP9 if AVC is selected but cannot be forced.
     */
    public static VideoCodec getVideoCodec() {
        VideoCodec codec = videoCodec;
        if (codec == null) {
            codec = resolveVideoCodec();
            videoCodec = codec;
        }
        return codec;
    }

    /**
     * Injection point.
     */
    public static boolean allowVP9() {
        final boolean allowed = getVideoCodec() != VideoCodec.AVC;
        if (!allowed) {
            Logger.printVerbose(() -> "VP9 not allowed");
        }
        return allowed;
    }

    /**
     * Injection point.
     */
    public static boolean allowCodec(String mimeType) {
        final boolean allowed = !(getVideoCodec() == VideoCodec.VP9 && MIMETYPE_VIDEO_AV1.equals(mimeType));
        if (!allowed) {
            Logger.printVerbose(() -> "Codec not allowed: " + mimeType);
        }
        return allowed;
    }
}
