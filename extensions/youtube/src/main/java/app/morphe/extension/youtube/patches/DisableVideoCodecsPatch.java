/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * Original hard forked code:
 * https://github.com/ReVanced/revanced-patches/commit/724e6d61b2ecd868c1a9a37d465a688e83a74799
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.youtube.patches;

import android.os.Build;
import android.view.Display;

import app.morphe.extension.youtube.settings.Settings;

/**
 * Legacy class retained for settings compatibility and HDR controls only.
 * Codec filtering is intentionally disabled: stream selection is left to YouTube.
 */
@SuppressWarnings({"unused", "deprecation", "RedundantSuppression"})
public class DisableVideoCodecsPatch {

    // Keep old enum values so existing preferences can be read safely during migration.
    public enum VideoCodec {
        DEFAULT,
        AV1,
        VP9,
        AVC
    }

    private static final int[] EMPTY_ARRAY_INT = new int[0];
    private static final int[] HDR_TYPES = getHdrTypes();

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

    /** Clean installs use normal YouTube codec selection. */
    public static VideoCodec getDefaultVideoCodec() {
        return VideoCodec.DEFAULT;
    }

    /** Ignore any legacy saved AV1/VP9/AVC preference. */
    public static VideoCodec getVideoCodec() {
        return VideoCodec.DEFAULT;
    }

    /** Compatibility no-op: do not exclude VP9. */
    public static boolean allowVP9() {
        return true;
    }

    /** Compatibility no-op: do not exclude AV1, AVC, or any other video codec. */
    public static boolean allowCodec(String mimeType) {
        return true;
    }

    /** Compatibility no-op retained for the existing adaptive-format observer. */
    public static void observeAdaptiveFormats(String videoId, boolean hasAv1) {
        // Codec format filtering has been removed. YouTube may see every format normally.
    }

    /** Compatibility for the retired AVC selector; no codec filtering is active. */
    public static boolean isAvcAvailable() {
        return true;
    }

    /**
     * Codec support override: -1 lets YouTube run its original check for other codecs;
     * 1 accepts AV1 only when a hardware decoder is present; 0 explicitly rejects AV1.
     */
    public static int getCodecSupportOverride(String mimeType) {
        if (!"video/av01".equalsIgnoreCase(mimeType)) {
            return -1;
        }
        return VideoFormat.hasHardwareAv1Decoder() ? 1 : 0;
    }

    /** Injection point for the independent HDR settings. */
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

    private static boolean containsHdrType(int[] types, int type) {
        for (int existing : types) {
            if (existing == type) {
                return true;
            }
        }
        return false;
    }
}
