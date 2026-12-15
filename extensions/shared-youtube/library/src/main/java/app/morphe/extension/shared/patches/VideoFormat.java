/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.shared.patches;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Build;

import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.Utils;

@SuppressWarnings("unused")
public final class VideoFormat {

    private static volatile String lastConfiguredVideoCodec = "--";
    private static volatile String lastConfiguredVideoDecoder = "--";

    /** Clear stale telemetry when YouTube switches to a different video. */
    public static void resetLastConfiguredVideoCodec() {
        lastConfiguredVideoCodec = "--";
        lastConfiguredVideoDecoder = "--";
    }

    /** The codec actually configured by MediaCodec, not the list of offered adaptive formats. */
    public static String getLastConfiguredVideoCodec() {
        return lastConfiguredVideoCodec;
    }

    /** Called immediately after MediaCodec.configure succeeds. Audio tracks are ignored. */
    public static void recordConfiguredVideoDecoder(MediaCodec codec, MediaFormat format) {
        try {
            if (format == null || !format.containsKey(MediaFormat.KEY_MIME)) return;
            String mime = format.getString(MediaFormat.KEY_MIME);
            if (mime == null || !mime.toLowerCase(java.util.Locale.ROOT).startsWith("video/")) return;

            String family = codecName(mime);
            if (family == null) return;
            lastConfiguredVideoCodec = family;
            lastConfiguredVideoDecoder = codec == null ? "MediaCodec" : codec.getName();
        } catch (Exception ignored) {
            // Telemetry must never interrupt decoder configuration or playback.
        }
    }

    /** Diagnostic decoder name, useful when testing software versus hardware decoding. */
    public static String getLastConfiguredVideoDecoder() {
        return lastConfiguredVideoDecoder;
    }

    /**
     * Lists regular AV1 decoder components exposed by Android's MediaCodec registry.
     * This is diagnostic only: it does not create a codec, select one, or alter YouTube's choice.
     */
    /**
     * Lists every video decoder exposed by Android MediaCodec, including software and hardware codecs.
     * This is an inventory of device capabilities; it does not force a specific decoder.
     */
    public static String getAvailableVideoDecoders() {
        return getAvailableDecoders("video/", false);
    }

    /** Lists all registered audio and video decoders on the device. */
    public static String getAvailableMediaDecoders() {
        return getAvailableDecoders(null, false);
    }

    /** Lists all registered AV1 decoders, retained for existing callers. */
    public static String getAvailableAv1Decoders() {
        return getAvailableDecoders("video/", true);
    }

    private static String getAvailableDecoders(String typePrefix, boolean av1Only) {
        try {
            Set<String> decoders = new LinkedHashSet<>();
            MediaCodecInfo[] codecInfos = new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos();
            for (MediaCodecInfo info : codecInfos) {
                if (info.isEncoder()) continue;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info.isAlias()) continue;

                Set<String> videoTypes = new LinkedHashSet<>();
                for (String type : info.getSupportedTypes()) {
                    String normalized = type.toLowerCase(java.util.Locale.ROOT);
                    if (typePrefix != null && !normalized.startsWith(typePrefix)) continue;
                    if (av1Only && !("video/av01".equals(normalized) || "video/av1".equals(normalized))) {
                        continue;
                    }

                    // Only include MIME types for which Android returns decoder capabilities.
                    try {
                        info.getCapabilitiesForType(type);
                    } catch (Exception unsupported) {
                        continue;
                    }
                    videoTypes.add(normalized);
                }
                if (videoTypes.isEmpty()) continue;

                String kind = "غير مصنف";
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    if (info.isHardwareAccelerated()) {
                        kind = "عتادي";
                    } else if (info.isSoftwareOnly()) {
                        kind = "برمجي";
                    }
                }

                StringBuilder entry = new StringBuilder(info.getName());
                entry.append(" — ");
                boolean firstType = true;
                for (String type : videoTypes) {
                    if (!firstType) entry.append(", ");
                    entry.append(type);
                    firstType = false;
                }
                entry.append(" (").append(kind).append(")");
                decoders.add(entry.toString());
            }

            if (decoders.isEmpty()) {
                return av1Only
                        ? "لا يوجد مفكك AV1 مسجل في Android MediaCodec."
                        : typePrefix == null
                            ? "لا توجد مفككات صوت أو فيديو مسجلة في Android MediaCodec."
                            : "لا توجد مفككات فيديو مسجلة في Android MediaCodec.";
            }

            StringBuilder result = new StringBuilder();
            for (String decoder : decoders) {
                if (result.length() > 0) result.append("\n");
                result.append("• ").append(decoder);
            }
            return result.toString();
        } catch (Exception ex) {
            return "تعذر قراءة قائمة مفككات MediaCodec: " + ex.getClass().getSimpleName();
        }
    }

    /** Codec families reported in the adaptive formats for each video; never changes selection. */
    private static final Map<String, String> videoCodecSummaries = new ConcurrentHashMap<>();

    private static String codecName(String mimeType) {
        if (mimeType == null) return null;
        String mime = mimeType.toLowerCase(java.util.Locale.ROOT);
        if (mime.contains("av01")) return "AV1";
        if (mime.contains("vp09") || mime.contains("vp9")) return "VP9";
        if (mime.contains("avc1") || mime.contains("video/avc")) return "AVC";
        if (mime.contains("hev1") || mime.contains("hvc1")) return "HEVC";
        return mime.startsWith("video/") ? mime.substring("video/".length()) : null;
    }

    /** Stream codec families seen for the requested video's adaptive formats. */
    public static String getVideoCodecSummary(@Nullable String videoId) {
        if (videoId == null || videoId.isEmpty()) return "—";
        return videoCodecSummaries.getOrDefault(videoId, "غير متاح");
    }

    private static void recordVideoCodecSummary(String videoId, List<FormatInterface> formats) {
        try {
            Set<String> codecs = new LinkedHashSet<>();
            for (FormatInterface format : formats) {
                String codec = codecName(format.patch_getMimeType());
                if (codec != null) codecs.add(codec);
            }
            if (!codecs.isEmpty()) {
                StringBuilder summary = new StringBuilder();
                for (String codec : codecs) {
                    if (summary.length() > 0) summary.append('/');
                    summary.append(codec);
                }
                videoCodecSummaries.put(videoId, summary.toString());
            }
        } catch (Exception ignored) {
            // Telemetry must never interfere with stream selection or playback.
        }
    }

    /**
     * Interface to use obfuscated methods.
     */
    public interface FormatInterface {
        // Methods are added during patching.
        String patch_getMimeType();
        int patch_getWidth();
        int patch_getHeight();
        int patch_getItag();
    }

    /**
     * Injection point.
     */
    public static List<FormatInterface> hookAdaptiveFormats(@Nullable String videoId, List<FormatInterface> adaptiveFormats) {
        if (Utils.isNotEmpty(videoId) && !"zzzzzzzzzzz".equals(videoId) && !adaptiveFormats.isEmpty()) {
            recordVideoCodecSummary(videoId, adaptiveFormats);
            return privateHookAdaptiveFormats(videoId, adaptiveFormats);
        }
        return adaptiveFormats;
    }

    private static List<FormatInterface> privateHookAdaptiveFormats(String videoId, List<FormatInterface> adaptiveFormats) {
        // Code added during patching.
        return adaptiveFormats;
    }
}
