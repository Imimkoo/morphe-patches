/*
 * Copyright 2026.
 * Minimal Ibrahim buffer control.
 */
package app.morphe.extension.youtube.videoplayer;

import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/** Small, local-only buffer control. No codec selection, diagnostics, or network calls. */
@SuppressWarnings("unused")
public final class IbrahimBufferOnlyButton {
    private static final String PREFS = "ibrahim_buffer_control";
    private static final String ENABLED = "enabled";
    private static final String TARGET = "target_seconds";
    private static final String RESUME = "resume_seconds";
    private static volatile Context appContext;
    private static volatile boolean throttled;

    private IbrahimBufferOnlyButton() {}

    public static void initializeButton(View controlsView) {
        try {
            appContext = controlsView.getContext().getApplicationContext();
            TextView button = PlayerOverlayButton.addButtonWithTextOverlay(
                    controlsView, view -> showPanel(view.getContext()), null);
            if (button != null) button.setText("بفر");
        } catch (Exception error) {
            Logger.printException(() -> "Ibrahim buffer button initialization failed", error);
        }
    }

    private static Context context() {
        Context context = appContext;
        return context != null ? context : Utils.getContext();
    }

    private static int pref(Context c, String key, int fallback) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(key, fallback);
    }

    private static void showPanel(Context context) {
        try {
            int pad = (int) (20 * context.getResources().getDisplayMetrics().density);
            LinearLayout panel = new LinearLayout(context);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setPadding(pad, pad / 2, pad, pad / 2);

            TextView enabled = new TextView(context);
            enabled.setText("حدّ التحميل المسبق مفعّل افتراضيًا");
            panel.addView(enabled);

            TextView targetLabel = new TextView(context);
            SeekBar target = new SeekBar(context);
            target.setMax(9);
            target.setProgress(Math.max(0, Math.min(9, pref(context, TARGET, 3) - 1)));
            targetLabel.setText("الحد الأقصى: " + (target.getProgress() + 1) + " ثانية");
            panel.addView(targetLabel);
            panel.addView(target);

            TextView resumeLabel = new TextView(context);
            SeekBar resume = new SeekBar(context);
            resume.setMax(Math.max(0, target.getProgress()));
            resume.setProgress(Math.max(0, Math.min(resume.getMax(), pref(context, RESUME, 2))));
            resumeLabel.setText("استئناف التحميل عند: " + resume.getProgress() + " ثانية");
            panel.addView(resumeLabel);
            panel.addView(resume);

            target.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                    targetLabel.setText("الحد الأقصى: " + (value + 1) + " ثانية");
                    resume.setMax(value);
                    if (resume.getProgress() > value) resume.setProgress(value);
                }
                @Override public void onStartTrackingTouch(SeekBar bar) {}
                @Override public void onStopTrackingTouch(SeekBar bar) {}
            });
            resume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                    resumeLabel.setText("استئناف التحميل عند: " + value + " ثانية");
                }
                @Override public void onStartTrackingTouch(SeekBar bar) {}
                @Override public void onStopTrackingTouch(SeekBar bar) {}
            });

            new AlertDialog.Builder(context)
                    .setTitle("التحكم في البفر")
                    .setView(panel)
                    .setPositiveButton("حفظ", (dialog, which) -> {
                        int targetSeconds = target.getProgress() + 1;
                        int resumeSeconds = Math.min(resume.getProgress(), targetSeconds - 1);
                        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                                .putBoolean(ENABLED, true)
                                .putInt(TARGET, targetSeconds)
                                .putInt(RESUME, resumeSeconds)
                                .apply();
                        throttled = false;
                    })
                    .setNeutralButton("إيقاف الحد", (dialog, which) -> {
                        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                                .edit().putBoolean(ENABLED, false).apply();
                        throttled = false;
                    })
                    .setNegativeButton("إغلاق", null)
                    .show();
        } catch (Exception error) {
            Logger.printException(() -> "Ibrahim buffer panel failed", error);
        }
    }

    /** Hysteresis: stop loading at target, resume only at/below resume threshold. */
    public static long applyBufferPolicy(long bufferedUs) {
        Context context = context();
        if (context == null) return bufferedUs;
        android.content.SharedPreferences prefs =
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(ENABLED, true)) {
            throttled = false;
            return bufferedUs;
        }
        long targetUs = pref(context, TARGET, 3) * 1_000_000L;
        long resumeUs = pref(context, RESUME, 2) * 1_000_000L;
        if (throttled) {
            if (bufferedUs <= resumeUs) throttled = false;
        } else if (bufferedUs >= targetUs) {
            throttled = true;
        }
        return throttled ? Math.max(bufferedUs, targetUs + 120_000_000L) : bufferedUs;
    }

    public static boolean isBufferThrottled() {
        return throttled;
    }
}
