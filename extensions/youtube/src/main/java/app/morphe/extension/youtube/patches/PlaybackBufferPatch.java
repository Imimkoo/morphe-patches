package app.morphe.extension.youtube.patches;

import android.os.SystemClock;

import app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch;
import app.morphe.extension.youtube.settings.Settings;

/**
 * ExoPlayer adapter for the shared target/resume buffer policy.
 * The SABR adapter controls NextRequestPolicy; this adapter controls shouldContinueLoading.
 */
@SuppressWarnings("unused")
public final class PlaybackBufferPatch {
    private static final long FORCED_STOP_BUFFERED_US = 120_000_000L;
    private static volatile long playbackGeneration;

    /** Unmodified ExoPlayer buffered-duration observation, in milliseconds. */
    private static volatile long lastObservedBufferedDurationMs = -1L;
    private static volatile long lastObservedBufferUpdateMs = -1L;
    private static final long BUFFER_OBSERVATION_STALE_MS = 2500L;

    private static final class ThreadState {
        long generation = -1;
        boolean holding;
    }

    private static final ThreadLocal<ThreadState> state =
            ThreadLocal.withInitial(ThreadState::new);

    private PlaybackBufferPatch() {}

    /** Reset hysteresis when YouTube starts a different video. */
    public static void onPlaybackStarted() {
        playbackGeneration++;
    }

    /**
     * Returns ExoPlayer's latest real buffered-ahead duration. A stale value is not
     * presented as live telemetry after the player stops updating its load control.
     */
    public static long getLastObservedBufferedDurationMs() {
        long updatedAt = lastObservedBufferUpdateMs;
        if (updatedAt < 0L || SystemClock.elapsedRealtime() - updatedAt > BUFFER_OBSERVATION_STALE_MS) {
            return -1L;
        }
        return Math.max(0L, lastObservedBufferedDurationMs);
    }

    /**
     * Re-shapes ExoPlayer's buffered-duration input so its existing load-control decision
     * observes the same target/resume hysteresis as the SABR adapter.
     */
    public static long adjustBufferedDurationUs(long bufferedDurationUs) {
        // Capture the real player value before applying our load-control shim. This is
        // the buffered-duration input used by ExoPlayer's shouldContinueLoading method.
        if (bufferedDurationUs >= 0L) {
            lastObservedBufferedDurationMs = bufferedDurationUs / 1000L;
            lastObservedBufferUpdateMs = SystemClock.elapsedRealtime();
        }

        if (!Settings.SPOOF_VIDEO_STREAMS.get()) {
            return bufferedDurationUs;
        }

        ThreadState current = state.get();
        final long generation = playbackGeneration;
        if (current.generation != generation) {
            current.generation = generation;
            current.holding = false;
        }

        final long targetUs = Math.max(500_000L,
                SpoofVideoStreamsPatch.getVideoBufferTargetMs() * 1000L);
        final long resumeUs = Math.max(100_000L,
                Math.min(SpoofVideoStreamsPatch.getVideoBufferResumeMs(targetUs / 1000L) * 1000L,
                        targetUs - 100_000L));

        if (current.holding) {
            if (bufferedDurationUs <= resumeUs) {
                current.holding = false;
            } else {
                return FORCED_STOP_BUFFERED_US;
            }
        }

        if (bufferedDurationUs >= targetUs) {
            current.holding = true;
            return FORCED_STOP_BUFFERED_US;
        }

        // Below the target, make the original load-control logic see a low buffer and continue
        // loading, while preserving its independent byte-size safety checks.
        return 0L;
    }
}
