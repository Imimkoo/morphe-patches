/*
 * Copyright 2026.
 * Ibrahim playback-buffer controller.
 *
 * This controller only changes ExoPlayer's shouldContinueLoading decision.
 * It does not change disk cache, persistent downloads, SABR request policy,
 * codec selection, or the player's byte/memory safety limit.
 */
package app.morphe.extension.youtube.patches;

import android.os.SystemClock;

import app.morphe.extension.youtube.settings.Settings;

@SuppressWarnings("unused")
public final class PlaybackBufferPatch {
    /*
     * ExoPlayer's load controller treats a buffered duration above its normal
     * stop range as "enough buffered". Returning this sentinel makes its native
     * shouldContinueLoading decision stop requesting more media.
     */
    private static final long FORCED_STOP_BUFFERED_US = 120_000_000L;
    private static final long BUFFER_OBSERVATION_STALE_MS = 2500L;
    private static final long MIN_TARGET_MS = 500L;
    private static final long MIN_GAP_MS = 100L;

    /*
     * Keep the legacy enum because Settings.java and previously saved preference
     * values may still reference it. Ibrahim's new controller does not scale the
     * byte limit or use this setting.
     */
    public enum PlaybackBufferSize {
        DEFAULT(1),
        LOW(2),
        MEDIUM(4),
        MAXIMUM(8);

        private static final int MAX_BYTE_LIMIT = 128 * 1024 * 1024;
        private final int multiplier;

        PlaybackBufferSize(int multiplier) {
            this.multiplier = multiplier;
        }

        public long scaleBufferedDurationUs(long bufferedUs) {
            return this == DEFAULT ? bufferedUs : bufferedUs / multiplier;
        }

        public int scaleByteLimit(int bytes) {
            if (this == DEFAULT) return bytes;
            final long scaled = (long) bytes * multiplier;
            return (int) Math.min(scaled, Math.max(bytes, MAX_BYTE_LIMIT));
        }
    }

    private static final Object CONTROL_LOCK = new Object();

    private static volatile long playbackGeneration;
    private static long controllerGeneration = -1L;
    private static boolean holdingLoading;

    private static volatile long lastObservedBufferedDurationMs = -1L;
    private static volatile long lastObservedBufferUpdateMs = -1L;
    private static volatile boolean lastDecisionHolding;

    private PlaybackBufferPatch() { }

    /** Reset the hysteresis and live telemetry when a different video starts or is seeked back. */
    public static void onPlaybackStarted() {
        synchronized (CONTROL_LOCK) {
            playbackGeneration++;
            controllerGeneration = playbackGeneration;
            holdingLoading = false;
            lastDecisionHolding = false;
        }
        lastObservedBufferedDurationMs = -1L;
        lastObservedBufferUpdateMs = -1L;
    }

    /** Latest real ExoPlayer buffered duration, in milliseconds. */
    public static long getLastObservedBufferedDurationMs() {
        long updatedAt = lastObservedBufferUpdateMs;
        if (updatedAt < 0L || SystemClock.elapsedRealtime() - updatedAt > BUFFER_OBSERVATION_STALE_MS) {
            return -1L;
        }
        return Math.max(0L, lastObservedBufferedDurationMs);
    }

    /** User-configured target, independent of Spoof Video Streams and SABR. */
    public static long getConfiguredTargetMs() {
        return Math.max(MIN_TARGET_MS, Settings.IBRAHIM_BUFFER_TARGET_TENTHS.get() * 100L);
    }

    /** User-configured resume threshold, always kept below the target. */
    public static long getConfiguredResumeMs() {
        long targetMs = getConfiguredTargetMs();
        long configuredResumeMs = Settings.IBRAHIM_BUFFER_RESUME_TENTHS.get() * 100L;
        return Math.max(100L, Math.min(configuredResumeMs, targetMs - MIN_GAP_MS));
    }

    /** True when Ibrahim has told ExoPlayer to stop requesting more media at the target. */
    public static boolean isHoldingLoading() {
        return lastDecisionHolding;
    }

    /**
     * Called from the player's shouldContinueLoading method with its actual bufferedDurationUs.
     * Below the target we return zero so the native load controller keeps filling.
     * At/above the target we return a high sentinel so the native load controller stops loading.
     * Once playback drains the buffer to the resume threshold, loading is allowed again.
     *
     * No cache files, persistent storage, codec preferences, or SABR policies are touched here.
     */
    public static long adjustBufferedDurationUs(long bufferedDurationUs) {
        if (bufferedDurationUs < 0L) {
            return bufferedDurationUs;
        }

        final long bufferedMs = bufferedDurationUs / 1000L;
        lastObservedBufferedDurationMs = bufferedMs;
        lastBufferUpdate();

        final long targetUs = getConfiguredTargetMs() * 1000L;
        final long resumeUs = getConfiguredResumeMs() * 1000L;
        final long generation = playbackGeneration;

        synchronized (CONTROL_LOCK) {
            if (controllerGeneration != generation) {
                controllerGeneration = generation;
                holdingLoading = false;
            }

            if (holdingLoading) {
                if (bufferedDurationUs > resumeUs) {
                    lastDecisionHolding = true;
                    return FORCED_STOP_BUFFERED_US;
                }
                holdingLoading = false;
            }

            if (bufferedDurationUs >= targetUs) {
                holdingLoading = true;
                lastDecisionHolding = true;
                return FORCED_STOP_BUFFERED_US;
            }

            lastDecisionHolding = false;
            return 0L;
        }
    }

    private static void lastBufferUpdate() {
        lastObservedBufferUpdateMs = SystemClock.elapsedRealtime();
    }

    /** Kept for source compatibility; the Ibrahim controller deliberately does not change it. */
    public static int scaleByteLimit(int bytes) {
        return Settings.PLAYBACK_BUFFER_SIZE.get().scaleByteLimit(bytes);
    }
}
