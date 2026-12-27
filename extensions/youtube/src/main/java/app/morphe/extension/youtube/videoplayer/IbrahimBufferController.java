package app.morphe.extension.youtube.videoplayer;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * Ibrahim's independent forward-buffer controller.
 *
 * The only player value intercepted is YouTube's measured buffered-ahead duration.
 * It does not change codecs, stream selection, renderers, byte/memory limits, audio,
 * playback speed, player implementation, or media/cache storage.
 */
@SuppressWarnings("unused")
public final class IbrahimBufferController {
    private static final String PREFS = "ibrahim_player_buffer_v1";
    private static final String FORWARD_SECONDS = "forward_target_seconds";
    private static final String RESUME_SECONDS = "resume_at_seconds";

    private static final int DEFAULT_FORWARD_SECONDS = 12;
    private static final int DEFAULT_RESUME_SECONDS = 6;

    private static volatile Context applicationContext;
    private static volatile WeakReference<TextView> buttonRef = new WeakReference<>(null);
    private static final Map<Object, Boolean> pausedByLoadControl = new WeakHashMap<>();
    private static volatile int lastDisplayedSeconds = -1;

    private IbrahimBufferController() {}

    public static void bindButton(Context context, TextView button) {
        if (context != null) {
            applicationContext = context.getApplicationContext();
        }
        buttonRef = new WeakReference<>(button);
        if (button != null) {
            int shown = Math.max(0, lastDisplayedSeconds);
            button.setText(formatSeconds(shown));
            button.setContentDescription("إعدادات البفر، " + shown + " ثانية");
        }
    }

    /** Injected after YouTube reads its own buffered-ahead duration. */
    public static long apply(Object loadControl, long measuredDurationUs) {
        final Context context = applicationContext;
        if (context == null || loadControl == null) {
            updateReadout(measuredDurationUs);
            return measuredDurationUs;
        }

        final SharedPreferences preferences = preferences(context);
        final int forward = IbrahimBufferPolicy.clamp(
                preferences.getInt(FORWARD_SECONDS, DEFAULT_FORWARD_SECONDS), 1, 120);
        final int resume = IbrahimBufferPolicy.clamp(
                preferences.getInt(RESUME_SECONDS, DEFAULT_RESUME_SECONDS), 0, forward - 1);

        final boolean pause;
        synchronized (pausedByLoadControl) {
            final boolean alreadyPaused = Boolean.TRUE.equals(pausedByLoadControl.get(loadControl));
            pause = IbrahimBufferPolicy.shouldPauseLoading(
                    alreadyPaused, measuredDurationUs, forward, resume);
            pausedByLoadControl.put(loadControl, pause);
        }

        updateReadout(measuredDurationUs);
        return IbrahimBufferPolicy.stopSignal(measuredDurationUs, pause);
    }

    public static int getForwardSeconds(Context context) {
        return IbrahimBufferPolicy.clamp(
                preferences(context).getInt(FORWARD_SECONDS, DEFAULT_FORWARD_SECONDS), 1, 120);
    }

    public static int getResumeSeconds(Context context) {
        final int forward = getForwardSeconds(context);
        return IbrahimBufferPolicy.clamp(
                preferences(context).getInt(RESUME_SECONDS, DEFAULT_RESUME_SECONDS), 0, forward - 1);
    }

    public static void saveSettings(Context context, int forward, int resume) {
        final int safeForward = IbrahimBufferPolicy.clamp(forward, 1, 120);
        final int safeResume = IbrahimBufferPolicy.clamp(resume, 0, safeForward - 1);
        preferences(context).edit()
                .putInt(FORWARD_SECONDS, safeForward)
                .putInt(RESUME_SECONDS, safeResume)
                .apply();

        // Re-evaluate from a clean hysteresis state after the user changes either threshold.
        synchronized (pausedByLoadControl) {
            pausedByLoadControl.clear();
        }
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void updateReadout(long measuredDurationUs) {
        final int seconds = (int) Math.max(0L, measuredDurationUs / 1_000_000L);
        if (seconds == lastDisplayedSeconds) {
            return;
        }
        lastDisplayedSeconds = seconds;
        Utils.runOnMainThread(() -> {
            try {
                TextView button = buttonRef.get();
                if (button != null) {
                    button.setText(formatSeconds(seconds));
                    button.setContentDescription("إعدادات البفر، " + seconds + " ثانية");
                }
            } catch (Exception exception) {
                Logger.printException(() -> "Ibrahim buffer readout update failed", exception);
            }
        });
    }

    private static String formatSeconds(int seconds) {
        return String.format(Locale.ROOT, "%dث", seconds);
    }
}
