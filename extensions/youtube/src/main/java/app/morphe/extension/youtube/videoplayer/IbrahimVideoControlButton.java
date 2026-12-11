package app.morphe.extension.youtube.videoplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

import app.morphe.extension.shared.spoof.requests.StreamingDataRequest;
import app.morphe.extension.youtube.patches.VideoInformation;
import app.morphe.extension.youtube.patches.VideoFormat;
import app.morphe.extension.youtube.settings.Settings;

/** In-player entry point for Ibrahim's unified video buffer controls. */
@SuppressWarnings("unused")
public final class IbrahimVideoControlButton {
    private IbrahimVideoControlButton() {}

    public static void initializeButton(View sourceButton) {
        TextView button = PlayerOverlayButton.addButtonWithTextOverlay(
                sourceButton,
                () -> Settings.SPOOF_VIDEO_STREAMS.get(),
                view -> showDialog(view.getContext()),
                null
        );
        if (button != null) {
            button.setText("إب");
            button.setContentDescription("إعدادات إبراهيم للفيديو");
            showWelcome(contextFor(button.getContext()));
        }
    }

    private static Activity contextFor(Context context) {
        Context current = context;
        while (current instanceof ContextWrapper && !(current instanceof Activity)) {
            current = ((ContextWrapper) current).getBaseContext();
        }
        return current instanceof Activity ? (Activity) current : null;
    }

    private static void showWelcome(Activity activity) {
        if (activity == null || Settings.IBRAHIM_WELCOME_SHOWN.get()) {
            return;
        }
        Settings.IBRAHIM_WELCOME_SHOWN.save(true);
        activity.getWindow().getDecorView().post(() -> {
            if (activity.isFinishing()) {
                return;
            }
            new AlertDialog.Builder(activity)
                    .setTitle("مرحبًا إبراهيم")
                    .setMessage("تم تجهيز مشغل الفيديو الخاص بك.\n\nإعداد وتطوير: إبراهيم")
                    .setPositiveButton("ابدأ", null)
                    .show();
        });
    }

    private static void showDialog(Context context) {
        final int[] pending = {
                Settings.SABR_VIDEO_READAHEAD_TENTHS.get(),
                Settings.SABR_VIDEO_READAHEAD_LOW_TENTHS.get(),
                Settings.SABR_VIDEO_READAHEAD_RESUME_TENTHS.get(),
                Settings.SABR_VIDEO_READAHEAD_STABLE_SECONDS.get()
        };

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int horizontal = dp(context, 22);
        content.setPadding(horizontal, dp(context, 8), horizontal, dp(context, 4));
        ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(false);
        scrollView.addView(content);

        String videoId = VideoInformation.getStartingOrPlayingVideoId();
        boolean sabrActive = videoId != null && !videoId.isEmpty()
                && StreamingDataRequest.playerClientUsesSABR(videoId);

        TextView status = new TextView(context);
        boolean exoPlayerActive = VideoInformation.isExoPlayerInitialized();
        String playbackStatus = sabrActive
                ? "المسار الحالي يستخدم SABR — التحكم في بفر الفيديو نشط."
                : exoPlayerActive
                        ? "المسار الحالي يستخدم ExoPlayer — التحكم في بفر الفيديو نشط."
                        : "لم يتم التعرف على محرك البث الحالي؛ إعدادات البفر محفوظة لكن تطبيقها غير مؤكد.";
        String[] availableSoftwareAv1 = VideoFormat.getSoftwareAv1DecoderNames();
        String lastCreatedAv1 = VideoFormat.getLastCreatedAv1DecoderName();
        String codecStatus = availableSoftwareAv1.length == 0
                ? "مفككات AV1 البرمجية: غير موجودة."
                : "مفككات AV1 البرمجية المتاحة: "
                        + java.util.Arrays.toString(availableSoftwareAv1);
        codecStatus += lastCreatedAv1 == null
                ? "\nلم يتم إنشاء Decoder AV1 برمجي في هذه الجلسة بعد."
                : "\nآخر Decoder AV1 تم إنشاؤه: " + lastCreatedAv1;

        String streamStatus = app.morphe.extension.shared.spoof.requests.StreamingDataRequest
                .getLastSelectedStreamDiagnostic();
        String configuredDecoder = VideoFormat.getLastConfiguredVideoDecoderDiagnostic();
        status.setText(playbackStatus
                + "\n\nبيانات Stream التي اختارها يوتيوب:"
                + "\n" + streamStatus
                + "\n\n" + codecStatus
                + "\n\nآخر Decoder فيديو تمت تهيئته بنجاح:"
                + "\n" + configuredDecoder);
        status.setTextSize(13);
        status.setPadding(0, 0, 0, dp(context, 12));
        content.addView(status);

        addSlider(context, content, "البفر المستقر", pending, 0, 5, 300, 1, true);
        addSlider(context, content, "البفر المنخفض أثناء التقديم والإرجاع", pending, 1, 5, 100, 1, true);
        addSlider(context, content, "حد استئناف التحميل", pending, 2, 1, 100, 1, true);
        addSlider(context, content, "مدة الاستقرار", pending, 3, 5, 300, 5, false);

        new AlertDialog.Builder(context)
                .setTitle("إعدادات إبراهيم للفيديو")
                .setView(scrollView)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("حفظ", (dialog, which) -> {
                    Settings.SABR_VIDEO_READAHEAD_TENTHS.save(pending[0]);
                    Settings.SABR_VIDEO_READAHEAD_LOW_TENTHS.save(pending[1]);
                    Settings.SABR_VIDEO_READAHEAD_RESUME_TENTHS.save(pending[2]);
                    Settings.SABR_VIDEO_READAHEAD_STABLE_SECONDS.save(pending[3]);
                })
                .show();
    }

    private static void addSlider(Context context, LinearLayout parent, String title,
                                  int[] pending, int index, int min, int max, int step,
                                  boolean tenthsOfSecond) {
        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextSize(14);
        titleView.setPadding(0, dp(context, 8), 0, dp(context, 2));
        parent.addView(titleView);

        TextView valueView = new TextView(context);
        valueView.setText(formatValue(pending[index], tenthsOfSecond));
        valueView.setTextSize(13);
        parent.addView(valueView);

        SeekBar seekBar = new SeekBar(context);
        seekBar.setMax((max - min) / step);
        seekBar.setProgress((Math.max(min, Math.min(max, pending[index])) - min) / step);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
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
