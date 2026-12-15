package app.morphe.extension.youtube.videoplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ContextWrapper;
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
import android.widget.TextView;

import java.util.Locale;

import app.morphe.extension.shared.settings.SharedYouTubeSettings;
import app.morphe.extension.shared.spoof.SpoofVideoStreamsPatch;
import app.morphe.extension.youtube.patches.PlaybackBufferPatch;
import app.morphe.extension.shared.patches.VideoFormat;
import app.morphe.extension.youtube.patches.VideoInformation;
import app.morphe.extension.youtube.settings.Settings;

/** Compact live buffer/codec badge and the Ibrahim buffer controls. */
@SuppressWarnings("unused")
public final class IbrahimVideoControlButton {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private IbrahimVideoControlButton() {}

    public static void initializeButton(View sourceButton) {
        TextView button = PlayerOverlayButton.addTextButton(
                sourceButton,
                null,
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
        // Use the same transparent button slot as the other player controls. Only its
        // small text is visible; the live video remains the background.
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
        button.setContentDescription("Ibrahim: live video buffer and codec");

        Runnable updater = new Runnable() {
            @Override public void run() {
                if (!button.isAttachedToWindow()) return;
                if (!Settings.SPOOF_VIDEO_STREAMS.get()) {
                    button.setVisibility(View.GONE);
                    MAIN.postDelayed(this, 350);
                    return;
                }
                button.setVisibility(View.VISIBLE);
                long bufferedMs = getLiveBufferedDurationMs();
                String buffer = bufferedMs >= 0
                        ? String.format(Locale.ROOT, "%.1fs", bufferedMs / 1000.0)
                        : "--";
                String codec = getActiveCodecLabel();
                // One compact line sits in the normal control row: buffer first, codec second.
                button.setText(buffer + " " + codec);
                button.setContentDescription("Ibrahim. Buffer " + buffer + ". Codec " + codec);
                MAIN.postDelayed(this, 350);
            }
        };
        button.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { MAIN.removeCallbacks(updater); MAIN.post(updater); }
            @Override public void onViewDetachedFromWindow(View v) { MAIN.removeCallbacks(updater); }
        });
        if (button.isAttachedToWindow()) MAIN.post(updater);

        showWelcome(contextFor(button.getContext()));
    }

    private static long getLiveBufferedDurationMs() {
        long exoPlayerBufferMs = PlaybackBufferPatch.getLastObservedBufferedDurationMs();
        return exoPlayerBufferMs >= 0
                ? exoPlayerBufferMs
                : SpoofVideoStreamsPatch.getVideoBufferedAheadMs();
    }

    private static String getActiveCodecLabel() {
        String codec = VideoFormat.getLastConfiguredVideoCodec();
        return codec == null || codec.isEmpty() ? "--" : codec;
    }

    private static String getActiveDecoderLabel() {
        String decoder = VideoFormat.getLastConfiguredVideoDecoder();
        return decoder == null || decoder.isEmpty() ? "--" : decoder;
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

        long aheadMs = getLiveBufferedDurationMs();
        String buffer = aheadMs >= 0
                ? String.format(Locale.ROOT, "%.1f ثانية", aheadMs / 1000.0)
                : "غير متاح لهذا المسار";
        TextView status = new TextView(context);
        status.setText("الترميز النشط: " + getActiveCodecLabel()
                + "  •  المفكك النشط: " + getActiveDecoderLabel()
                + "  •  البفر الحالي: " + buffer);
        status.setTextSize(12);
        status.setPadding(0, 0, 0, dp(context, 8));
        content.addView(status);

        TextView decoderTitle = new TextView(context);
        decoderTitle.setText("مفككات الصوت والفيديو المسجلة في الهاتف");
        decoderTitle.setTextSize(13);
        decoderTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        decoderTitle.setPadding(0, dp(context, 10), 0, dp(context, 4));
        content.addView(decoderTitle);

        TextView decoderInventory = new TextView(context);
        decoderInventory.setText(VideoFormat.getAvailableMediaDecoders());
        decoderInventory.setTextSize(11);
        content.addView(decoderInventory);

        addSlider(context, content, "حد البفر الأساسي", pending, 0, 5, 300, 1, true);
        addSlider(context, content, "البفر أثناء التقديم والإرجاع", pending, 1, 5, 100, 1, true);
        addSlider(context, content, "حد استئناف التحميل", pending, 2, 1, 100, 1, true);
        addSlider(context, content, "مدة الاستقرار", pending, 3, 5, 300, 5, false);

        ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(false);
        scrollView.addView(content);

        new AlertDialog.Builder(context)
                .setTitle("إعدادات إبراهيم")
                .setView(scrollView)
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
