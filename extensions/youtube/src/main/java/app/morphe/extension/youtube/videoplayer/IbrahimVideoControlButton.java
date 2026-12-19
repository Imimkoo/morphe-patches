/*
 * Copyright 2026.
 * Ibrahim's independent live video-buffer dashboard.
 */
package app.morphe.extension.youtube.videoplayer;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;

import app.morphe.extension.shared.patches.VideoFormat;
import app.morphe.extension.shared.settings.SharedYouTubeSettings;
import app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch;
import app.morphe.extension.youtube.patches.PlaybackBufferPatch;

/** Compact live codec/buffer indicator and Ibrahim's dedicated control panel. */
@SuppressWarnings("unused")
public final class IbrahimVideoControlButton {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private IbrahimVideoControlButton() { }

    /** Injection point called next to YouTube's existing player controls. */
    public static void initializeButton(View sourceButton) {
        try {
            TextView button = PlayerOverlayButton.addTextButton(
                    sourceButton, null, view -> showDashboard(view.getContext()), null);
            if (button == null) return;

            button.setTextColor(Color.WHITE);
            button.setTextSize(9f);
            button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            button.setGravity(Gravity.CENTER);
            button.setIncludeFontPadding(false);
            button.setSingleLine(true);
            button.setMaxLines(1);
            button.setMinWidth(0);
            button.setMinHeight(0);
            button.setMaxWidth(dp(button.getContext(), 84));
            button.setPadding(dp(button.getContext(), 3), 0, dp(button.getContext(), 3), 0);
            PlayerOverlayButton.setCustomBackground(button, new ColorDrawable(Color.TRANSPARENT));
            button.setElevation(0f);
            button.setStateListAnimator(null);
            button.setShadowLayer(dp(button.getContext(), 2), 0, 0, Color.BLACK);
            button.setContentDescription("Ibrahim live video buffer and codec");

            Runnable updater = new Runnable() {
                @Override public void run() {
                    if (!button.isAttachedToWindow()) return;
                    String buffer = formatBuffer(getLiveBufferedDurationMs());
                    String codec = getCodecSummary();
                    button.setText(buffer + " " + codec);
                    button.setContentDescription("Ibrahim. Video buffer " + buffer
                            + ". Active video codec " + codec);
                    MAIN.postDelayed(this, 500);
                }
            };
            button.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View view) {
                    MAIN.removeCallbacks(updater);
                    MAIN.post(updater);
                }
                @Override public void onViewDetachedFromWindow(View view) {
                    MAIN.removeCallbacks(updater);
                }
            });
            if (button.isAttachedToWindow()) MAIN.post(updater);
        } catch (Exception ignored) {
            // The indicator must never interfere with YouTube's original player controls.
        }
    }

    private static long getLiveBufferedDurationMs() {
        long sabrBuffer = SpoofVideoStreamsPatch.getVideoBufferedAheadMs();
        return sabrBuffer >= 0L ? sabrBuffer
                : PlaybackBufferPatch.getLastObservedBufferedDurationMs();
    }

    private static String getCodecSummary() {
        String codec = VideoFormat.getLastConfiguredVideoCodec();
        return codec == null || codec.isEmpty() ? "--" : codec;
    }

    private static String formatBuffer(long bufferedMs) {
        return bufferedMs < 0L ? "--"
                : String.format(Locale.ROOT, "%.1fs", bufferedMs / 1000.0);
    }

    private static void showDashboard(Context context) {
        final int[] pending = {
                SharedYouTubeSettings.SABR_VIDEO_READAHEAD_TENTHS.get(),
                SharedYouTubeSettings.SABR_VIDEO_READAHEAD_RESUME_TENTHS.get()
        };
        final boolean[] enabled = {
                SharedYouTubeSettings.IBRAHIM_BUFFER_CONTROL_ENABLED.get()
        };

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(context, 18), dp(context, 6), dp(context, 18), dp(context, 8));

        TextView liveStatus = new TextView(context);
        liveStatus.setTextSize(13);
        liveStatus.setTextColor(resolveTextColor(context));
        liveStatus.setPadding(0, 0, 0, dp(context, 12));
        liveStatus.setLineSpacing(dp(context, 3), 1f);
        content.addView(liveStatus, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Switch enabledSwitch = new Switch(context);
        enabledSwitch.setText("تفعيل تحكم إبراهيم المستقل في البفر");
        enabledSwitch.setTextSize(13);
        enabledSwitch.setTextColor(resolveTextColor(context));
        enabledSwitch.setChecked(enabled[0]);
        enabledSwitch.setPadding(0, dp(context, 5), 0, dp(context, 7));
        enabledSwitch.setOnCheckedChangeListener((button, checked) -> enabled[0] = checked);
        content.addView(enabledSwitch);

        TextView description = new TextView(context);
        description.setText("يوقف تحميل الفيديو عند بلوغ الحد المستهدف، ثم يستأنفه عند النزول إلى حد الاستئناف. يظل الهدف ثابتًا طوال التشغيل، ولا يغيّر اختيار الترميز أو جودة الفيديو أو إعدادات التخزين المؤقت في يوتيوب.");
        description.setTextSize(12);
        description.setTextColor(resolveSecondaryTextColor(context));
        description.setPadding(0, dp(context, 4), 0, dp(context, 8));
        content.addView(description);

        addSlider(context, content, "الحد الأقصى للبفر أمام الفيديو", pending, 0, 5, 300, 1);
        addSlider(context, content, "استئناف التحميل عند انخفاض البفر إلى", pending, 1, 1, 100, 1);

        ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(false);
        scrollView.addView(content);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("لوحة تحكم إبراهيم")
                .setView(scrollView)
                .setNegativeButton("إغلاق", null)
                .setPositiveButton("حفظ الإعدادات", (ignored, which) -> {
                    int target = Math.max(5, Math.min(300, pending[0]));
                    int resume = Math.max(1, Math.min(pending[1], target - 1));
                    SharedYouTubeSettings.SABR_VIDEO_READAHEAD_TENTHS.save(target);
                    SharedYouTubeSettings.SABR_VIDEO_READAHEAD_RESUME_TENTHS.save(resume);
                    SharedYouTubeSettings.IBRAHIM_BUFFER_CONTROL_ENABLED.save(enabled[0]);
                })
                .create();

        Runnable statusUpdater = new Runnable() {
            @Override public void run() {
                if (!dialog.isShowing()) return;
                long actual = getLiveBufferedDurationMs();
                long target = pending[0] * 100L;
                long resume = Math.min(pending[1] * 100L, Math.max(100L, target - 100L));
                liveStatus.setText(
                        "حالة التحكم: " + (enabled[0] ? "مفعّل" : "متوقف")
                        + "\nالبفر الفعلي الآن: " + formatBuffer(actual)
                        + "\nالترميز الذي يستخدمه يوتيوب: " + getCodecSummary()
                        + "\nالهدف: " + formatBuffer(target)
                        + "   •   الاستئناف: " + formatBuffer(resume));
                MAIN.postDelayed(this, 750);
            }
        };
        dialog.setOnDismissListener(ignored -> MAIN.removeCallbacks(statusUpdater));
        dialog.setOnShowListener(ignored -> {
            statusUpdater.run();
            if (dialog.getWindow() != null) {
                int maxWidth = context.getResources().getDisplayMetrics().widthPixels - dp(context, 32);
                dialog.getWindow().setLayout(Math.min(maxWidth, dp(context, 520)),
                        ViewGroup.LayoutParams.WRAP_CONTENT);
            }
        });
        dialog.show();
    }

    private static void addSlider(Context context, LinearLayout parent, String title,
                                  int[] values, int index, int min, int max, int step) {
        TextView label = new TextView(context);
        label.setText(title);
        label.setTextSize(13);
        label.setTextColor(resolveTextColor(context));
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        label.setPadding(0, dp(context, 9), 0, 0);
        parent.addView(label);

        TextView valueLabel = new TextView(context);
        valueLabel.setTextSize(12);
        valueLabel.setTextColor(resolveTextColor(context));
        valueLabel.setText(formatTenths(values[index]));
        parent.addView(valueLabel);

        SeekBar seekBar = new SeekBar(context);
        seekBar.setMax((max - min) / step);
        seekBar.setProgress((Math.max(min, Math.min(max, values[index])) - min) / step);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                values[index] = min + progress * step;
                valueLabel.setText(formatTenths(values[index]));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        parent.addView(seekBar);
    }

    private static String formatTenths(int value) {
        return String.format(Locale.ROOT, "%.1f ثانية", value / 10.0);
    }

    private static int resolveTextColor(Context context) {
        return (context.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES
                ? Color.WHITE : Color.BLACK;
    }

    private static int resolveSecondaryTextColor(Context context) {
        return (context.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES
                ? 0xFFB5BEC9 : 0xFF59616B;
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
