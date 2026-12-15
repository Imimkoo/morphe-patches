/*
 * Copyright 2026.
 * ExoPlayer adapter for Ibrahim's shared target/resume buffer policy.
 * The original byte-size guard remains untouched.
 */
package app.morphe.extension.youtube.patches;

import android.os.SystemClock;

import app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch;
import app.morphe.extension.shared.spoof.VideoBufferPolicy;
import app.morphe.extension.youtube.settings.Settings;

@SuppressWarnings("unused")
public final class PlaybackBufferPatch {
    private static final long FORCED_STOP_BUFFERED_US = 120_000_000L;

    public enum PlaybackBufferSize {
        DEFAULT(1),
        LOW(2),
        MEDIUM(4),
        MAXIMUM(8);

        /** Upper limit for the buffer memory, regardless of the selected size. */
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

    private static final long BUFFER_OBSERVATION_STALE_MS = 2500L;

    private static volatile long playbackGeneration;
    private static volatile long lastObservedBufferedDurationMs = -1L;
    private static volatile long lastObservedBufferUpdateMs = -1L;

    private static final class ThreadState {
        long generation = -1L;
        boolean holding;
    }

    private static final ThreadLocal<ThreadState> STATE =
            ThreadLocal.withInitial(ThreadState::new);

    private PlaybackBufferPatch() { }

    /** Reset the target/resume hysteresis when a different video starts. */
    public static void onPlaybackStarted() {
        playbackGeneration++;
        lastObservedBufferedDurationMs = -1L;
        lastObservedBufferUpdateMs = -1L;
    }

    /** Fresh ExoPlayer buffer duration; -1 means the player has not reported a recent value. */
    public static long getLastObservedBufferedDurationMs() {
        long updatedAt = lastObservedBufferUpdateMs;
        if (updatedAt < 0L || SystemClock.elapsedRealtime() - updatedAt > BUFFER_OBSERVATION_STALE_MS) {
            return -1L;
        }
        return Math.max(0L, lastObservedBufferedDurationMs);
    }

    /**
     * Apply the shared target/resume hysteresis to ExoPlayer's real buffered-duration input.
     * The real duration is recorded first for telemetry. A separate LoadControl signal is then
     * used to enforce the selected target without changing the recorded value. The original byte
     * limit is still applied separately by scaleByteLimit(), preserving ExoPlayer's memory guard.
     */
    public static long adjustBufferedDurationUs(long bufferedDurationUs) {
        if (bufferedDurationUs < 0L) return bufferedDurationUs;

        lastObservedBufferedDurationMs = bufferedDurationUs / 1000L;
        lastObservedBufferUpdateMs = SystemClock.elapsedRealtime();

        if (!Settings.SPOOF_VIDEO_STREAMS.get()) {
            return Settings.PLAYBACK_BUFFER_SIZE.get().scaleBufferedDurationUs(bufferedDurationUs);
        }

        final long configuredTargetMs = SpoofVideoStreamsPatch.getVideoBufferTargetMs();
        if (configuredTargetMs <= 0L) {
            return Settings.PLAYBACK_BUFFER_SIZE.get().scaleBufferedDurationUs(bufferedDurationUs);
        }

        ThreadState current = STATE.get();
        final long generation = playbackGeneration;
        if (current.generation != generation) {
            current.generation = generation;
            current.holding = false;
        }

        final long targetMs = VideoBufferPolicy.normalizeTargetMs(configuredTargetMs);
        final long targetUs = targetMs * 1000L;
        final long configuredResumeMs = SpoofVideoStreamsPatch.getVideoBufferResumeMs(targetMs);
        final long resumeMs = VideoBufferPolicy.clampResumeMs(configuredResumeMs, targetMs);
        final long resumeUs = resumeMs * 1000L;

        current.holding = VideoBufferPolicy.shouldHold(
                current.holding, bufferedDurationUs / 1000L, targetMs, resumeMs);
        if (current.holding) {
            return FORCED_STOP_BUFFERED_US;
        }

        // Zero is an intentional LoadControl signal, not a telemetry value: it keeps the native
        // time threshold from stopping below Ibrahim's chosen target. The real duration was saved
        // above and remains the value shown by the dashboard. The byte-based memory guard is intact.
        return 0L;
    }

    /** Preserve the upstream byte-based safety limit and the user's existing setting. */
    public static int scaleByteLimit(int bytes) {
        return Settings.PLAYBACK_BUFFER_SIZE.get().scaleByteLimit(bytes);
    }
}
