package amirz.shade;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.MenuItem;
import android.view.accessibility.AccessibilityManager;

import androidx.preference.ListPreference;

import com.google.android.material.color.DynamicColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.preference.Preference;

import com.android.launcher3.BuildConfig;
import com.android.launcher3.R;
import com.android.launcher3.settings.SettingsActivity;

import amirz.shade.customization.ShadeStyle;
import amirz.shade.services.GlobalActionService;
import amirz.shade.customization.IconShapeOverride;

import static amirz.shade.ShadeFont.KEY_FONT;
import static com.android.launcher3.settings.SettingsActivity.EXTRA_FRAGMENT_ARG_KEY;
import static com.android.launcher3.settings.SettingsActivity.EXTRA_SHOW_FRAGMENT_ARGS;
import static amirz.shade.customization.IconShapeOverride.KEY_ICON_SHAPE;

public class ShadeSettings extends SettingsActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ShadeFont.override(this);
        ShadeStyle.override(this);
        applyMaterialColors();
        super.onCreate(savedInstanceState);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
    }

    /** Material 3 colours from the Android system palette, like the system settings. */
    private void applyMaterialColors() {
        DynamicColors.applyToActivityIfAvailable(this);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            getOnBackPressedDispatcher().onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @SuppressWarnings("unused")
    public static class ShadeSettingsFragment extends SettingsActivity.LauncherSettingsFragment {

        private static final String KEY_APP_VERSION = "pref_app_version";
        private static final String KEY_GESTURES = "pref_gestures";

        @Override
        public void onResume() {
            super.onResume();
            // The service can be switched on or off in the system settings while we are away.
            Preference gestures = findPreference(KEY_GESTURES);
            if (gestures != null) {
                gestures.setSummary(isGestureServiceEnabled()
                        ? R.string.gestures_on : R.string.gestures_off);
            }
        }

        /** Official check via AccessibilityManager whether Shade's service is switched on. */
        private boolean isGestureServiceEnabled() {
            AccessibilityManager am =
                    requireContext().getSystemService(AccessibilityManager.class);
            if (am == null) {
                return false;
            }
            ComponentName cn = new ComponentName(requireContext(), GlobalActionService.class);
            for (AccessibilityServiceInfo info : am.getEnabledAccessibilityServiceList(
                    AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
                if (cn.equals(new ComponentName(info.getResolveInfo().serviceInfo.packageName,
                        info.getResolveInfo().serviceInfo.name))) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Opens the system accessibility settings (public action). The extra asks the Settings
         * app to highlight Shade's service, like the notification-dots link does.
         */
        private void openGestureSettings() {
            String component = new ComponentName(
                    requireContext(), GlobalActionService.class).flattenToString();
            Bundle args = new Bundle();
            args.putString(EXTRA_FRAGMENT_ARG_KEY, component);
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .putExtra(EXTRA_FRAGMENT_ARG_KEY, component)
                    .putExtra(EXTRA_SHOW_FRAGMENT_ARGS, args));
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            super.onCreatePreferences(savedInstanceState, rootKey);

            final Context context = getActivity();

            Preference iconShapeOverride = findPreference(KEY_ICON_SHAPE);
            if (iconShapeOverride != null) {
                IconShapeOverride.handlePreferenceUi((ListPreference) iconShapeOverride);
            }

            Preference.OnPreferenceChangeListener restart = (pref, val) -> {
                startActivity(getActivity().getIntent()
                                .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        ActivityOptions.makeCustomAnimation(
                                context, R.anim.fade_in, R.anim.fade_out).toBundle());
                return true;
            };

            findPreference(KEY_FONT).setOnPreferenceChangeListener(restart);

            Preference gestures = findPreference(KEY_GESTURES);
            if (gestures != null) {
                gestures.setOnPreferenceClickListener(p -> {
                    if (isGestureServiceEnabled()) {
                        openGestureSettings();
                    } else {
                        new MaterialAlertDialogBuilder(requireContext())
                                .setTitle(R.string.gestures_title)
                                .setMessage(R.string.gestures_dialog_message)
                                .setNegativeButton(android.R.string.cancel, null)
                                .setPositiveButton(R.string.gestures_open_settings,
                                        (d, w) -> openGestureSettings())
                                .show();
                    }
                    return true;
                });
            }

            // About
            String versionName = BuildConfig.VERSION_NAME;
            PackageManager pm = context.getPackageManager();
            try {
                PackageInfo pi = pm.getPackageInfo(BuildConfig.APPLICATION_ID, 0);
                versionName = pi.versionName;
            } catch (PackageManager.NameNotFoundException e) {
                e.printStackTrace();
            }

            Preference version = findPreference(KEY_APP_VERSION);
            version.setSummary(context.getString(R.string.about_app_version_value,
                    versionName, BuildConfig.BUILD_TYPE));
            Uri intentData = Uri.parse("package:" + BuildConfig.APPLICATION_ID);
            version.setIntent(version.getIntent().setData(intentData));
        }
    }
}
