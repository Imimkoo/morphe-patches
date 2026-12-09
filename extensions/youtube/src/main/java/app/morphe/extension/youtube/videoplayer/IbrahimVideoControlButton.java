/*
 * Copyright 2026.
 * Ibrahim Universal Video Control - independent implementation.
 */
package app.morphe.extension.youtube.videoplayer;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.pm.PackageInfo;
import android.content.Context;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import app.morphe.extension.youtube.patches.VideoFormat;
import java.lang.reflect.Method;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.spoof.requests.StreamingDataRequest;
import app.morphe.extension.shared.spoof.ClientType;
import app.morphe.extension.youtube.patches.VideoInformation;

/**
 * Independent codec and load-control policy. Does not delegate to the upstream
 * DisableVideoCodecsPatch or PlaybackBufferPatch implementations.
 */
@SuppressWarnings("unused")
public final class IbrahimVideoControlButton {
    private static final String PREFS = "ibrahim_universal_video_control";
    private static final String MODE_KEY = "codec_mode_v2";
    private static final String BUFFER_ENABLED_KEY = "buffer_enabled";
    private static final String BUFFER_TARGET_KEY = "buffer_target_seconds";
    private static final String BUFFER_RESUME_KEY = "buffer_resume_seconds";
    private static final String BUFFER_STABILITY_KEY = "buffer_stability_ms";
    private static final String AUDIO_ONLY_KEY = "audio_only";

    public static final int DEFAULT = 0;
    public static final int PREFER_AV1 = 1;
    public static final int FORCE_AV1_ONLY = 2;

    private static volatile Context appContext;
    private static volatile boolean bufferThrottled;
    private static volatile long bufferResumeCandidateSinceMs = -1L;
    private static volatile String lastRendererState = "UNKNOWN";
    private static volatile long lastBufferedUs = -1L;
    private static volatile String bufferVideoId = "";
    private static volatile int dav1dAvailabilityCache = -1;
    private static volatile String lastAdaptiveFormatSummary = "لم تصل قائمة صيغ بعد";
    private static volatile String lastCodecDecision = "لم يتم اتخاذ قرار بعد";

    private IbrahimVideoControlButton() {}

    /** Injection point called from the player overlay controls row. */
    public static void initializeButton(View controlsView) {
        try {
            appContext = controlsView.getContext().getApplicationContext();
            TextView button = PlayerOverlayButton.addButtonWithTextOverlay(
                    controlsView,
                    view -> showPanel(view.getContext()),
                    null
            );
            if (button != null) button.setText("إبراهيم");
        } catch (Exception ex) {
            Logger.printException(() -> "Ibrahim button initialization failed", ex);
        }
    }

    private static int getMode(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(MODE_KEY, PREFER_AV1);
    }

    private static Context getContext() {
        Context context = appContext;
        return context != null ? context : Utils.getContext();
    }

    private static boolean isAudioOnly(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(AUDIO_ONLY_KEY, false);
    }

    private static boolean isDav1dAvailable() {
        int cached = dav1dAvailabilityCache;
        if (cached >= 0) return cached == 1;
        boolean available = false;
        try {
            Class<?> library = Class.forName("androidx.media3.decoder.av1.Dav1dLibrary");
            Method method = library.getMethod("a");
            available = Boolean.TRUE.equals(method.invoke(null));
        } catch (Throwable ignored) {
            available = false;
        }
        dav1dAvailabilityCache = available ? 1 : -1;
        return available;
    }

    public static ClientType getPreferredAv1Client(ClientType requested) {
        Context context = getContext();
        if (context == null) return requested;
        if (isAudioOnly(context) || getMode(context) == DEFAULT || !isDav1dAvailable()) return requested;
        // Prefer the AV1-capable visionOS device profile that does not require the
        // JavaScript/PoToken path used by TV_SIMPLY. TV_SIMPLY and TV_SABR can be
        // skipped entirely when the embedded JS engine is unavailable.
        if (requested == ClientType.ANDROID_VR_SABR
                || requested == ClientType.ANDROID_VR_DASH
                || requested == ClientType.ANDROID_VR_EXPERIMENTAL) {
            return ClientType.ANDROID_XR_EXPERIMENTAL;
        }
        // The 1.06 AV1 profile deliberately uses the 17,1 device model that YouTube
        // documents as receiving AV1 streams, while retaining the no-JS visionOS path.
        return ClientType.VISIONOS_1_06_AV1;
    }

