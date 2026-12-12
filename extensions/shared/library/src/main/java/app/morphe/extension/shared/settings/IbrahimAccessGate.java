package app.morphe.extension.shared.settings;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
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
        content.setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 8));

        TextView heading = new TextView(context);
        heading.setText("كلمة سر الإعدادات من صنع إبراهيم");
        heading.setTextSize(16);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setPadding(0, 0, 0, dp(context, 5));
        content.addView(heading, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView description = new TextView(context);
        description.setText("أدخل كلمة السر لفتح: " + title);
        description.setTextSize(12);
        description.setAlpha(0.78f);
        description.setPadding(0, 0, 0, dp(context, 12));
        content.addView(description, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setTextSize(16);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint("اكتب كلمة السر");
        input.setPadding(dp(context, 14), dp(context, 11), dp(context, 14), dp(context, 11));

        GradientDrawable fieldBackground = new GradientDrawable();
        fieldBackground.setShape(GradientDrawable.RECTANGLE);
        fieldBackground.setCornerRadius(dp(context, 12));
        fieldBackground.setColor(0x12000000);
        fieldBackground.setStroke(dp(context, 1), 0x887F8A99);
        input.setBackground(fieldBackground);
        content.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(title)
                .setView(content)
                .setPositiveButton("فتح", (d, which) -> {
                    if (password.equals(input.getText().toString())) {
                        if (onGranted != null) onGranted.run();
                    } else {
                        Toast.makeText(context, "كلمة المرور غير صحيحة", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("إلغاء", (d, which) -> {
                    if (onCancelled != null) onCancelled.run();
                })
                .create();
        dialog.setOnCancelListener(d -> {
            if (onCancelled != null) onCancelled.run();
        });
        dialog.show();
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
