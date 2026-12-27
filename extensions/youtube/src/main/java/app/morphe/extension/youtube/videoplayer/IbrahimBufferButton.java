package app.morphe.extension.youtube.videoplayer;

import android.app.AlertDialog;
import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import app.morphe.extension.shared.Logger;

/** Compact in-player readout and the two-slider Ibrahim buffer panel. */
@SuppressWarnings("unused")
public final class IbrahimBufferButton {
    private IbrahimBufferButton() {}

    /** Injected beside YouTube's other bottom player controls. */
    public static void initializeButton(View controlsView) {
        if (controlsView == null) return;

        try {
            TextView button = PlayerOverlayButton.addTextButton(
                    controlsView,
                    null,
                    view -> showPanel(view.getContext()),
                    null
            );
            if (button == null) return;

            button.setText("0ث");
            button.setContentDescription("إعدادات البفر");
            IbrahimBufferController.bindButton(button.getContext(), button);
        } catch (Exception exception) {
            Logger.printException(() -> "Ibrahim buffer button initialization failed", exception);
        }
    }

    private static void showPanel(Context context) {
        try {
            final int forwardDefault = IbrahimBufferController.getForwardSeconds(context);
            final int resumeDefault = IbrahimBufferController.getResumeSeconds(context);

            LinearLayout content = new LinearLayout(context);
            content.setOrientation(LinearLayout.VERTICAL);
            int sidePadding = dp(context, 20);
            content.setPadding(sidePadding, dp(context, 8), sidePadding, dp(context, 4));

            TextView forwardLabel = new TextView(context);
            forwardLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            forwardLabel.setText(forwardText(forwardDefault));
            content.addView(forwardLabel);

            SeekBar forwardBar = new SeekBar(context);
            forwardBar.setMax(120);
            forwardBar.setMin(1);
            forwardBar.setProgress(forwardDefault);
            content.addView(forwardBar);

            TextView resumeLabel = new TextView(context);
            resumeLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            resumeLabel.setPadding(0, dp(context, 12), 0, 0);
            resumeLabel.setText(resumeText(resumeDefault));
            content.addView(resumeLabel);

            SeekBar resumeBar = new SeekBar(context);
            resumeBar.setMin(0);
            resumeBar.setMax(Math.max(0, forwardDefault - 1));
            resumeBar.setProgress(resumeDefault);
            content.addView(resumeBar);

            forwardBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    int forward = Math.max(1, progress);
                    int maxResume = Math.max(0, forward - 1);
                    resumeBar.setMax(maxResume);
                    if (resumeBar.getProgress() > maxResume) {
                        resumeBar.setProgress(maxResume);
                    }
                    forwardLabel.setText(forwardText(forward));
                    resumeLabel.setText(resumeText(resumeBar.getProgress()));
                }

                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });

            resumeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    resumeLabel.setText(resumeText(progress));
                }

                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });

            new AlertDialog.Builder(context)
                    .setTitle("التحكم في البفر")
                    .setView(content)
                    .setNegativeButton("إلغاء", null)
                    .setPositiveButton("حفظ", (dialog, which) ->
                            IbrahimBufferController.saveSettings(
                                    context,
                                    forwardBar.getProgress(),
                                    resumeBar.getProgress()
                            ))
                    .show();
        } catch (Exception exception) {
            Logger.printException(() -> "Ibrahim buffer panel failed", exception);
        }
    }

    private static String forwardText(int seconds) {
        return "البفر الأمامي: " + seconds + " ثانية";
    }

    private static String resumeText(int seconds) {
        return "استئناف التحميل عند: " + seconds + " ثانية";
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
