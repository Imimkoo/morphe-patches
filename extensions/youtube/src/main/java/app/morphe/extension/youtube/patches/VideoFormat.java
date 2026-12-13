/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.youtube.patches;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Build;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
    private static volatile String[] softwareAv1DecoderNames;
    private static volatile String lastCreatedAv1DecoderName;
    private static volatile String lastConfiguredVideoDecoderDiagnostic = "لم يتم تهيئة مفكك فيديو بعد.";

    // A failed AV1 attempt is remembered per video so a real failure can use VP9/AVC.
    private static final java.util.Set<String> AV1_FAILED_VIDEOS =
            Collections.synchronizedSet(new java.util.HashSet<String>());

    /** Last successfully configured video format per video, retained across audio-only playback. */
    private static final Map<String, PlaybackCodecProfile> PLAYBACK_PROFILES =
            Collections.synchronizedMap(new LinkedHashMap<String, PlaybackCodecProfile>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, PlaybackCodecProfile> eldest) {
                    return size() > 64;
                }
            });

    private static final class PlaybackCodecProfile {
        final int codecRank;
        final int width;
        final int height;

        PlaybackCodecProfile(int codecRank, int width, int height) {
            this.codecRank = codecRank;
            this.width = width;
            this.height = height;
        }
    }

    /**
     * Injection point.
     */
    public static List<FormatInterface> hookAdaptiveFormats(@Nullable String videoId, @NonNull List<FormatInterface> adaptiveFormats) {
        List<FormatInterface> formats = prioritizeCodecs(videoId, adaptiveFormats);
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

    private static List<FormatInterface> prioritizeCodecs(@Nullable String videoId, List<FormatInterface> formats) {
        try {
            final String[] softwareDecoders = getSoftwareAv1DecoderNames();
            List<FormatInterface> av1Supported = new ArrayList<>();
            List<FormatInterface> av1Unverified = new ArrayList<>();
            List<FormatInterface> vp9 = new ArrayList<>();
            List<FormatInterface> avc = new ArrayList<>();
            List<FormatInterface> other = new ArrayList<>();

            for (FormatInterface format : formats) {
                switch (codecRank(format)) {
                    case 3:
                        // Check every software AV1 decoder. Never discard uncertain AV1 formats.
                        if (softwareDecoderSupportsFormat(softwareDecoders, format)) {
                            av1Supported.add(format);
                        } else {
                            av1Unverified.add(format);
                        }
                        break;
                    case 2: vp9.add(format); break;
                    case 1: avc.add(format); break;
                    default: other.add(format); break;
                }
            }

            PlaybackCodecProfile previous = videoId == null ? null : PLAYBACK_PROFILES.get(videoId);
            List<FormatInterface> ordered = new ArrayList<>(formats.size());
            boolean av1UnverifiedAddedEarly = false;

            // A foreground player can be recreated after background audio-only playback.
            // For the same video, keep the last successfully playing codec first.
            // If the last codec was AV1, try all remaining AV1 candidates before changing
            // to VP9/AVC; decoder configure can still reject them and normal fallbacks remain.
            if (previous != null && previous.codecRank == 3) {
                sortNearPreviousResolution(av1Supported, previous);
                sortNearPreviousResolution(av1Unverified, previous);
                ordered.addAll(av1Supported);
                ordered.addAll(av1Unverified);
                av1UnverifiedAddedEarly = true;
                ordered.addAll(vp9);
                ordered.addAll(avc);
            } else if (previous != null && previous.codecRank == 2 && !vp9.isEmpty()) {
                sortNearPreviousResolution(vp9, previous);
                ordered.addAll(vp9);
                ordered.addAll(av1Supported);
                ordered.addAll(avc);
            } else if (previous != null && previous.codecRank == 1 && !avc.isEmpty()) {
                sortNearPreviousResolution(avc, previous);
                ordered.addAll(avc);
                ordered.addAll(vp9);
                ordered.addAll(av1Supported);
            } else {
                ordered.addAll(av1Supported);
                ordered.addAll(vp9);
                ordered.addAll(avc);
            }

            // Unverified AV1 stays available; when AV1 was previously working it is
            // already ahead of fallbacks, otherwise it is kept after safe formats.
            if (!av1UnverifiedAddedEarly) {
                ordered.addAll(av1Unverified);
            }
            ordered.addAll(other);

            final String previousCodec = previous == null ? "none"
                    : previous.codecRank == 3 ? "AV1"
                    : previous.codecRank == 2 ? "VP9" : "AVC";
            Logger.printDebug(() -> "Codec priority for video " + videoId + ": previous="
                    + previousCodec + ", softwareAV1=" + java.util.Arrays.toString(softwareDecoders)
                    + ", AV1 supported=" + av1Supported.size()
                    + ", AV1 unverified=" + av1Unverified.size()
                    + ", VP9=" + vp9.size() + ", AVC=" + avc.size()
                    + ", other=" + other.size() + "; previous video codec retained when available");
            return ordered;
        } catch (Exception ex) {
            Logger.printException(() -> "Could not prioritize adaptive video formats", ex);
            return formats;
        }
    }


    private static void sortNearPreviousResolution(List<FormatInterface> formats,
                                                    PlaybackCodecProfile previous) {
        formats.sort((left, right) -> Long.compare(
                resolutionDistance(left, previous),
                resolutionDistance(right, previous)));
    }

    private static long resolutionDistance(FormatInterface format, PlaybackCodecProfile previous) {
        try {
            long widthDistance = Math.abs((long) format.patch_getWidth() - previous.width);
            long heightDistance = Math.abs((long) format.patch_getHeight() - previous.height);
            return widthDistance * 1_000_000L + heightDistance;
        } catch (Exception ignored) {
            return Long.MAX_VALUE;
        }
    }

    /**
     * Enumerates software-only AV1 decoders, preferring the standard Android decoder
     * and retaining the dav1d Codec2 decoder as a second implementation.
     */
    @NonNull
    public static String[] getSoftwareAv1DecoderNames() {
        String[] cached = softwareAv1DecoderNames;
        if (cached != null) return cached.clone();

        List<String> discovered = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                    if (info.isEncoder() || !info.isSoftwareOnly()) continue;
                    for (String type : info.getSupportedTypes()) {
                        if ("video/av01".equalsIgnoreCase(type)) {
                            if (!discovered.contains(info.getName())) discovered.add(info.getName());
                            break;
                        }
                    }
                }
            } catch (Exception ex) {
                Logger.printException(() -> "Could not enumerate software AV1 decoders", ex);
            }
        }

        // Prefer Android's platform AV1 software decoder first on this device, then dav1d.
        // Maximum advertised resolution is only a capability ceiling, not a measure of
        // decoding speed or CPU cost, so it must not outrank the known platform decoder.
        discovered.sort((left, right) -> {
            int leftRank = decoderTieBreakRank(left);
            int rightRank = decoderTieBreakRank(right);
            if (leftRank != rightRank) return Integer.compare(leftRank, rightRank);
            return Long.compare(maxSupportedPixelArea(right), maxSupportedPixelArea(left));
        });

        String[] selected = discovered.toArray(new String[0]);
        softwareAv1DecoderNames = selected;
        Logger.printDebug(() -> "Software-only AV1 decoders ranked by max advertised resolution: "
                + java.util.Arrays.toString(selected));
        return selected.clone();
    }

    private static long maxSupportedPixelArea(String decoderName) {
        try {
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (info.isEncoder() || !info.isSoftwareOnly()
                        || !decoderName.equalsIgnoreCase(info.getName())) continue;
                MediaCodecInfo.VideoCapabilities video = info.getCapabilitiesForType("video/av01")
                        .getVideoCapabilities();
                long maxWidth = video.getSupportedWidths().getUpper();
                long maxHeight = video.getSupportedHeights().getUpper();
                return maxWidth * maxHeight;
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Could not rank AV1 decoder capability: " + decoderName, ex);
        }
        return 0L;
    }

    private static int decoderTieBreakRank(String name) {
        if ("c2.android.av1.decoder".equalsIgnoreCase(name)) return 0;
        if ("c2.android.av1-dav1d.decoder".equalsIgnoreCase(name)) return 1;
        return 2;
    }

    @Nullable
    public static String getSoftwareAv1DecoderName() {
        String[] names = getSoftwareAv1DecoderNames();
        return names.length == 0 ? null : names[0];
    }

    public static boolean hasSoftwareAv1Decoder() {
        return getSoftwareAv1DecoderNames().length > 0;
    }

    /**
     * Returns true only when Android exposes a hardware-accelerated decoder for the
     * requested MIME type. Used to avoid advertising VP9 support based on the much
     * more limited software-only decoder on devices that have no suitable hardware.
     */
    public static boolean hasHardwareDecoderForMime(@Nullable String mimeType) {
        if (mimeType == null || mimeType.isEmpty()
                || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return false;
        }
        try {
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (info.isEncoder() || !info.isHardwareAccelerated()) continue;
                for (String supportedType : info.getSupportedTypes()) {
                    if (mimeType.equalsIgnoreCase(supportedType)) {
                        final String decoderName = info.getName();
                        Logger.printDebug(() -> "Ibrahim detected hardware decoder "
                                + decoderName + " for " + mimeType);
                        return true;
                    }
                }
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Could not enumerate hardware decoders for " + mimeType, ex);
        }
        return false;
    }

    /**
     * Selects a software-only AV1 decoder using the complete requested MediaFormat.
     * This checks the actual profile/size/rate constraints instead of assuming that
     * every decoder advertising video/av01 can handle every AV1 stream.
     */
    @Nullable
    public static String findSoftwareAv1DecoderForFormat(@Nullable MediaFormat format) {
        if (format == null || !format.containsKey(MediaFormat.KEY_MIME)) return null;
        String mimeType = format.getString(MediaFormat.KEY_MIME);
        if (mimeType == null || !"video/av01".equalsIgnoreCase(mimeType)) return null;

        String[] decoderNames = getSoftwareAv1DecoderNames();
        for (String decoderName : decoderNames) {
            try {
                for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                    if (info.isEncoder() || !info.isSoftwareOnly()
                            || !decoderName.equalsIgnoreCase(info.getName())) continue;
                    MediaCodecInfo.CodecCapabilities capabilities =
                            info.getCapabilitiesForType("video/av01");
                    if (capabilities.isFormatSupported(format)) {
                        Logger.printDebug(() -> "Software AV1 decoder supports requested format: " + decoderName);
                        return info.getName();
                    }
                }
            } catch (Exception ex) {
                Logger.printException(() -> "Software AV1 format check failed for " + decoderName, ex);
            }
        }
        Logger.printDebug(() -> "No software-only AV1 decoder supports requested MediaFormat");
        return null;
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

    /** Confirms that a decoder name is a software-only video decoder, regardless of codec. */
    public static boolean isSoftwareVideoDecoderName(@Nullable String codecName) {
        if (codecName == null || codecName.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return false;
        }
        try {
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (info.isEncoder() || !info.isSoftwareOnly()
                        || !codecName.equalsIgnoreCase(info.getName())) continue;
                for (String type : info.getSupportedTypes()) {
                    if (type != null && type.toLowerCase(Locale.ROOT).startsWith("video/")) return true;
                }
                return false;
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Could not verify software video decoder: " + codecName, ex);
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


    private static boolean softwareDecoderSupportsFormat(String[] decoderNames, FormatInterface format) {
        if (decoderNames == null || decoderNames.length == 0) return false;

        final int width;
        final int height;
        try {
            width = format.patch_getWidth();
            height = format.patch_getHeight();
        } catch (Exception ex) {
            return false;
        }
        // Unknown dimensions stay available, but are not promoted above known-safe fallbacks.
        if (width <= 0 || height <= 0) return false;

        for (String decoderName : decoderNames) {
            try {
                for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                    if (!decoderName.equalsIgnoreCase(info.getName())
                            || info.isEncoder() || !info.isSoftwareOnly()) continue;
                    MediaCodecInfo.CodecCapabilities capabilities = info.getCapabilitiesForType("video/av01");
                    MediaCodecInfo.VideoCapabilities videoCapabilities = capabilities.getVideoCapabilities();
                    if (videoCapabilities != null && (
                            videoCapabilities.isSizeSupported(width, height)
                                    || videoCapabilities.isSizeSupported(height, width))) {
                        return true;
                    }
                }
            } catch (Exception ex) {
                Logger.printException(() -> "Could not check software AV1 size support for " + decoderName, ex);
            }
        }
        return false;
    }

    private static int codecRankForMime(@Nullable String mimeType) {
        if (mimeType == null) return 0;
        String value = mimeType.toLowerCase(Locale.ROOT);
        if (value.contains("av01")) return 3;
        if (value.contains("vp09") || value.contains("vp9")) return 2;
        if (value.contains("avc")) return 1;
        return 0;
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

    /** Called after MediaCodec.configure succeeds, so the panel can report the actual configured MIME. */
    public static void recordConfiguredVideoDecoder(@Nullable String codecName, @Nullable String mimeType,
                                                    int width, int height) {
        if (mimeType == null || !mimeType.toLowerCase(Locale.ROOT).startsWith("video/")) return;
        String diagnostic = "Decoder: " + (codecName == null ? "unknown" : codecName)
                + " | MIME: " + mimeType
                + " | " + width + "x" + height;
        lastConfiguredVideoDecoderDiagnostic = diagnostic;

        int rank = codecRankForMime(mimeType);
        String videoId = VideoInformation.getStartingOrPlayingVideoId();
        if (rank > 0 && videoId != null && !videoId.isEmpty()) {
            PlaybackCodecProfile old = PLAYBACK_PROFILES.get(videoId);
            boolean keepAv1 = old != null
                    && old.codecRank == 3
                    && rank != 3
                    && hasSoftwareAv1Decoder()
                    && !AV1_FAILED_VIDEOS.contains(videoId);
            if (keepAv1) {
                Logger.printDebug(() -> "Keeping AV1 profile, ignoring transient downgrade for " + videoId);
                return;
            }
            if (rank == 3) AV1_FAILED_VIDEOS.remove(videoId);
            PLAYBACK_PROFILES.put(videoId, new PlaybackCodecProfile(rank, width, height));
            Logger.printDebug(() -> "Saved codec profile for video " + videoId + ": "
                    + mimeType + " " + width + "x" + height);
        }
        Logger.printDebug(() -> "Configured video decoder: " + diagnostic);
    }

    public static void recordAv1Failure(@Nullable String videoId) {
        if (videoId != null && !videoId.isEmpty()) {
            AV1_FAILED_VIDEOS.add(videoId);
            Logger.printDebug(() -> "Recorded AV1 decoder failure for video " + videoId);
        }
    }

    @NonNull
    public static String[] mimeTypesForVideo(@Nullable String videoId) {
        if (videoId == null) return new String[0];
        PlaybackCodecProfile profile = PLAYBACK_PROFILES.get(videoId);
        if (profile == null) return new String[0];
        switch (profile.codecRank) {
            case 3: return new String[]{"video/av01"};
            case 2: return new String[]{"video/x-vnd.on2.vp9"};
            case 1: return new String[]{"video/avc"};
            default: return new String[0];
        }
    }

    @NonNull
    public static String getLastConfiguredVideoDecoderDiagnostic() {
        return lastConfiguredVideoDecoderDiagnostic;
    }
}
