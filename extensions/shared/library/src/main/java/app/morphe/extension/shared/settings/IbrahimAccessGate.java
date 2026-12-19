/*
 * Copyright 2026 Morphe.
 * See the included NOTICE file for license and attribution details.
 */

package app.morphe.extension.shared.settings;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.text.InputType;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Full-screen password gate for Ibrahim's protected settings and About page. */
public final class IbrahimAccessGate {
    public static final String PASSWORD = "371122";

    private static volatile boolean advancedSettingsUnlocked;
    private static final String PREFS_NAME = "ibrahim_access_control";
    private static final String KEY_UNLOCKED = "settings_unlocked_once";
    private static final String KEY_PASSWORD_SALT = "password_salt";
    private static final String KEY_PASSWORD_HASH = "password_hash";
    private static final int PBKDF2_ITERATIONS = 120000;

    private IbrahimAccessGate() {
    }

    public static boolean isAdvancedSettingsUnlocked() {
        return advancedSettingsUnlocked;
    }

    public static void setAdvancedSettingsUnlocked(boolean unlocked) {
        // A false session value does not clear the persistent first-unlock preference.
        advancedSettingsUnlocked = unlocked;
    }

    public static boolean isAdvancedSettingsUnlocked(Context context) {
        if (advancedSettingsUnlocked) return true;
        SharedPreferences preferences = getPreferences(context);
        boolean unlocked = preferences != null && preferences.getBoolean(KEY_UNLOCKED, false);
        if (unlocked) advancedSettingsUnlocked = true;
        return unlocked;
    }

    public static void requestAccess(Context context, String title, String password,
                                     Runnable onGranted, Runnable onCancelled) {
        if (context == null) {
            if (onCancelled != null) onCancelled.run();
            return;
        }
        if (isAdvancedSettingsUnlocked(context)) {
            if (onGranted != null) onGranted.run();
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
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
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
            String entered = input.getText().toString();
            if (passwordMatches(context, entered, password)) {
                SharedPreferences preferences = getPreferences(context);
                if (!hasStoredPassword(preferences)) savePassword(context, entered);
                if (preferences != null) preferences.edit().putBoolean(KEY_UNLOCKED, true).apply();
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

    /** Password manager displayed inside the protected settings screen. */
    public static void showPasswordManager(Context context) {
        if (context == null) return;

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(context, 18), dp(context, 8), dp(context, 18), dp(context, 4));

        TextView description = new TextView(context);
        description.setText("أدخل كلمة المرور الحالية ثم اختر كلمة مرور جديدة.");
        description.setTextSize(13);
        content.addView(description);

        EditText current = makePasswordField(context, "كلمة المرور الحالية");
        EditText replacement = makePasswordField(context, "كلمة المرور الجديدة");
        EditText confirmation = makePasswordField(context, "تأكيد كلمة المرور الجديدة");
        addPasswordField(content, current, context);
        addPasswordField(content, replacement, context);
        addPasswordField(content, confirmation, context);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("إدارة كلمة المرور")
                .setView(content)
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("حفظ كلمة المرور", null)
                .create();

        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    String oldPassword = current.getText().toString();
                    String newPassword = replacement.getText().toString();
                    String repeated = confirmation.getText().toString();

                    if (!passwordMatches(context, oldPassword, PASSWORD)) {
                        current.setError("كلمة المرور الحالية غير صحيحة");
                        current.requestFocus();
                        return;
                    }
                    if (newPassword.length() < 6 || newPassword.length() > 64) {
                        replacement.setError("استخدم من 6 إلى 64 حرفًا أو رقمًا");
                        replacement.requestFocus();
                        return;
                    }
                    if (!newPassword.equals(repeated)) {
                        confirmation.setError("التأكيد غير مطابق");
                        confirmation.requestFocus();
                        return;
                    }
                    if (!savePassword(context, newPassword)) {
                        Toast.makeText(context, "تعذر حفظ كلمة المرور", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Toast.makeText(context, "تم تغيير كلمة المرور", Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                }));
        dialog.show();
    }

    private static boolean passwordMatches(Context context, String candidate, String legacyPassword) {
        if (candidate == null) return false;
        SharedPreferences preferences = getPreferences(context);
        if (!hasStoredPassword(preferences)) {
            String fallback = legacyPassword == null ? PASSWORD : legacyPassword;
            return MessageDigest.isEqual(candidate.getBytes(StandardCharsets.UTF_8),
                    fallback.getBytes(StandardCharsets.UTF_8));
        }
        try {
            byte[] salt = fromHex(preferences.getString(KEY_PASSWORD_SALT, ""));
            byte[] expected = fromHex(preferences.getString(KEY_PASSWORD_HASH, ""));
            byte[] actual = derivePasswordHash(candidate, salt);
            boolean matches = MessageDigest.isEqual(expected, actual);
            java.util.Arrays.fill(actual, (byte) 0);
            return matches;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean hasStoredPassword(SharedPreferences preferences) {
        return preferences != null && preferences.contains(KEY_PASSWORD_SALT)
                && preferences.contains(KEY_PASSWORD_HASH);
    }

    private static boolean savePassword(Context context, String password) {
        SharedPreferences preferences = getPreferences(context);
        if (preferences == null) return false;
        try {
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            byte[] hash = derivePasswordHash(password, salt);
            preferences.edit()
                    .putString(KEY_PASSWORD_SALT, toHex(salt))
                    .putString(KEY_PASSWORD_HASH, toHex(hash))
                    .apply();
            java.util.Arrays.fill(hash, (byte) 0);
            java.util.Arrays.fill(salt, (byte) 0);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static byte[] derivePasswordHash(String password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder output = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) output.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
        return output.toString();
    }

    private static byte[] fromHex(String text) {
        if (text == null || (text.length() & 1) != 0) throw new IllegalArgumentException("Invalid hex");
        byte[] output = new byte[text.length() / 2];
        for (int i = 0; i < output.length; i++) {
            int high = Character.digit(text.charAt(i * 2), 16);
            int low = Character.digit(text.charAt(i * 2 + 1), 16);
            if (high < 0 || low < 0) throw new IllegalArgumentException("Invalid hex");
            output[i] = (byte) ((high << 4) | low);
        }
        return output;
    }

    private static SharedPreferences getPreferences(Context context) {
        if (context == null) return null;
        Context appContext = context.getApplicationContext();
        return (appContext == null ? context : appContext)
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static EditText makePasswordField(Context context, String hint) {
        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setTextSize(16);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint(hint);
        input.setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 10));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0x12000000);
        background.setCornerRadius(dp(context, 12));
        background.setStroke(dp(context, 1), 0x887F8A99);
        input.setBackground(background);
        return input;
    }

    private static void addPasswordField(LinearLayout parent, EditText input, Context context) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 54));
        params.topMargin = dp(context, 9);
        parent.addView(input, params);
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
