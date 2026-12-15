/*
 * Copyright 2026 Morphe.
 * Shared target/resume hysteresis for SABR and ExoPlayer video buffering.
 */
package app.morphe.extension.shared.spoof;

/**
 * Transport-neutral buffer policy. Each transport supplies its own real video-buffer observation;
 * this class keeps the target/resume thresholds and hysteresis identical.
 */
public final class VideoBufferPolicy {
    private VideoBufferPolicy() { }

    public static long normalizeTargetMs(long targetMs) {
        return Math.max(500L, targetMs);
    }

    public static long clampTargetMs(long configuredTargetMs, long memoryLimitMs) {
        return Math.max(500L, Math.min(memoryLimitMs, configuredTargetMs));
    }

    public static long clampResumeMs(long configuredResumeMs, long targetMs) {
        return Math.max(100L, Math.min(configuredResumeMs, targetMs - 100L));
    }

    /**
     * Returns the next hold state. Unknown observations preserve the current state.
     * Loading stops at target and resumes only after the buffer falls to resume or below.
     */
    public static boolean shouldHold(boolean holding, long bufferedAheadMs,
                                     long targetMs, long resumeMs) {
        if (bufferedAheadMs < 0L) return holding;
        return holding ? bufferedAheadMs > resumeMs : bufferedAheadMs >= targetMs;
    }
}
