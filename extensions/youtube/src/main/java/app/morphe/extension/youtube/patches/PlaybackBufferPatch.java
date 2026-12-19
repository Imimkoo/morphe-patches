package app.morphe.extension.youtube.patches;

import android.os.SystemClock;

import app.morphe.extension.shared.settings.SharedYouTubeSettings;
import app.morphe.extension.shared.spoof.VideoBufferPolicy;

@SuppressWarnings("unused")
public final class PlaybackBufferPatch {
    private static final long FORCED_STOP_BUFFERED_US = 120_000_000L;
    private static final long BUFFER_OBSERVATION_STALE_MS = 2500L;

    // Retained for compatibility with the settings model; not applied by Ibrahim's controller.
    public enum PlaybackBufferSize {
        DEFAULT(1), LOW(2), MEDIUM(4), MAXIMUM(8);
        private final int multiplier;
        PlaybackBufferSize(int multiplier) { this.multiplier = multiplier; }
        public long scaleBufferedDurationUs(long bufferedUs) {
            return this == DEFAULT ? bufferedUs : bufferedUs / multiplier;
        }
        public int scaleByteLimit(int bytes) { return bytes; }
    }

    private static volatile long playbackGeneration;
    private static volatile long lastObservedBufferedDurationMs = -1L;
    private static volatile long lastObservedBufferUpdateMs = -1L;

    private static final class ThreadState {
        long generation = -1L;
        boolean holding;
    }
    private static final ThreadLocal<ThreadState> STATE = ThreadLocal.withInitial(ThreadState::new);

    private PlaybackBufferPatch() { }

    public static void onPlaybackStarted() {
        playbackGeneration++;
        lastObservedBufferedDurationMs = -1L;
        lastObservedBufferUpdateMs = -1L;
    }

    public static long getLastObservedBufferedDurationMs() {
        long updatedAt = lastObservedBufferUpdateMs;
        if (updatedAt < 0L || SystemClock.elapsedRealtime() - updatedAt > BUFFER_OBSERVATION_STALE_MS) return -1L;
        return Math.max(0L, lastObservedBufferedDurationMs);
    }

    public static long adjustBufferedDurationUs(long bufferedDurationUs) {
        if (bufferedDurationUs < 0L) return bufferedDurationUs;

        lastObservedBufferedDurationMs = bufferedDurationUs / 1000L;
        lastObservedBufferUpdateMs = SystemClock.elapsedRealtime();
        if (!SharedYouTubeSettings.IBRAHIM_BUFFER_CONTROL_ENABLED.get()) return bufferedDurationUs;

        ThreadState current = STATE.get();
        long generation = playbackGeneration;
        if (current.generation != generation) {
            current.generation = generation;
            current.holding = false;
        }

        long targetMs = VideoBufferPolicy.normalizeTargetMs(
                SharedYouTubeSettings.SABR_VIDEO_READAHEAD_TENTHS.get() * 100L);
        long resumeMs = VideoBufferPolicy.clampResumeMs(
                SharedYouTubeSettings.SABR_VIDEO_READAHEAD_RESUME_TENTHS.get() * 100L,
                targetMs);
        current.holding = VideoBufferPolicy.shouldHold(
                current.holding, bufferedDurationUs / 1000L, targetMs, resumeMs);

        return current.holding ? FORCED_STOP_BUFFERED_US : 0L;
    }

    /** Preserve the original ExoPlayer byte-based memory safety limit. */
    public static int scaleByteLimit(int bytes) {
        return bytes;
    }
}
