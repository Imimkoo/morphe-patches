/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.shared.patches;

import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.Utils;

@SuppressWarnings("unused")
public final class VideoFormat {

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
