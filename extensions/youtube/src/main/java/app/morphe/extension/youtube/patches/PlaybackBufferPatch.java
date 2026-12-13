package app.morphe.extension.youtube.patches;

import android.os.SystemClock;

/**
 * Read-only ExoPlayer buffer telemetry for the Ibrahim player HUD.
 * The observed duration is returned unchanged so YouTube keeps its own load-control policy.
 */
@SuppressWarnings("unused")
public final class PlaybackBufferPatch {
    private static final long STALE_AFTER_MS = 3000L;
    private static volatile long lastBufferedDurationMs = -1L;
    private static volatile long lastUpdatedAtMs = -1L;

    private PlaybackBufferPatch() {}

    /** Injection point: observe the original value and pass it through without modification. */
    public static long observeBufferedDurationUs(long bufferedDurationUs) {
        if (bufferedDurationUs >= 0L) {
            lastBufferedDurationMs = bufferedDurationUs / 1000L;
            lastUpdatedAtMs = SystemClock.elapsedRealtime();
        }
        return bufferedDurationUs;
    }

    /** Returns -1 when the value is absent or no longer fresh enough to be called live. */
    public static long getLastObservedBufferedDurationMs() {
        long updatedAt = lastUpdatedAtMs;
        if (updatedAt < 0L || SystemClock.elapsedRealtime() - updatedAt > STALE_AFTER_MS) {
            return -1L;
        }
        return Math.max(0L, lastBufferedDurationMs);
    }
}
