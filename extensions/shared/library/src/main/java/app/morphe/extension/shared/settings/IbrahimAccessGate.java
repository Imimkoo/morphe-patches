package app.morphe.extension.shared.settings;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.View;
import android.view.Gravity;
import android.view.Window;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Lightweight in-app access prompts for Ibrahim's protected settings screens. */
public final class IbrahimAccessGate {
    /** Shared password for the protected Ibrahim settings and About screen. */
    public static final String PASSWORD = "3711225";

    private static volatile boolean advancedSettingsUnlocked;

    private IbrahimAccessGate() {}

    public static boolean isAdvancedSettingsUnlocked() {
        return advancedSettingsUnlocked;
    }

    public static void setAdvancedSettingsUnlocked(boolean unlocked) {
        advancedSettingsUnlocked = unlocked;
    }

    public static void requestAccess(Context context, String title, String password,
                                     Runnable onGranted, Runnable onCancelled) {
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(context, 24), dp(context, 20), dp(context, 24), dp(context, 16));

        TextView heading = new TextView(context);
        heading.setText("أدخل كلمة مرور إبراهيم لفتح الإعدادات المتقدمة");
        heading.setTextSize(19);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(0, 0, 0, dp(context, 10));
        content.addView(heading, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView description = new TextView(context);
        description.setText("أدخل كلمة المرور للمتابعة");
        description.setTextSize(15);
        description.setAlpha(0.78f);
        description.setPadding(0, 0, 0, dp(context, 18));
        content.addView(description, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setTextSize(20);
        input.setGravity(Gravity.CENTER_VERTICAL);
        input.setMinHeight(dp(context, 64));
        input.setSelectAllOnFocus(false);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint("كلمة المرور");
        input.setPadding(dp(context, 18), dp(context, 18), dp(context, 18), dp(context, 18));

        GradientDrawable fieldBackground = new GradientDrawable();
        fieldBackground.setShape(GradientDrawable.RECTANGLE);
        fieldBackground.setCornerRadius(dp(context, 16));
        fieldBackground.setColor(0x12000000);
        fieldBackground.setStroke(dp(context, 2), 0x887F8A99);
        input.setBackground(fieldBackground);
        content.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("الإعدادات المتقدمة")
                .setView(content)
                .setPositiveButton("فتح الإعدادات", null)
                .setNegativeButton("إلغاء", (d, which) -> {
                    if (onCancelled != null) onCancelled.run();
                })
                .create();
        dialog.setOnCancelListener(d -> {
            if (onCancelled != null) onCancelled.run();
        });
        dialog.show();

        // Give the password box a wide, comfortable layout on phones.
        Window window = dialog.getWindow();
        if (window != null) {
            int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
            window.setLayout(Math.min(screenWidth - dp(context, 40), dp(context, 520)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        // Do not dismiss the dialog when the password is wrong.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (password.equals(input.getText().toString())) {
                if (onGranted != null) onGranted.run();
                dialog.dismiss();
            } else {
                input.setError("كلمة المرور غير صحيحة");
                input.requestFocus();
            }
        });
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