    private static boolean isBufferEnabled(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(BUFFER_ENABLED_KEY, true);
    }

    private static int getTargetSeconds(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(BUFFER_TARGET_KEY, 12);
    }

    private static int getResumeSeconds(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(BUFFER_RESUME_KEY, 8);
    }

    private static int getStabilityMillis(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(BUFFER_STABILITY_KEY, 500);
    }

    private static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static int themeColor(Context context, int attribute, int fallback) {
        TypedValue value = new TypedValue();
        if (!context.getTheme().resolveAttribute(attribute, value, true)) return fallback;
        if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return value.data;
        }
        if (value.resourceId != 0) {
            try { return context.getColor(value.resourceId); } catch (Exception ignored) {}
        }
        return fallback;
    }

    private static int blendColor(int base, int overlay, float amount) {
        float inverse = 1f - amount;
        return Color.rgb(
                Math.round(Color.red(base) * inverse + Color.red(overlay) * amount),
                Math.round(Color.green(base) * inverse + Color.green(overlay) * amount),
                Math.round(Color.blue(base) * inverse + Color.blue(overlay) * amount));
    }

    private static TextView panelText(Context context, String value, float sizeSp, int color, boolean bold) {
        TextView text = new TextView(context);
        text.setText(value);
        text.setTextSize(sizeSp);
        text.setTextColor(color);
        if (bold) text.setTypeface(null, android.graphics.Typeface.BOLD);
        return text;
    }

    private static LinearLayout panelSection(Context context, LinearLayout parent, String title,
                                             int surfaceColor, int textColor) {
        LinearLayout section = new LinearLayout(context);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14));
        GradientDrawable background = new GradientDrawable();
        background.setColor(surfaceColor);
        background.setCornerRadius(dp(context, 18));
        section.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(context, 10);
        parent.addView(section, params);
        TextView heading = panelText(context, title, 15, textColor, true);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        headingParams.bottomMargin = dp(context, 8);
        section.addView(heading, headingParams);
        return section;
    }

    private static void showPanel(Context context) {
        try {
            final int textPrimary = themeColor(context, android.R.attr.textColorPrimary, 0xFFF4F6FA);
            final int textSecondary = blendColor(textPrimary, themeColor(context, android.R.attr.colorBackground, 0xFF111827), 0.32f);
            final int pageColor = themeColor(context, android.R.attr.colorBackground, 0xFF111827);
            final int accent = themeColor(context, android.R.attr.colorAccent, 0xFFFF5252);
            final int surfaceColor = blendColor(pageColor, textPrimary, 0.07f);

            LinearLayout root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(dp(context, 18), dp(context, 16), dp(context, 18), dp(context, 14));
            GradientDrawable rootBackground = new GradientDrawable();
            rootBackground.setColor(pageColor);
            rootBackground.setCornerRadii(new float[] {
                    dp(context, 26), dp(context, 26), dp(context, 26), dp(context, 26),
                    dp(context, 0), dp(context, 0), dp(context, 0), dp(context, 0)
            });
            root.setBackground(rootBackground);

            LinearLayout header = new LinearLayout(context);
            header.setOrientation(LinearLayout.VERTICAL);
            TextView title = panelText(context, "إبراهيم", 23, textPrimary, true);
            header.addView(title);
            TextView subtitle = panelText(context, "مركز التحكم الذكي في الفيديو", 13, textSecondary, false);
            LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            subtitleParams.topMargin = dp(context, 2);
            header.addView(subtitle, subtitleParams);
            root.addView(header);

            ScrollView scroll = new ScrollView(context);
            scroll.setFillViewport(false);
            LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
            scrollParams.topMargin = dp(context, 14);
            scrollParams.bottomMargin = dp(context, 8);
            root.addView(scroll, scrollParams);

            LinearLayout content = new LinearLayout(context);
            content.setOrientation(LinearLayout.VERTICAL);
            scroll.addView(content);

            LinearLayout codecSection = panelSection(context, content, "اختيار الترميز", surfaceColor, textPrimary);
            RadioGroup codecGroup = new RadioGroup(context);
            codecGroup.setOrientation(RadioGroup.VERTICAL);
            int[] modes = { PREFER_AV1, FORCE_AV1_ONLY, DEFAULT };
            String[] labels = {
                    "الأفضل تلقائيًا — AV1 أولًا مع السماح ببديل متوافق",
                    "AV1 فقط — إذا لم تتوفر نسخة AV1 قابلة للفك فسيتوقف الفيديو بدل تغيير الترميز",
                    "اختيار YouTube الأصلي — بدون فرض ترميز"
            };
            int selectedMode = getMode(context);
            for (int i = 0; i < modes.length; i++) {
                RadioButton option = new RadioButton(context);
                option.setId(View.generateViewId());
                option.setTag(modes[i]);
                option.setText(labels[i]);
                option.setTextSize(14);
                option.setTextColor(textPrimary);
                option.setPadding(0, dp(context, 5), 0, dp(context, 5));
                codecGroup.addView(option);
                if (modes[i] == selectedMode) option.setChecked(true);
            }
            codecSection.addView(codecGroup);
            String codecHintText = isDav1dAvailable()
                    ? "تفضيل AV1 يطلب نسخة AV1 أولًا مع إبقاء بدائل التشغيل. لا يتم تزوير قدرات الجهاز."
                    : "مفكك dav1d غير متاح الآن؛ سيحتفظ التطبيق بترميزات YouTube المتوافقة حتى لا يتوقف الفيديو.";
            TextView codecHint = panelText(context, codecHintText, 12, textSecondary, false);
            codecSection.addView(codecHint);

            LinearLayout bufferSection = panelSection(context, content, "توفير الإنترنت والتحكم في البفر",
                    surfaceColor, textPrimary);
            CheckBox bufferEnabled = new CheckBox(context);
            bufferEnabled.setText("تفعيل التحكم في التحميل المسبق");
            bufferEnabled.setTextColor(textPrimary);
            bufferEnabled.setTextSize(14);
            bufferEnabled.setChecked(isBufferEnabled(context));
            bufferSection.addView(bufferEnabled);

            final TextView targetLabel = panelText(context, "", 13, textPrimary, false);
            final SeekBar targetBar = new SeekBar(context);
            targetBar.setMax(120);
            targetBar.setProgress(Math.max(0, Math.min(120, getTargetSeconds(context))));
            targetLabel.setText("الحد الأمامي: " + (targetBar.getProgress() == 0 ? "غير محدود" : targetBar.getProgress() + " ثانية"));
            bufferSection.addView(targetLabel);
            bufferSection.addView(targetBar);

            final TextView resumeLabel = panelText(context, "", 13, textPrimary, false);
            final SeekBar resumeBar = new SeekBar(context);
            resumeBar.setMax(60);
            resumeBar.setProgress(Math.max(1, Math.min(60, getResumeSeconds(context))));
            resumeLabel.setText("استئناف التحميل عند: " + resumeBar.getProgress() + " ثانية");
            LinearLayout.LayoutParams resumeLabelParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            resumeLabelParams.topMargin = dp(context, 8);
            bufferSection.addView(resumeLabel, resumeLabelParams);
            bufferSection.addView(resumeBar);

            final TextView stabilityLabel = panelText(context, "", 13, textPrimary, false);
            final SeekBar stabilityBar = new SeekBar(context);
            stabilityBar.setMax(20);
            stabilityBar.setProgress(Math.max(0, Math.min(20, getStabilityMillis(context) / 250)));
            stabilityLabel.setText("فترة الثبات قبل الاستئناف: " +
                    String.format(Locale.US, "%.2f", stabilityBar.getProgress() * 0.25f) + " ثانية");
            LinearLayout.LayoutParams stabilityParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            stabilityParams.topMargin = dp(context, 8);
            bufferSection.addView(stabilityLabel, stabilityParams);
            bufferSection.addView(stabilityBar);

            targetBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    int target = progress + 1;
                    targetLabel.setText("الحد الأمامي: " + (target == 0 ? "غير محدود" : target + " ثانية"));
                    if (target > 1 && resumeBar.getProgress() >= target) {
                        resumeBar.setProgress(Math.max(1, target - 3));
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });
            resumeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    resumeLabel.setText("استئناف التحميل عند: " + progress + " ثانية");
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });
            stabilityBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    stabilityLabel.setText("فترة الثبات قبل الاستئناف: " +
                            String.format(Locale.US, "%.2f", progress * 0.25f) + " ثانية");
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });

            LinearLayout advancedSection = panelSection(context, content, "خيارات إضافية", surfaceColor, textPrimary);
            CheckBox audioOnly = new CheckBox(context);
            audioOnly.setText("تشغيل صوت فقط لتقليل استهلاك البيانات");
            audioOnly.setTextColor(textPrimary);
            audioOnly.setTextSize(14);
            audioOnly.setChecked(isAudioOnly(context));
            advancedSection.addView(audioOnly);

            LinearLayout statusSection = panelSection(context, content, "حالة التشغيل", surfaceColor, textPrimary);
            TextView liveInfo = panelText(context,
                    currentVideoSummary() + "\n" + av1DecoderSummary()
                            + "\nمسار فك الفيديو: " + rendererSummary()
                            + "\n" + currentBufferSummary(context)
                            + "\nلم نعرض اسم الترميز كحقيقة إلا إذا أكده المشغل؛ راجع إحصاءات YouTube للتأكيد النهائي.",
                    12, textSecondary, false);
            statusSection.addView(liveInfo);

            Button decoderProbeButton = new Button(context);
            decoderProbeButton.setText("اختبار فك إطار AV1 باستخدام dav1d");
            decoderProbeButton.setOnClickListener(view -> IbrahimAv1DecoderProbe.run(context));
            statusSection.addView(decoderProbeButton);

            Button diagnosticButton = new Button(context);
            diagnosticButton.setText("نسخ تقرير التشخيص");
            diagnosticButton.setOnClickListener(view -> runDiagnostic(context));
            statusSection.addView(diagnosticButton);

            LinearLayout actions = new LinearLayout(context);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            Button closeButton = new Button(context);
            closeButton.setText("إغلاق");
            Button saveButton = new Button(context);
            saveButton.setText("حفظ الإعدادات");
            saveButton.setTextColor(Color.WHITE);
            saveButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent));
            LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            actionParams.setMarginStart(dp(context, 8));
            actions.addView(closeButton);
            actions.addView(saveButton, actionParams);
            root.addView(actions);

            Dialog dialog = new Dialog(context);
            dialog.setContentView(root);
            dialog.setCancelable(true);
            dialog.setCanceledOnTouchOutside(true);
            closeButton.setOnClickListener(view -> dialog.dismiss());
            saveButton.setOnClickListener(view -> {
                int checkedId = codecGroup.getCheckedRadioButtonId();
                int mode = PREFER_AV1;
                for (int i = 0; i < codecGroup.getChildCount(); i++) {
                    RadioButton option = (RadioButton) codecGroup.getChildAt(i);
                    if (option.getId() == checkedId) {
                        mode = (int) option.getTag();
                        break;
                    }
                }
                int target = targetBar.getProgress();
                int resume = target > 0
                        ? Math.min(resumeBar.getProgress(), Math.max(0, target - 1))
                        : resumeBar.getProgress();
                int stabilityMs = stabilityBar.getProgress() * 250;
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putInt(MODE_KEY, mode)
                        .putBoolean(AUDIO_ONLY_KEY, audioOnly.isChecked())
                        .putBoolean(BUFFER_ENABLED_KEY, bufferEnabled.isChecked())
                        .putInt(BUFFER_TARGET_KEY, target)
                        .putInt(BUFFER_RESUME_KEY, resume)
                        .putInt(BUFFER_STABILITY_KEY, stabilityMs)
                        .apply();
                bufferThrottled = false;
                bufferResumeCandidateSinceMs = -1L;
                dialog.dismiss();
            });

            dialog.show();
            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawableResource(android.R.color.transparent);
                window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                WindowManager.LayoutParams attributes = window.getAttributes();
                attributes.gravity = Gravity.BOTTOM;
                attributes.width = WindowManager.LayoutParams.MATCH_PARENT;
                attributes.height = Math.min(context.getResources().getDisplayMetrics().heightPixels * 3 / 4,
                        dp(context, 720));
                attributes.dimAmount = 0.42f;
                window.setAttributes(attributes);
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Ibrahim panel failed", ex);
        }
    }

    /**
     * Collects diagnostics only after an explicit user tap. No background polling or
     * periodic codec scans are performed.
     */
    private static void runDiagnostic(Context context) {
        final AlertDialog progress = new AlertDialog.Builder(context)
                .setTitle("تشخيص الفيديو")
                .setMessage("جاري فحص الجهاز ومعلومات التشغيل...")
                .setCancelable(false)
                .create();
        progress.show();
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            String report = buildDiagnosticReport(context);
            progress.dismiss();

            TextView reportView = new TextView(context);
            int pad = (int) (16 * context.getResources().getDisplayMetrics().density);
            reportView.setPadding(pad, pad, pad, pad);
            reportView.setTextIsSelectable(true);
            reportView.setText(report);

            ScrollView scroll = new ScrollView(context);
            scroll.addView(reportView);
            new AlertDialog.Builder(context)
                    .setTitle("تقرير تشخيص الفيديو")
                    .setView(scroll)
                    .setPositiveButton("نسخ التقرير", (dialog, which) -> {
                        ClipboardManager clipboard = (ClipboardManager)
                                context.getSystemService(Context.CLIPBOARD_SERVICE);
                        if (clipboard != null) {
                            clipboard.setPrimaryClip(ClipData.newPlainText("Ibrahim video diagnostics", report));
                            Utils.showToastShort("تم نسخ التقرير");
                        }
                    })
                    .setNegativeButton("إغلاق", null)
                    .show();
        }, 1800L);
    }

    private static String buildDiagnosticReport(Context context) {
        StringBuilder out = new StringBuilder(4096);
        out.append("IBRAHIM VIDEO DIAGNOSTIC v1\\n");
        out.append("Collected: ").append(new java.util.Date()).append("\\n");
        out.append("\\n[APP]\\n");
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            out.append("package=").append(context.getPackageName()).append("\\n");
            out.append("versionName=").append(info.versionName).append("\\n");
            if (Build.VERSION.SDK_INT >= 28) out.append("versionCode=").append(info.getLongVersionCode()).append("\\n");
            else out.append("versionCode=").append(info.versionCode).append("\\n");
        } catch (Exception ex) {
            out.append("packageInfoError=").append(ex.getClass().getSimpleName()).append("\\n");
        }

        out.append("\\n[DEVICE]\\n")
                .append("manufacturer=").append(Build.MANUFACTURER).append("\\n")
                .append("model=").append(Build.MODEL).append("\\n")
                .append("device=").append(Build.DEVICE).append("\\n")
                .append("product=").append(Build.PRODUCT).append("\\n")
                .append("hardware=").append(Build.HARDWARE).append("\\n")
                .append("board=").append(Build.BOARD).append("\\n")
                .append("socModel=").append(Build.VERSION.SDK_INT >= 31 ? Build.SOC_MODEL : "API<31").append("\\n")
                .append("android=").append(Build.VERSION.RELEASE).append("\\n")
                .append("sdk=").append(Build.VERSION.SDK_INT).append("\\n")
                .append("supportedAbis=").append(java.util.Arrays.toString(Build.SUPPORTED_ABIS)).append("\\n");

        out.append("\\n[CURRENT VIDEO]\\n")
                .append(currentVideoSummary()).append("\\n")
                .append("spoofClient=").append(StreamingDataRequest.getLastSpoofedClientName()).append("\\n")
                .append("adaptiveFormatPolicy=").append(getAdaptiveFormatDiagnostics()).append("\\n")\n                .append("streamResponseFormats=\\n")
                .append(StreamingDataRequest.getLastStreamFormatsSummary()).append("\\n");

        out.append("\\n[EMBEDDED APP AV1 DECODER]\\n")
                .append(av1DecoderSummary()).append("\\n")
                .append("AV1 playback uses the APK-bundled dav1d JNI library, not Android MediaCodec.\\n");
        out.append("\\n[SYSTEM MEDIA CODECS - INFO ONLY; NOT USED BY EMBEDDED AV1]\\n");
        try {
            MediaCodecInfo[] codecs = new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos();
            int found = 0;
            for (MediaCodecInfo codec : codecs) {
                if (codec.isEncoder()) continue;
                for (String type : codec.getSupportedTypes()) {
                    String mime = type.toLowerCase(Locale.ROOT);
                    if (!mime.startsWith("video/")) continue;
                    if (!(mime.equals("video/av01") || mime.equals("video/x-vnd.on2.vp9")
                            || mime.equals("video/avc") || mime.equals("video/hevc")
                            || mime.equals("video/x-vnd.on2.vp8"))) continue;
                    found++;
                    out.append(codec.getName()).append(" | ").append(mime);
                    if (Build.VERSION.SDK_INT >= 29) {
                        out.append(" | ").append(codec.isHardwareAccelerated() ? "HW" : "SW")
                                .append(" | vendor=").append(codec.isVendor());
                    }
                    try {
                        MediaCodecInfo.CodecCapabilities caps = codec.getCapabilitiesForType(type);
                        MediaCodecInfo.VideoCapabilities video = caps.getVideoCapabilities();
                        if (video != null) {
                            out.append(" | 480p30=").append(video.areSizeAndRateSupported(854, 480, 30))
                                    .append(" | 720p30=").append(video.areSizeAndRateSupported(1280, 720, 30))
                                    .append(" | 720p60=").append(video.areSizeAndRateSupported(1280, 720, 60))
                                    .append(" | 1080p30=").append(video.areSizeAndRateSupported(1920, 1080, 30));
                        }
                    } catch (Exception capError) {
                        out.append(" | capabilityError=").append(capError.getClass().getSimpleName());
                    }
                    out.append("\\n");
                }
            }
            out.append("videoDecoderEntries=").append(found).append("\\n");
        } catch (Exception ex) {
            out.append("codecScanError=").append(ex.getClass().getSimpleName()).append(": ")
                    .append(ex.getMessage()).append("\\n");
        }

        out.append("\\n[IMPORTANT]\\n")
                .append("Codec inventory means Android advertises a decoder; it does NOT prove a frame was decoded.\\n")
                .append("streamResponseFormats are formats offered by the last spoof response, not necessarily the selected track.\\n")
                .append("No continuous monitoring or background collection is active.\\n");
        return out.toString();
    }

    /** Reports the AV1 decoders Android advertises; this is inventory, not a decode test. */
    /** Reports the app-bundled dav1d library, not codecs provided by the phone. */
    private static String av1DecoderSummary() {
        try {
            Class<?> library = Class.forName("androidx.media3.decoder.av1.Dav1dLibrary");
            Method available = library.getMethod("a");
            boolean loaded = Boolean.TRUE.equals(available.invoke(null));
            Class.forName("androidx.media3.decoder.av1.Dav1dDecoder");
            Class.forName("androidx.media3.decoder.av1.Libdav1dVideoRenderer");
            return "مفكك dav1d المدمج داخل التطبيق: "
                    + (loaded ? "متاح ومحمّل" : "غير متاح")
                    + " | Decoder وRenderer موجودان داخل APK"
                    + " | renderer=" + lastRendererState;
        } catch (Throwable ex) {
            return "فحص مفكك dav1d المدمج فشل: " + ex.getClass().getSimpleName()
                    + ": " + String.valueOf(ex.getMessage());
        }
    }

    private static String rendererSummary() {
        if ("DAV1D".equals(lastRendererState)) return "AV1 / dav1d نشط";
        if ("MEDIA_CODEC".equals(lastRendererState)) return "Android MediaCodec (نوع الترميز غير متاح هنا)";
        return "غير معروف بعد";
    }

    private static String currentBufferSummary(Context context) {
        if (lastBufferedUs < 0L) return "البفر الأمامي: غير متاح بعد";
        double seconds = lastBufferedUs / 1_000_000.0;
        String state = !isBufferEnabled(context) ? "التحكم متوقف"
                : (bufferThrottled ? "تم إيقاف التحميل عند الحد" : "التحميل مسموح");
        return "البفر الأمامي: " + String.format(Locale.US, "%.2f", seconds) + " ثانية | " + state;
    }

    private static String currentVideoSummary() {
        try {
            VideoInformation.VideoQualityInterface quality = VideoInformation.getCurrentQuality();
            if (quality == null) return "الجودة الحالية: غير متاحة";
            return "الجودة الحالية: " + quality.patch_getQualityName()
                    + " (" + quality.patch_getResolution() + "p)";
        } catch (Exception ignored) {
            return "معلومات الجودة الحالية: غير متاحة";
        }
    }

    /** Called by YouTube's renderer splice when its active renderer changes. */
    public static void setRendererState(String state) {
        if (state != null) lastRendererState = state;
    }


    /**
     * Native equivalent of V14's AV1 preference layer.
     * The list is intercepted before YouTube builds its adaptive video tracks.
     * Prefer mode keeps compatible fallbacks and orders AV1 first at each resolution.
     * Strict mode removes competing video formats but never removes audio formats.
     */
    public static List<VideoFormat.FormatInterface> prioritizeAdaptiveFormats(
            String videoId, List<VideoFormat.FormatInterface> adaptiveFormats) {
        Context context = getContext();
        if (adaptiveFormats == null || adaptiveFormats.isEmpty() || context == null
                || isAudioOnly(context) || getMode(context) == DEFAULT) {
            return adaptiveFormats;
        }

        final boolean strict = getMode(context) == FORCE_AV1_ONLY;
        final boolean av1DecoderAvailable = isDav1dAvailable();
        final ArrayList<VideoFormat.FormatInterface> result = new ArrayList<>(adaptiveFormats);
        int av1Count = 0, vp9Count = 0, avcCount = 0, otherVideoCount = 0, audioCount = 0;
        for (VideoFormat.FormatInterface format : adaptiveFormats) {
            String mime = format == null ? "" : format.patch_getMimeType();
            String normalized = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
            if (!normalized.startsWith("video/")) {
                audioCount++;
            } else if (normalized.contains("av01")) {
                av1Count++;
            } else if (normalized.contains("vp9") || normalized.contains("vp09")) {
                vp9Count++;
            } else if (normalized.contains("avc") || normalized.contains("h264")) {
                avcCount++;
            } else {
                otherVideoCount++;
            }
        }

        if (strict) {
            result.removeIf(format -> {
                if (format == null) return true;
                String mime = format.patch_getMimeType();
                String normalized = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
                return normalized.startsWith("video/") && !normalized.contains("av01");
            });
            lastCodecDecision = av1DecoderAvailable
                    ? "STRICT_AV1: المنافسون محجوبون؛ dav1d متاح"
                    : "STRICT_AV1: المنافسون محجوبون؛ dav1d غير متاح وقد يتوقف التشغيل";
        } else {
            // Sort only video entries, then put them back into the same video slots.
            // This keeps audio positions and order untouched and avoids a mixed-type comparator.
            ArrayList<VideoFormat.FormatInterface> videoFormats = new ArrayList<>();
            for (VideoFormat.FormatInterface format : result) {
                String mime = format == null ? "" : format.patch_getMimeType();
                if (mime != null && mime.toLowerCase(Locale.ROOT).startsWith("video/")) videoFormats.add(format);
            }
            Collections.sort(videoFormats, new Comparator<VideoFormat.FormatInterface>() {
                @Override public int compare(VideoFormat.FormatInterface left, VideoFormat.FormatInterface right) {
                    int height = Integer.compare(right.patch_getHeight(), left.patch_getHeight());
                    if (height != 0) return height;
                    return Integer.compare(codecRank(left.patch_getMimeType()), codecRank(right.patch_getMimeType()));
                }
            });
            int videoIndex = 0;
            for (int i = 0; i < result.size(); i++) {
                VideoFormat.FormatInterface format = result.get(i);
                String mime = format == null ? "" : format.patch_getMimeType();
                if (mime != null && mime.toLowerCase(Locale.ROOT).startsWith("video/")) {
                    result.set(i, videoFormats.get(videoIndex++));
                }
            }
            lastCodecDecision = av1DecoderAvailable
                    ? "PREFER_AV1: AV1 أولًا داخل كل دقة مع إبقاء البدائل"
                    : "PREFER_AV1: dav1d غير متاح؛ ترتيب آمن دون فرض AV1";
        }

        StringBuilder summary = new StringBuilder();
        summary.append("videoId=").append(videoId == null ? "" : videoId)
                .append(" | AV1=").append(av1Count)
                .append(" | VP9=").append(vp9Count)
                .append(" | AVC=").append(avcCount)
                .append(" | otherVideo=").append(otherVideoCount)
                .append(" | audio=").append(audioCount)
                .append(" | output=").append(result.size());
        lastAdaptiveFormatSummary = summary.toString();
        Logger.printDebug(() -> "Ibrahim adaptive format policy: " + lastCodecDecision + " | " + lastAdaptiveFormatSummary);
        return result;
    }

    private static int codecRank(String mime) {
        if (mime == null) return 4;
        String value = mime.toLowerCase(Locale.ROOT);
        if (value.contains("av01")) return 0;
        if (value.contains("vp9") || value.contains("vp09")) return 1;
        if (value.contains("avc") || value.contains("h264")) return 2;
        return 3;
    }

    public static String getAdaptiveFormatDiagnostics() {
        return lastCodecDecision + "\\n" + lastAdaptiveFormatSummary;
    }

    /** Hook: controls whether YouTube may use VP9. */
    public static boolean allowVP9() {
        Context context = getContext();
        // Prefer AV1 must keep all normal fallback codecs available. Only the
        // explicit strict mode may reject VP9.
        return context == null || getMode(context) != FORCE_AV1_ONLY;
    }

    /**
     * Hook: filters video MIME types in Force AV1 only mode.
     * Audio codecs are deliberately left untouched.
     */
    public static boolean allowCodec(String mimeType) {
        Context context = getContext();
        if (context == null) return true;
        if (isAudioOnly(context)) {
            return mimeType == null || !mimeType.toLowerCase(java.util.Locale.ROOT).startsWith("video/");
        }
        if (getMode(context) != FORCE_AV1_ONLY) return true;
        if (mimeType == null || !mimeType.toLowerCase(java.util.Locale.ROOT).startsWith("video/")) {
            return true;
        }
        // Strict mode is strict even when dav1d is unavailable: do not silently
        // fall back to AVC/VP9. The panel reports decoder availability separately.
        return mimeType.toLowerCase(java.util.Locale.ROOT).contains("av01");
    }

    /**
     * Load-control hook with hysteresis: stop requesting more media at Target,
     * and resume only after buffered duration falls to Resume.
     */
    public static long applyBufferPolicy(long bufferedUs) {
        String activeVideoId = VideoInformation.getStartingOrPlayingVideoId();
        if (activeVideoId != null && !activeVideoId.isEmpty() && !activeVideoId.equals(bufferVideoId)) {
            // A new video must not inherit the previous video's throttle state.
            bufferVideoId = activeVideoId;
            bufferThrottled = false;
            bufferResumeCandidateSinceMs = -1L;
            lastBufferedUs = -1L;
        }
        lastBufferedUs = bufferedUs;
        Context context = getContext();
        if (context == null || !isBufferEnabled(context)) {
            bufferThrottled = false;
            bufferResumeCandidateSinceMs = -1L;
            return bufferedUs;
        }

        int targetSeconds = Math.max(0, Math.min(120, getTargetSeconds(context)));
        if (targetSeconds == 0) {
            bufferThrottled = false;
            bufferResumeCandidateSinceMs = -1L;
            return bufferedUs;
        }
        int resumeSeconds = Math.max(0, Math.min(Math.min(60, targetSeconds - 1), getResumeSeconds(context)));
        long targetUs = targetSeconds * 1_000_000L;
        long resumeUs = resumeSeconds * 1_000_000L;
        if (bufferThrottled) {
            if (bufferedUs <= resumeUs) {
                long now = SystemClock.elapsedRealtime();
                if (bufferResumeCandidateSinceMs < 0L) {
                    bufferResumeCandidateSinceMs = now;
                }
                if (now - bufferResumeCandidateSinceMs >= Math.max(0, getStabilityMillis(context))) {
                    bufferThrottled = false;
                    bufferResumeCandidateSinceMs = -1L;
                }
            } else {
                // The buffer rose again; restart the stability window on the next low-water mark.
                bufferResumeCandidateSinceMs = -1L;
            }
        } else if (bufferedUs >= targetUs) {
            bufferThrottled = true;
            bufferResumeCandidateSinceMs = -1L;
        }

        // The patched load-control decision sees a saturated buffer while throttled.
        return bufferThrottled ? Math.max(bufferedUs, targetUs + 120_000_000L) : bufferedUs;
    }

    public static boolean isBufferThrottled() {
        return bufferThrottled;
    }
}
