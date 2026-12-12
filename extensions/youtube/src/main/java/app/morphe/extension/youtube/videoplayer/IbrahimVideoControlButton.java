package app.morphe.extension.youtube.videoplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.Typeface;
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

import app.morphe.extension.shared.patches.SettingsNamePatch;
import app.morphe.extension.shared.settings.SharedYouTubeSettings;
import app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch;
import app.morphe.extension.youtube.patches.VideoFormat;
import app.morphe.extension.youtube.patches.VideoInformation;
import app.morphe.extension.youtube.settings.Settings;

/** Compact live buffer/codec badge and the Ibrahim buffer controls. */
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
        button.setMinWidth(dp(button.getContext(), 42));
        button.setMinHeight(dp(button.getContext(), 42));
        button.setPadding(dp(button.getContext(), 2), dp(button.getContext(), 2),
                dp(button.getContext(), 2), dp(button.getContext(), 2));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0xCC171717);
        circle.setStroke(dp(button.getContext(), 1), 0xFF777777);
        button.setBackground(circle);
        ViewGroup.LayoutParams params = button.getLayoutParams();
        if (params != null) {
            params.width = dp(button.getContext(), 44);
            params.height = dp(button.getContext(), 44);
            button.setLayoutParams(params);
        }
        button.setContentDescription("Ibrahim: live video buffer and codec");

        Runnable updater = new Runnable() {
            @Override public void run() {
                if (!button.isAttachedToWindow()) return;
                long aheadMs = SpoofVideoStreamsPatch.getVideoBufferedAheadMs();
                long targetMs = SpoofVideoStreamsPatch.getVideoBufferTargetMs();
                String buffer = aheadMs >= 0
                        ? String.format(Locale.ROOT, "%.1fs", aheadMs / 1000.0)
                        : String.format(Locale.ROOT, "~%.1fs", targetMs / 1000.0);
                String codec = getActiveCodecLabel();
                button.setText(buffer + "\n" + codec);
                button.setContentDescription("Ibrahim. Buffer " + buffer + ". Codec " + codec);
                MAIN.postDelayed(this, 700);
            }
        };
        button.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { MAIN.removeCallbacks(updater); MAIN.post(updater); }
            @Override public void onViewDetachedFromWindow(View v) { MAIN.removeCallbacks(updater); }
        });
        if (button.isAttachedToWindow()) MAIN.post(updater);

        showWelcome(contextFor(button.getContext()));
    }

    private static String getActiveCodecLabel() {
        String diagnostic = VideoFormat.getLastConfiguredVideoDecoderDiagnostic();
        String lower = diagnostic == null ? "" : diagnostic.toLowerCase(Locale.ROOT);
        if (lower.contains("video/av01")) return "AV1";
        if (lower.contains("video/x-vnd.on2.vp9") || lower.contains("video/vp9")) return "VP9";
        if (lower.contains("video/avc")) return "AVC";
        return "--";
    }

    private static Activity contextFor(Context context) {
        Context current = context;
        while (current instanceof ContextWrapper && !(current instanceof Activity)) {
            current = ((ContextWrapper) current).getBaseContext();
        }
        return current instanceof Activity ? (Activity) current : null;
    }

    private static void showWelcome(Activity activity) {
        if (activity == null || Settings.IBRAHIM_WELCOME_SHOWN.get()) return;
        Settings.IBRAHIM_WELCOME_SHOWN.save(true);
        activity.getWindow().getDecorView().post(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            new AlertDialog.Builder(activity)
                    .setTitle("Ibrahim")
                    .setMessage("مرحبًا بك في إعدادات إبراهيم للفيديو.")
                    .setPositiveButton("ابدأ", null)
                    .show();
        });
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
        content.setPadding(dp(context, 18), dp(context, 4), dp(context, 18), dp(context, 2));

        long aheadMs = SpoofVideoStreamsPatch.getVideoBufferedAheadMs();
        String buffer = aheadMs >= 0
                ? String.format(Locale.ROOT, "%.1f ثانية", aheadMs / 1000.0)
                : "غير متاح لهذا المسار";
        TextView status = new TextView(context);
        status.setText("الترميز النشط: " + getActiveCodecLabel() + "  •  البفر الحالي: " + buffer);
        status.setTextSize(12);
        status.setPadding(0, 0, 0, dp(context, 8));
        content.addView(status);

        addSlider(context, content, "حد البفر الأساسي", pending, 0, 5, 300, 1, true);
        addSlider(context, content, "البفر أثناء التقديم والإرجاع", pending, 1, 5, 100, 1, true);
        addSlider(context, content, "حد استئناف التحميل", pending, 2, 1, 100, 1, true);
        addSlider(context, content, "مدة الاستقرار", pending, 3, 5, 300, 5, false);

        new AlertDialog.Builder(context)
                .setTitle("إعدادات إبراهيم")
                .setView(content)
                .setNegativeButton("إغلاق", null)
                .setPositiveButton("حفظ", (dialog, which) -> {
                    SharedYouTubeSettings.SABR_VIDEO_READAHEAD_TENTHS.save(pending[0]);
                    SharedYouTubeSettings.SABR_VIDEO_READAHEAD_LOW_TENTHS.save(pending[1]);
                    SharedYouTubeSettings.SABR_VIDEO_READAHEAD_RESUME_TENTHS.save(pending[2]);
                    SharedYouTubeSettings.SABR_VIDEO_READAHEAD_STABLE_SECONDS.save(pending[3]);
                })
                .show();
    }

    private static void addSlider(Context context, LinearLayout parent, String title,
                                  int[] pending, int index, int min, int max, int step,
                                  boolean tenthsOfSecond) {
        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextSize(13);
        titleView.setPadding(0, dp(context, 5), 0, 0);
        parent.addView(titleView);

        TextView valueView = new TextView(context);
        valueView.setText(formatValue(pending[index], tenthsOfSecond));
        valueView.setTextSize(12);
        parent.addView(valueView);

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
        parent.addView(seekBar);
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
