/*
 * Copyright 2026 Morphe.
 * See the included NOTICE file for license and attribution details.
 */

package app.morphe.extension.shared.settings;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Full-screen password gate for Ibrahim's protected settings and About page. */
public final class IbrahimAccessGate {
    public static final String PASSWORD = "371122";

    private static volatile boolean advancedSettingsUnlocked;

    private IbrahimAccessGate() {
    }

    public static boolean isAdvancedSettingsUnlocked() {
        return advancedSettingsUnlocked;
    }

    public static void setAdvancedSettingsUnlocked(boolean unlocked) {
        advancedSettingsUnlocked = unlocked;
    }

    public static void requestAccess(Context context, String title, String password,
                                     Runnable onGranted, Runnable onCancelled) {
        if (context == null) {
            if (onCancelled != null) onCancelled.run();
            return;
        }

        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);

        LinearLayout root = new LinearLayout(context);
        root.setGravity(Gravity.CENTER);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 22), dp(context, 24), dp(context, 22), dp(context, 24));
        root.setBackgroundColor(0xF20B0F14);

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(context, 26), dp(context, 30), dp(context, 26), dp(context, 26));
        GradientDrawable cardBackground = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF282E37, 0xFF171B21}
        );
        cardBackground.setCornerRadius(dp(context, 26));
        cardBackground.setStroke(dp(context, 1), 0x667F8998);
        card.setBackground(cardBackground);
        card.setElevation(dp(context, 12));

        TextView logo = new TextView(context);
        logo.setText("▶");
        logo.setTextColor(Color.WHITE);
        logo.setTextSize(28);
        logo.setGravity(Gravity.CENTER);
        logo.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable logoBackground = new GradientDrawable();
        logoBackground.setShape(GradientDrawable.OVAL);
        logoBackground.setColor(0xFFFF0033);
        logo.setBackground(logoBackground);
        card.addView(logo, new LinearLayout.LayoutParams(dp(context, 76), dp(context, 76)));

        TextView brand = new TextView(context);
        brand.setText("IBRAHIM");
        brand.setTextColor(Color.WHITE);
        brand.setTextSize(18);
        brand.setLetterSpacing(0.12f);
        brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        brand.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams brandParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brandParams.topMargin = dp(context, 18);
        card.addView(brand, brandParams);

        TextView heading = new TextView(context);
        heading.setText(title == null || title.trim().isEmpty() ? "الإعدادات المحمية" : title);
        heading.setTextColor(Color.WHITE);
        heading.setTextSize(21);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headingParams.topMargin = dp(context, 10);
        card.addView(heading, headingParams);

        TextView description = new TextView(context);
        description.setText("أدخل كلمة المرور للمتابعة إلى إعدادات إبراهيم.");
        description.setTextColor(0xFFB8C0CC);
        description.setTextSize(14);
        description.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descriptionParams.topMargin = dp(context, 8);
        descriptionParams.bottomMargin = dp(context, 24);
        card.addView(description, descriptionParams);

        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setTextSize(20);
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(0xFF8993A0);
        input.setGravity(Gravity.CENTER);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint("••••••");
        input.setSelectAllOnFocus(false);
        input.setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14));
        GradientDrawable inputBackground = new GradientDrawable();
        inputBackground.setColor(0xFF10151B);
        inputBackground.setCornerRadius(dp(context, 14));
        inputBackground.setStroke(dp(context, 1), 0xFF697584);
        input.setBackground(inputBackground);
        card.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 58)));

        TextView unlock = makeAction(context, "فتح الإعدادات", 0xFFFF0033, Color.WHITE);
        LinearLayout.LayoutParams unlockParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 52));
        unlockParams.topMargin = dp(context, 22);
        card.addView(unlock, unlockParams);

        TextView cancelButton = makeAction(context, "رجوع", 0xFF323A45, 0xFFE5EAF0);
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 48));
        cancelParams.topMargin = dp(context, 10);
        card.addView(cancelButton, cancelParams);

        root.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(root);

        final boolean[] completed = {false};
        Runnable cancelAction = () -> {
            if (completed[0]) return;
            completed[0] = true;
            if (onCancelled != null) onCancelled.run();
        };

        unlock.setOnClickListener(view -> {
            if (password != null && password.equals(input.getText().toString())) {
                completed[0] = true;
                advancedSettingsUnlocked = true;
                dialog.dismiss();
                if (onGranted != null) onGranted.run();
            } else {
                input.setError("كلمة المرور غير صحيحة");
                input.setText("");
                input.requestFocus();
            }
        });
        cancelButton.setOnClickListener(view -> {
            cancelAction.run();
            dialog.dismiss();
        });
        dialog.setOnCancelListener(ignored -> cancelAction.run());

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }
    }

    private static TextView makeAction(Context context, String label, int background, int foreground) {
        TextView view = new TextView(context);
        view.setText(label);
        view.setTextColor(foreground);
        view.setTextSize(15);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(background);
        shape.setCornerRadius(dp(context, 14));
        view.setBackground(shape);
        return view;
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
