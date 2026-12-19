/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * Original hard forked code:
 * https://github.com/ReVanced/revanced-patches/commit/724e6d61b2ecd868c1a9a37d465a688e83a74799
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.youtube.settings.preference;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.preference.PreferenceScreen;
import android.widget.Toolbar;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.patches.GmsCoreSupportPatch;
import app.morphe.extension.shared.settings.IbrahimAccessGate;
import app.morphe.extension.shared.settings.SharedSettings;
import app.morphe.extension.shared.settings.SharedYouTubeSettings;
import app.morphe.extension.shared.settings.preference.NewSettingsIndicator;
import app.morphe.extension.shared.settings.preference.ToolbarPreferenceFragment;
import app.morphe.extension.shared.settings.search.BaseSearchViewController;
import app.morphe.extension.youtube.patches.HideStatusBarPatch;
import app.morphe.extension.youtube.settings.Settings;
import app.morphe.extension.youtube.settings.YouTubeActivityHook;
import app.morphe.extension.youtube.settings.preference.captions.CaptionAppearancePreference;
import app.morphe.extension.youtube.settings.search.YouTubeSearchViewController;

/**
 * Preference fragment for Morphe settings.
 */
@SuppressWarnings("deprecation")
public class YouTubePreferenceFragment extends ToolbarPreferenceFragment {
    @Override
    protected String prepareImportedSettings(String replacementSettings) {
        return CaptionAppearancePreference.prepareAppearanceBackup(replacementSettings,
                Settings.CAPTION_STYLE.get(), Settings.BILINGUAL_CAPTION_STYLE.get());
    }

    /**
     * The main PreferenceScreen used to display the current set of preferences.
     */
    private PreferenceScreen preferenceScreen;
    private boolean settingsContentInitialized;

    /**
     * Initializes the preference fragment.
     */
    @Override
    protected void initialize() {
        Activity activity = getActivity();
        if (IbrahimAccessGate.isAdvancedSettingsUnlocked()) {
            initializeSettingsContent();
            return;
        }
        if (activity == null) return;

        // ToolbarPreferenceFragment expects a non-null root while its superclass is created.
        if (getPreferenceScreen() == null) {
            PreferenceScreen placeholder = getPreferenceManager().createPreferenceScreen(activity);
            placeholder.setKey("morphe_settings_root_screen_sort_by_key");
            setPreferenceScreen(placeholder);
        }

        IbrahimAccessGate.requestAccess(
                activity,
                "إعدادات إبراهيم",
                IbrahimAccessGate.PASSWORD,
                () -> {
                    IbrahimAccessGate.setAdvancedSettingsUnlocked(true);
                    initializeSettingsContent();
                    initializeSearchIfUnlocked();
                },
                activity::finish
        );
    }

    private void initializeSettingsContent() {
        if (settingsContentInitialized) return;
        super.initialize();
        settingsContentInitialized = true;

        try {
            preferenceScreen = getPreferenceScreen();
            sortPreferenceGroups(preferenceScreen);
            setPreferenceScreenToolbar(preferenceScreen);

            // Root installs apply branding while patching and cannot change it at runtime.
            if (GmsCoreSupportPatch.isPackageNameOriginal()) {
                removePreferences(
                        SharedYouTubeSettings.CUSTOM_BRANDING_ICON.key,
                        SharedYouTubeSettings.CUSTOM_BRANDING_NOTIFICATION_ICON.key,
                        SharedYouTubeSettings.CUSTOM_BRANDING_NAME.key);
            }

            if (SharedSettings.SETTINGS_SEARCH_BAR.get()) {
                removePreferences("morphe_about");
            }

            removePreferences(Settings.PLAYBACK_BUFFER_SIZE.key);
            addPasswordManagerPreference(getActivity());
            NewSettingsIndicator.markNewPreferences(preferenceScreen);

            Activity activity = getActivity();
            if (activity == null) return;
            Intent intent = activity.getIntent();
            String screenKey = intent.getStringExtra(YouTubeActivityHook.EXTRA_SCREEN_KEY);
            intent.removeExtra(YouTubeActivityHook.EXTRA_SCREEN_KEY);
            if (screenKey != null && findPreference(screenKey) instanceof PreferenceScreen screen) {
                performClick(screen, preferenceScreen);
                Dialog dialog = screen.getDialog();
                if (dialog != null) {
                    dialog.setOnDismissListener(d -> {
                        screen.onDismiss(d);
                        if (!activity.isFinishing()) {
                            YouTubeActivityHook.closeSettings(activity);
                        }
                    });
                }
            }
        } catch (Exception ex) {
            Logger.printException(() -> "initialize failure", ex);
        }
    }

    private void addPasswordManagerPreference(Activity activity) {
        if (activity == null || preferenceScreen == null
                || preferenceScreen.findPreference("ibrahim_password_manager") != null) {
            return;
        }

        PreferenceCategory security = new PreferenceCategory(activity);
        security.setKey("ibrahim_security_category");
        security.setTitle("أمان إبراهيم");
        preferenceScreen.addPreference(security);

        Preference passwordManager = new Preference(activity);
        passwordManager.setKey("ibrahim_password_manager");
        passwordManager.setTitle("إدارة كلمة المرور");
        passwordManager.setSummary("تغيير كلمة المرور الحالية أو تحديثها.");
        passwordManager.setOnPreferenceClickListener(preference -> {
            IbrahimAccessGate.showPasswordManager(activity);
            return true;
        });
        security.addPreference(passwordManager);
    }

    private void initializeSearchIfUnlocked() {
        if (!settingsContentInitialized || !IbrahimAccessGate.isAdvancedSettingsUnlocked()) return;
        if (YouTubeActivityHook.searchViewController != null) {
            YouTubeActivityHook.searchViewController.initializeSearchData();
        }
    }

    @Override
    public void onDestroy() {
        IbrahimAccessGate.setAdvancedSettingsUnlocked(false);
        super.onDestroy();
    }

    /**
     * Called when the fragment starts.
     */
    @Override
    public void onStart() {
        super.onStart();
        try {
            initializeSearchIfUnlocked();
        } catch (Exception ex) {
            Logger.printException(() -> "onStart failure", ex);
        }
    }

    /**
     * Sets toolbar for all nested preference screens.
     */
    @Override
    protected void customizeToolbar(Toolbar toolbar) {
        YouTubeActivityHook.setToolbarLayoutParams(toolbar);
    }

    /**
     * Perform actions after toolbar setup.
     */
    @Override
    protected void onPostToolbarSetup(Toolbar toolbar, Dialog preferenceScreenDialog) {
        HideStatusBarPatch.hideStatusBar(preferenceScreenDialog);

        if (YouTubeActivityHook.searchViewController != null
                && YouTubeActivityHook.searchViewController.isSearchActive()) {
            toolbar.post(() -> YouTubeActivityHook.searchViewController.closeSearch());
        }
    }

    @Override
    protected BaseSearchViewController createSubPageSearchController(
            Activity activity, Toolbar toolbar, PreferenceScreen subPage) {
        return new YouTubeSearchViewController(activity, toolbar, subPage, this);
    }

    /**
     * Returns the preference screen for external access by SearchViewController.
     */
    public PreferenceScreen getPreferenceScreenForSearch() {
        return preferenceScreen;
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == CustomSeekbarThumbPreference.PICK_THUMB_REQUEST_CODE) {
            CustomSeekbarThumbPreference.handleActivityResult(getContext(), resultCode, data);
        }
    }
}
