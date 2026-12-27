package app.morphe.extension.youtube.videoplayer;

/** Pure forward-buffer hysteresis policy. This class does not manage media caches or memory limits. */
public final class IbrahimBufferPolicy {
    private IbrahimBufferPolicy() {}

    public static boolean shouldPauseLoading(
            boolean alreadyPaused,
            long bufferedDurationUs,
            int forwardSeconds,
            int resumeSeconds
    ) {
        final int forward = clamp(forwardSeconds, 1, 120);
        final int resume = clamp(resumeSeconds, 0, forward - 1);
        final long forwardUs = forward * 1_000_000L;
        final long resumeUs = resume * 1_000_000L;

        if (alreadyPaused) {
            return bufferedDurationUs > resumeUs;
        }
        return bufferedDurationUs >= forwardUs;
    }

    /** Return a duration that makes YouTube's own load-control check stop requesting more data. */
    public static long stopSignal(long measuredDurationUs, boolean pauseLoading) {
        return pauseLoading
                ? Math.max(measuredDurationUs, 600_000_000L)
                : measuredDurationUs;
    }

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
