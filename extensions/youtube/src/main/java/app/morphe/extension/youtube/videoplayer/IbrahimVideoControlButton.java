/*
 * Copyright 2026 Morphe.
 * See the included NOTICE file for license and attribution details.
 */

package app.morphe.extension.youtube.videoplayer;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

import app.morphe.extension.shared.patches.VideoFormat;
import app.morphe.extension.shared.settings.SharedYouTubeSettings;
import app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch;
import app.morphe.extension.youtube.patches.PlaybackBufferPatch;

/**
 * Ibrahim's compact in-player buffer dashboard.
 *
 * The codec line reports the video MIME family last configured successfully by MediaCodec.
 * The buffer figure reports live SABR video-media ahead when available, then fresh ExoPlayer
 * buffered duration; unknown values remain -- rather than showing stale or offered formats.
 */
@SuppressWarnings("unused")
public final class IbrahimVideoControlButton {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private IbrahimVideoControlButton() {
    }

    /** Injection point called next to YouTube's existing bottom player controls. */
    public static void initializeButton(View sourceButton) {
        try {
            TextView button = PlayerOverlayButton.addTextButton(
                    sourceButton,
                    null,
                    view -> showDashboard(view.getContext()),
                    null
            );
            if (button == null) return;

            button.setTextColor(Color.WHITE);
            button.setTextSize(8.5f);
            button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            button.setGravity(Gravity.CENTER);
            button.setIncludeFontPadding(false);
            button.setSingleLine(true);
            button.setMaxLines(1);
            button.setMinWidth(0);
            button.setMinHeight(0);
            button.setMaxWidth(dp(button.getContext(), 74));
            button.setPadding(dp(button.getContext(), 2), 0, dp(button.getContext(), 2), 0);
            PlayerOverlayButton.setCustomBackground(button, new ColorDrawable(Color.TRANSPARENT));
            button.setElevation(0f);
            button.setStateListAnimator(null);
            button.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT);
            button.setContentDescription("Ibrahim live video buffer and active decoder");

            Runnable updater = new Runnable() {
                @Override
                public void run() {
                    if (!button.isAttachedToWindow()) return;
                    String buffer = formatBuffer(getBufferedAheadMs());
                    String codec = getCodecSummary();
                    button.setText(buffer + " " + codec);
                    button.setContentDescription("Ibrahim. Video buffer: " + buffer
                            + ". Active video codec: " + codec);
                    MAIN.postDelayed(this, 750);
                }
            };

            button.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View view) {
                    MAIN.removeCallbacks(updater);
                    MAIN.post(updater);
                }

