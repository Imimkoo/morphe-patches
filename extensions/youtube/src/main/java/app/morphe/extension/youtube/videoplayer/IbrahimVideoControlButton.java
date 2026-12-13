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
import android.widget.TextView;

import java.util.Locale;

import app.morphe.extension.youtube.patches.PlaybackBufferPatch;
import app.morphe.extension.youtube.patches.VideoFormat;
import app.morphe.extension.youtube.settings.Settings;

/**
 * Read-only live buffer/codec badge.
 * Playback quality, buffering, audio and video lifecycle remain under YouTube's control.
 */
@SuppressWarnings("unused")
public final class IbrahimVideoControlButton {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private IbrahimVideoControlButton() {}

    public static void initializeButton(View sourceButton) {
        TextView button = PlayerOverlayButton.addButtonWithTextOverlay(
                sourceButton,
                () -> true,
                view -> showStatus(view.getContext()),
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
        button.setContentDescription("Ibrahim: live video buffer and codec");

        Runnable updater = new Runnable() {
            @Override public void run() {
                if (!button.isAttachedToWindow()) return;
                String buffer = formatBuffer(PlaybackBufferPatch.getLastObservedBufferedDurationMs());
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

        showWelcome(contextFor(button.getContext()));
    }

    private static String formatBuffer(long bufferedMs) {
        return bufferedMs >= 0
                ? String.format(Locale.ROOT, "%.1fs", bufferedMs / 1000.0)
                : "--";
    }

    private static String getActiveCodecLabel() {
        String diagnostic = VideoFormat.getLastConfiguredVideoDecoderDiagnostic();
        String lower = diagnostic == null ? "" : diagnostic.toLowerCase(Locale.ROOT);
        if (lower.contains("video/av01")) return "AV1";
        if (lower.contains("video/x-vnd.on2.vp9") || lower.contains("video/vp9")
                || lower.contains("video/vp09")) return "VP9";
        if (lower.contains("video/avc")) return "AVC";
        return "--";
    }

    private static void showStatus(Context context) {
        String buffer = formatBuffer(PlaybackBufferPatch.getLastObservedBufferedDurationMs());
        String codec = getActiveCodecLabel();
        new AlertDialog.Builder(context)
                .setTitle("لوحة إبراهيم")
                .setMessage("الترميز النشط: " + codec
                        + "\nالبفر الحالي: " + buffer
                        + "\n\nإعدادات الجودة والتحميل والصوت والصورة يديرها YouTube تلقائيًا. "
                        + "استخدم قائمة YouTube الأصلية لتغيير الجودة.")
                .setPositiveButton("إغلاق", null)
                .show();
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
                    .setTitle("مرحبًا إبراهيم")
                    .setMessage("مرحبًا بك في لوحة إبراهيم لمعلومات الفيديو.\nرقم التواصل: 01099684558")
                    .setPositiveButton("ابدأ", null)
                    .show();
        });
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
