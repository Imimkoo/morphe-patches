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

import android.media.MediaCodec;
import android.media.MediaCrypto;
import android.media.MediaFormat;
import android.view.Surface;
import android.os.Build;
import android.view.Display;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.youtube.settings.Settings;

/**
 * Preserves HDR controls and routes AV1 decoder creation to a verified software-only
 * Android MediaCodec. AV1 hardware decoders are never used through the hooked paths.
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

    private static final ExecutorService CODEC_RELEASE_EXECUTOR = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "Ibrahim-codec-release");
        thread.setDaemon(true);
        return thread;
    });

    private static final ThreadLocal<Boolean> ADAPTER_RELEASE_THREAD =
            ThreadLocal.withInitial(() -> false);

    // Remember the MIME type configured on each codec instance. This lets background
    // shutdown distinguish a video decoder from the audio decoder without guessing by name.
    private static final Map<MediaCodec, String> CONFIGURED_CODEC_MIME_TYPES =
            Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Replacement for MediaCodecAdapter.release().
     *
     * The asynchronous Media3 adapter shuts down its input queueing and callback HandlerThreads,
     * then can stop and release the MediaCodec. Those operations all happen inside adapter.release()
     * and can block ExoPlayer's playback thread. Run the complete AV1 adapter shutdown away from
     * that thread, irrespective of Activity callback ordering.
     */
    public static void releaseAdapter(Object adapter) {
        if (adapter == null) return;

        MediaCodec codec = findUnderlyingMediaCodec(adapter,
                Collections.newSetFromMap(new IdentityHashMap<>()), 0);
        String codecName = null;
        boolean softwareAv1 = false;
        try {
            if (codec != null) {
                codecName = codec.getName();
                softwareAv1 = VideoFormat.isSoftwareAv1DecoderName(codecName);
            }
        } catch (Throwable error) {
            Logger.printDebug(() -> "Ibrahim: could not inspect MediaCodecAdapter before release: "
                    + error.getClass().getSimpleName());
        }

        if (!softwareAv1) {
            invokeAdapterRelease(adapter);
            return;
        }

        final String releasedCodecName = codecName;
        final String adapterName = adapter.getClass().getName();
        Logger.printDebug(() -> "Ibrahim: queuing complete AV1 adapter shutdown: "
                + releasedCodecName + " via " + adapterName);
        CODEC_RELEASE_EXECUTOR.execute(() -> {
            ADAPTER_RELEASE_THREAD.set(true);
            long start = android.os.SystemClock.elapsedRealtime();
            try {
                invokeAdapterRelease(adapter);
                long duration = android.os.SystemClock.elapsedRealtime() - start;
                Logger.printDebug(() -> "Ibrahim: complete AV1 adapter shutdown finished in "
                        + duration + "ms: " + releasedCodecName);
            } catch (Throwable error) {
                Logger.printException(() -> "Ibrahim: complete AV1 adapter shutdown failed: "
                        + releasedCodecName, error);
            } finally {
                ADAPTER_RELEASE_THREAD.remove();
            }
        });
    }

    @Nullable
    private static MediaCodec findUnderlyingMediaCodec(Object candidate, Set<Object> visited, int depth) {
        if (candidate == null || depth > 4 || !visited.add(candidate)) return null;
        if (candidate instanceof MediaCodec mediaCodec) return mediaCodec;

        Class<?> type = candidate.getClass();
        while (type != null && type != Object.class) {
            for (Field field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                        || field.getType().isPrimitive()) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(candidate);
                    if (value instanceof MediaCodec mediaCodec) return mediaCodec;

                    // Follow only adapter/delegate objects. Do not walk Android framework internals.
                    String fieldType = field.getType().getName();
                    if (value != null && (fieldType.contains("MediaCodecAdapter")
                            || value.getClass().getName().contains("MediaCodecAdapter"))) {
                        MediaCodec nested = findUnderlyingMediaCodec(value, visited, depth + 1);
                        if (nested != null) return nested;
                    }
                } catch (Throwable ignored) {
                    // Try the next field; unknown wrappers will safely use synchronous release.
                }
            }
            type = type.getSuperclass();
        }
        return null;
    }

    private static void invokeAdapterRelease(Object adapter) {
        try {
            Method release = adapter.getClass().getMethod("release");
            release.setAccessible(true);
            release.invoke(adapter);
        } catch (InvocationTargetException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtimeException) throw runtimeException;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException("MediaCodecAdapter.release failed", cause);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Could not invoke MediaCodecAdapter.release", ex);
        }
    }

    /**
     * Replacement for YouTube's MediaCodec.release() call sites.
     * Any software video decoder is released on another thread while the app is leaving
     * the foreground. Audio decoders keep their normal synchronous release path.
     */
    public static void release(MediaCodec codec) {
        if (codec == null) return;
        // The complete adapter is already being released on our worker thread.
        // Avoid queueing the underlying MediaCodec.release() a second time.
        if (Boolean.TRUE.equals(ADAPTER_RELEASE_THREAD.get())) {
            CONFIGURED_CODEC_MIME_TYPES.remove(codec);
            codec.release();
            return;
        }
        boolean videoCodec = false;
        String codecName = "unknown";
        try {
            codecName = codec.getName();
            String configuredMime = CONFIGURED_CODEC_MIME_TYPES.remove(codec);
            videoCodec = configuredMime != null
                    ? configuredMime.regionMatches(true, 0, "video/", 0, 6)
                    : VideoFormat.isSoftwareVideoDecoderName(codecName);
        } catch (Throwable ignored) {
            // If the codec identity cannot be inspected, keep the safe synchronous release path.
        }

        if (!VideoInformation.isLeavingForeground() || !videoCodec) {
            CONFIGURED_CODEC_MIME_TYPES.remove(codec);
            codec.release();
            return;
        }

        final String releasedCodecName = codecName;
        Logger.printDebug(() -> "Ibrahim: asynchronous video decoder release started: "
                + releasedCodecName);
        CODEC_RELEASE_EXECUTOR.execute(() -> {
            try {
                codec.release();
                Logger.printDebug(() -> "Ibrahim: asynchronous video decoder release completed: "
                        + releasedCodecName);
            } catch (Throwable ex) {
                Logger.printException(() -> "Async video decoder release failed: "
                        + releasedCodecName, ex);
            }
        });
    }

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

    /** Compatibility method retained for the existing video-codec settings UI. */
    public static boolean isAvcAvailable() {
        return true;
    }

    /** Compatibility no-op retained for the existing adaptive-format observer. */
    public static void observeAdaptiveFormats(String videoId, boolean hasAv1) {
        // Codec format filtering has been removed. YouTube may see every format normally.
    }

    /**
     * AV1 is accepted only when a software-only Android decoder is available.
     * The MediaCodec creation hooks below then select that decoder by name.
     */
    public static int getCodecSupportOverride(String mimeType) {
        if (!"video/av01".equalsIgnoreCase(mimeType)) {
            return -1;
        }
        return VideoFormat.hasSoftwareAv1Decoder() ? 1 : 0;
    }

    /**
     * Replacement for YouTube's MediaCodec.createByCodecName(String) call sites.
     * If YouTube requested an AV1 decoder, redirect it to the verified software-only
     * decoder. If none exists, fail this AV1 initialization so the player can try VP9/AVC.
     */
    public static MediaCodec createByCodecName(String requestedCodecName) throws IOException {
        if (VideoFormat.isAv1DecoderName(requestedCodecName)) {
            // Do not inherit YouTube's requested AV1 implementation: always apply
            // Ibrahim's ranked software-only list (platform C2 first, dav1d fallback).
            return createSoftwareAv1Decoder(null);
        }
        return MediaCodec.createByCodecName(requestedCodecName);
    }

    /**
     * MIME-based AV1 creation never uses Android's implicit MIME selector.
     * That selector may choose a hardware decoder.
     */
    public static MediaCodec createDecoderByType(String mimeType) throws IOException {
        if (!"video/av01".equalsIgnoreCase(mimeType)) {
            return MediaCodec.createDecoderByType(mimeType);
        }
        return createSoftwareAv1Decoder(null);
    }

    /**
     * Intercepts MediaCodec.configure. Record the real decoder and MIME only after
     * Android successfully accepts the requested format.
     */
    public static void configure(MediaCodec codec, MediaFormat format, Surface surface,
                                 MediaCrypto crypto, int flags) {
        codec.configure(format, surface, crypto, flags);
        if (format == null || !format.containsKey(MediaFormat.KEY_MIME)) {
            CONFIGURED_CODEC_MIME_TYPES.remove(codec);
            return;
        }

        String mimeType = format.getString(MediaFormat.KEY_MIME);
        if (mimeType == null || mimeType.isEmpty()) {
            CONFIGURED_CODEC_MIME_TYPES.remove(codec);
            return;
        }
        CONFIGURED_CODEC_MIME_TYPES.put(codec, mimeType);
        int width = format.containsKey(MediaFormat.KEY_WIDTH)
                ? format.getInteger(MediaFormat.KEY_WIDTH) : 0;
        int height = format.containsKey(MediaFormat.KEY_HEIGHT)
                ? format.getInteger(MediaFormat.KEY_HEIGHT) : 0;
        VideoFormat.recordConfiguredVideoDecoder(codec.getName(), mimeType, width, height);
    }

    /**
     * Try every verified software-only AV1 decoder in priority order.
     * A failed software implementation falls through to the next software one;
     * hardware AV1 is never used as a fallback.
     */
    private static MediaCodec createSoftwareAv1Decoder(String preferredName) throws IOException {
        String[] available = VideoFormat.getSoftwareAv1DecoderNames();
        List<String> candidates = new ArrayList<>();
        if (preferredName != null && VideoFormat.isSoftwareAv1DecoderName(preferredName)) {
            candidates.add(preferredName);
        }
        for (String name : available) {
            if (VideoFormat.isSoftwareAv1DecoderName(name) && !candidates.contains(name)) {
                candidates.add(name);
            }
        }
        if (candidates.isEmpty()) {
            throw new IOException("No software-only AV1 decoder is available; hardware AV1 is disabled.");
        }

        Exception lastFailure = null;
        for (String name : candidates) {
            try {
                MediaCodec codec = MediaCodec.createByCodecName(name);
                VideoFormat.recordAv1DecoderCreated(codec.getName());
                Logger.printDebug(() -> "Created software-only AV1 decoder: " + codec.getName());
                return codec;
            } catch (IOException | RuntimeException ex) {
                lastFailure = ex;
                Logger.printException(() -> "Software AV1 decoder creation failed: " + name, ex);
            }
        }

        IOException failure = new IOException(
                "All available software-only AV1 decoders failed to initialize; hardware AV1 remains disabled.");
        if (lastFailure != null) failure.initCause(lastFailure);
        throw failure;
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