                @Override
                public void onViewDetachedFromWindow(View view) {
                    MAIN.removeCallbacks(updater);
                }
            });
            if (button.isAttachedToWindow()) MAIN.post(updater);
        } catch (Exception ignored) {
            // A dashboard button failure must never interfere with YouTube's player controls.
        }
    }

    private static long getBufferedAheadMs() {
        long sabrBufferedMs = SpoofVideoStreamsPatch.getVideoBufferedAheadMs();
        return sabrBufferedMs >= 0L
                ? sabrBufferedMs
                : PlaybackBufferPatch.getLastObservedBufferedDurationMs();
    }

    private static String getCodecSummary() {
        String codec = VideoFormat.getLastConfiguredVideoCodec();
        return codec == null || codec.isEmpty() ? "--" : codec;
    }

    private static String formatBuffer(long bufferedMs) {
        return bufferedMs < 0
                ? "--"
                : String.format(Locale.ROOT, "%.1fs", bufferedMs / 1000.0);
    }

    private static void showDashboard(Context context) {
        final int[] pending = {
                SharedYouTubeSettings.SABR_VIDEO_READAHEAD_TENTHS.get(),
                SharedYouTubeSettings.SABR_VIDEO_READAHEAD_RESUME_TENTHS.get(),
                SharedYouTubeSettings.SABR_VIDEO_READAHEAD_LOW_TENTHS.get(),
                SharedYouTubeSettings.SABR_VIDEO_READAHEAD_STABLE_SECONDS.get()
        };

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(context, 20), dp(context, 4), dp(context, 20), dp(context, 8));

        TextView status = new TextView(context);
        status.setTextSize(13);
        status.setTextColor(resolveTextColor(context));
        status.setPadding(0, 0, 0, dp(context, 10));
        content.addView(status, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addSlider(context, content, "البفر الأمامي المستهدف", pending, 0,
                5, 300, 1, true);
        addSlider(context, content, "عتبة استئناف التحميل", pending, 1,
                1, 100, 1, true);
        addSlider(context, content, "البفر أثناء عدم الاستقرار", pending, 2,
                5, 100, 1, true);
        addSlider(context, content, "مدة الاستقرار قبل رفع البفر", pending, 3,
                5, 300, 5, false);

        ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(false);
        scrollView.addView(content);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("لوحة تحكم إبراهيم")
                .setView(scrollView)
                .setNegativeButton("إغلاق", null)
                .setPositiveButton("حفظ الإعدادات", (ignored, which) -> {
                    SharedYouTubeSettings.SABR_VIDEO_READAHEAD_TENTHS.save(pending[0]);
                    SharedYouTubeSettings.SABR_VIDEO_READAHEAD_RESUME_TENTHS.save(pending[1]);
                    SharedYouTubeSettings.SABR_VIDEO_READAHEAD_LOW_TENTHS.save(pending[2]);
                    SharedYouTubeSettings.SABR_VIDEO_READAHEAD_STABLE_SECONDS.save(pending[3]);
                })
                .create();

        Runnable statusUpdater = new Runnable() {
            @Override
            public void run() {
                if (!dialog.isShowing()) return;
                long bufferedMs = getBufferedAheadMs();
                long targetMs = SpoofVideoStreamsPatch.getVideoBufferTargetMs();
                long resumeMs = SpoofVideoStreamsPatch.getVideoBufferResumeMs(targetMs);
                String target = targetMs < 0 ? "--" : String.format(Locale.ROOT, "%.1fs", targetMs / 1000.0);
                String resume = targetMs < 0 ? "--" : String.format(Locale.ROOT, "%.1fs", resumeMs / 1000.0);
                String decoder = VideoFormat.getLastConfiguredVideoDecoder();
                if (decoder == null || decoder.isEmpty()) decoder = "--";
                status.setText("البفر الفعلي: " + formatBuffer(bufferedMs)
                        + "\nالترميز الفعلي: " + getCodecSummary()
                        + "\nمفكك الفيديو الفعلي: " + decoder
                        + "\nالهدف الحالي: " + target
                        + "   •   الاستئناف: " + resume);
                MAIN.postDelayed(this, 1000);
            }
        };
        dialog.setOnDismissListener(ignored -> MAIN.removeCallbacks(statusUpdater));
        dialog.setOnShowListener(ignored -> {
            statusUpdater.run();
            dialog.getWindow().setLayout(
                    Math.min(context.getResources().getDisplayMetrics().widthPixels - dp(context, 36), dp(context, 520)),
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
        });
        dialog.show();
    }

    private static void addSlider(Context context, LinearLayout parent, String title,
                                  int[] values, int index, int min, int max, int step,
                                  boolean tenthsOfSecond) {
        TextView label = new TextView(context);
        label.setText(title);
        label.setTextSize(13);
        label.setTextColor(resolveTextColor(context));
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        label.setPadding(0, dp(context, 8), 0, 0);
        parent.addView(label);

        TextView valueLabel = new TextView(context);
        valueLabel.setTextSize(12);
        valueLabel.setTextColor(resolveTextColor(context));
        valueLabel.setText(formatValue(values[index], tenthsOfSecond));
        parent.addView(valueLabel);

        SeekBar seekBar = new SeekBar(context);
        seekBar.setMax((max - min) / step);
        seekBar.setProgress((Math.max(min, Math.min(max, values[index])) - min) / step);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                values[index] = min + progress * step;
                valueLabel.setText(formatValue(values[index], tenthsOfSecond));
            }

            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        parent.addView(seekBar);
    }

    private static String formatValue(int value, boolean tenthsOfSecond) {
        return tenthsOfSecond
                ? String.format(Locale.ROOT, "%.1f ثانية", value / 10.0)
                : value + " ثانية";
    }

    private static int resolveTextColor(Context context) {
        return (context.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES
                ? Color.WHITE : Color.BLACK;
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
