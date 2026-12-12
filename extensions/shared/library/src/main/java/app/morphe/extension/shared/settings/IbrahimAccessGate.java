package app.morphe.extension.shared.settings;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.Toast;

/** Lightweight in-app access prompts for Ibrahim's protected settings screens. */
public final class IbrahimAccessGate {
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
        EditText input = new EditText(context);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint("كلمة المرور");
        input.setPadding(36, 18, 36, 18);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(title)
                .setView(input, 20, 4, 20, 0)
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
}
