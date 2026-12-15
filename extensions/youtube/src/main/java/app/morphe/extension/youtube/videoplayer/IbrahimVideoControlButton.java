package app.morphe.extension.youtube.videoplayer;

import android.content.Context;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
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

import app.morphe.extension.shared.settings.SharedYouTubeSettings;
import app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch;
import app.morphe.extension.youtube.patches.PlaybackBufferPatch;
import app.morphe.extension.youtube.patches.VideoFormat;
import app.morphe.extension.youtube.settings.Settings;

/** Lightweight Ibrahim buffer controller with live buffer and codec telemetry. */
@SuppressWarnings("unused")
public final class IbrahimVideoControlButton {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private IbrahimVideoControlButton() {}

    public static void initializeButton(View sourceButton) {
        TextView button = PlayerOverlayButton.addButtonWithTextOverlay(
                sourceButton,
                () -> Settings.SPOOF_VIDEO_STREAMS.get(),
                view -> showDialog(view.getContext()),
                null
        );
        if (button == null) return;

        button.setGravity(Gravity.CENTER);
        button.setTextColor(Color.WHITE);
        button.setTextSize(8.5f);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setIncludeFontPadding(false);
        button.setSingleLine(true);
        button.setMaxLines(1);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setShadowLayer(dp(button.getContext(), 2), 0, 0, Color.BLACK);
        button.setPadding(sourceButton.getPaddingLeft(), sourceButton.getPaddingTop(),
                sourceButton.getPaddingRight(), sourceButton.getPaddingBottom());
        PlayerOverlayButton.setCustomBackground(button, new ColorDrawable(Color.TRANSPARENT));

        ViewGroup.LayoutParams params = button.getLayoutParams();
        ViewGroup.LayoutParams sourceParams = sourceButton.getLayoutParams();
        if (params != null && sourceParams != null) {
            params.width = sourceParams.width;
            params.height = sourceParams.height;
            if (params instanceof ViewGroup.MarginLayoutParams targetMargins
                    && sourceParams instanceof ViewGroup.MarginLayoutParams sourceMargins) {
                targetMargins.leftMargin = sourceMargins.leftMargin;
                targetMargins.topMargin = sourceMargins.topMargin;
                targetMargins.rightMargin = sourceMargins.rightMargin;
                targetMargins.bottomMargin = sourceMargins.bottomMargin;
                targetMargins.setMarginStart(sourceMargins.getMarginStart());
                targetMargins.setMarginEnd(sourceMargins.getMarginEnd());
            }
            button.setLayoutParams(params);
        }
        button.setContentDescription("Ibrahim buffer controls");

        Runnable updater = new Runnable() {
            @Override public void run() {
                if (!button.isAttachedToWindow()) return;
                long bufferedMs = getLiveBufferedDurationMs();
                String buffer = bufferedMs >= 0
                        ? String.format(Locale.ROOT, "%.1fs", bufferedMs / 1000.0)
                        : "--";
                String codec = getActiveCodecLabel();
                button.setText(buffer + " " + codec);
                button.setContentDescription("Ibrahim. Buffer " + buffer + ". Codec " + codec);
                MAIN.postDelayed(this, 500);
            }
        };
        button.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                MAIN.removeCallbacks(updater);
                MAIN.post(updater);
            }
            @Override public void onViewDetachedFromWindow(View v) {
                MAIN.removeCallbacks(updater);
            }
        });
        if (button.isAttachedToWindow()) MAIN.post(updater);
    }

    private static long getLiveBufferedDurationMs() {
        long exoPlayerBufferMs = PlaybackBufferPatch.getLastObservedBufferedDurationMs();
        return exoPlayerBufferMs >= 0
                ? exoPlayerBufferMs
                : SpoofVideoStreamsPatch.getVideoBufferedAheadMs();
    }

    private static String getActiveCodecLabel() {
        String diagnostic = VideoFormat.getLastConfiguredVideoDecoderDiagnostic();
        String lower = diagnostic == null ? "" : diagnostic.toLowerCase(Locale.ROOT);
        if (lower.contains("video/av01")) return "AV1";
        if (lower.contains("video/x-vnd.on2.vp9") || lower.contains("video/vp9")) return "VP9";
        if (lower.contains("video/avc")) return "AVC";
        return "--";
    }

    private static void showDialog(Context context) {
        final int[] pending = {
                SharedYouTubeSettings.SABR_VIDEO_READAHEAD_TENTHS.get(),
                SharedYouTubeSettings.SABR_VIDEO_READAHEAD_LOW_TENTHS.get(),
                SharedYouTubeSettings.SABR_VIDEO_READAHEAD_RESUME_TENTHS.get(),
                SharedYouTubeSettings.SABR_VIDEO_READAHEAD_STABLE_SECONDS.get()
        };

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(context, 18), dp(context, 14), dp(context, 18), dp(context, 8));

        TextView heading = new TextView(context);
        heading.setText("التحكم الفعلي في البفر");
        heading.setTextSize(18);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        content.addView(heading);

        TextView subtitle = new TextView(context);
        subtitle.setText("أربع إعدادات تتحكم في طلبات الفيديو واستئناف التحميل.");
        subtitle.setTextSize(12);
        subtitle.setTextColor(Color.GRAY);
        subtitle.setPadding(0, dp(context, 3), 0, dp(context, 12));
        content.addView(subtitle);

        LinearLayout statusCard = new LinearLayout(context);
        statusCard.setOrientation(LinearLayout.VERTICAL);
        statusCard.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        GradientDrawable statusBackground = new GradientDrawable();
        statusBackground.setColor(0x12000000);
        statusBackground.setCornerRadius(dp(context, 12));
        statusBackground.setStroke(dp(context, 1), 0x22808080);
        statusCard.setBackground(statusBackground);

        long aheadMs = getLiveBufferedDurationMs();
        String buffer = aheadMs >= 0
                ? String.format(Locale.ROOT, "%.1f ثانية", aheadMs / 1000.0)
                : "غير متاح حاليًا";
        addStatusLine(context, statusCard, "البفر الحالي", buffer);
        addStatusLine(context, statusCard, "الترميز النشط", getActiveCodecLabel());
        content.addView(statusCard);

        addSlider(context, content, "الحد الأساسي للبفر",
                "السقف أثناء التشغيل المستقر.", pending, 0, 5, 300, 1, true);
        addDivider(context, content);
        addSlider(context, content, "هدف البفر بعد التنقل",
                "يُستخدم مؤقتًا بعد التقديم أو الإرجاع.", pending, 1, 5, 100, 1, true);
        addDivider(context, content);
        addSlider(context, content, "حد استئناف التحميل",
                "عند الوصول إليه يُسمح بتحميل الفيديو من جديد.", pending, 2, 1, 100, 1, true);
        addDivider(context, content);
        addSlider(context, content, "مدة الاستقرار",
                "الوقت المطلوب قبل العودة إلى الحد الأساسي.", pending, 3, 5, 300, 5, false);

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(false);
        scroll.addView(content);

        new AlertDialog.Builder(context)
                .setTitle("إعدادات إبراهيم")
                .setView(scroll)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("حفظ", (dialog, which) -> {
                    SharedYouTubeSettings.SABR_VIDEO_READAHEAD_TENTHS.save(pending[0]);
                    SharedYouTubeSettings.SABR_VIDEO_READAHEAD_LOW_TENTHS.save(pending[1]);
                    SharedYouTubeSettings.SABR_VIDEO_READAHEAD_RESUME_TENTHS.save(pending[2]);
                    SharedYouTubeSettings.SABR_VIDEO_READAHEAD_STABLE_SECONDS.save(pending[3]);
                })
                .show();
    }

    private static void addStatusLine(Context context, LinearLayout parent, String label, String value) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOrientation(LinearLayout.HORIZONTAL);

        TextView labelView = new TextView(context);
        labelView.setText(label);
        labelView.setTextSize(12);
        labelView.setTextColor(Color.GRAY);
        row.addView(labelView, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView valueView = new TextView(context);
        valueView.setText(value);
        valueView.setTextSize(13);
        valueView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        row.addView(valueView);
        parent.addView(row);
    }

    private static void addSlider(Context context, LinearLayout parent, String title, String description,
                                  int[] pending, int index, int min, int max, int step,
                                  boolean tenthsOfSecond) {
        LinearLayout section = new LinearLayout(context);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(0, dp(context, 9), 0, dp(context, 7));

        LinearLayout heading = new LinearLayout(context);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setOrientation(LinearLayout.HORIZONTAL);

        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextSize(14);
        titleView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.addView(titleView, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView valueView = new TextView(context);
        valueView.setText(formatValue(pending[index], tenthsOfSecond));
        valueView.setTextSize(13);
        valueView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.addView(valueView);
        section.addView(heading);

        TextView descriptionView = new TextView(context);
        descriptionView.setText(description);
        descriptionView.setTextSize(11);
        descriptionView.setTextColor(Color.GRAY);
        descriptionView.setPadding(0, dp(context, 2), 0, 0);
        section.addView(descriptionView);

        SeekBar seekBar = new SeekBar(context);
        seekBar.setMax((max - min) / step);
        seekBar.setProgress((Math.max(min, Math.min(max, pending[index])) - min) / step);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                pending[index] = min + progress * step;
                valueView.setText(formatValue(pending[index], tenthsOfSecond));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        section.addView(seekBar);
        parent.addView(section);
    }

    private static void addDivider(Context context, LinearLayout parent) {
        View divider = new View(context);
        divider.setBackgroundColor(0x22808080);
        parent.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 1)));
    }

    private static String formatValue(int value, boolean tenthsOfSecond) {
        return tenthsOfSecond
                ? String.format(Locale.ROOT, "%.1f ثانية", value / 10.0)
                : value + " ثانية";
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
