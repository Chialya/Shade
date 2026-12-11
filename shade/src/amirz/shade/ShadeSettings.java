package amirz.shade;

import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.MenuItem;

import androidx.preference.ListPreference;

import com.google.android.material.color.DynamicColors;
import androidx.preference.Preference;

import com.android.launcher3.BuildConfig;
import com.android.launcher3.R;
import com.android.launcher3.settings.PermissionGuideFragment;
import com.android.launcher3.settings.SettingsActivity;
import com.android.launcher3.settings.WarningPreference;

import amirz.shade.customization.ShadeStyle;
import amirz.shade.services.GlobalActionService;
import amirz.shade.customization.IconShapeOverride;

import static amirz.shade.ShadeFont.KEY_FONT;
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
            WarningPreference gestures = findPreference(KEY_GESTURES);
            if (gestures == null) {
                return;
            }
            boolean on = PermissionGuideFragment.isAccessibilityServiceEnabled(
                    requireContext(), gestureService());
            gestures.setWarningVisible(!on);
            if (on) {
                gestures.setSummary(R.string.gestures_on);
                gestures.setFragment(null);
            } else {
                gestures.setSummary(
                        PermissionGuideFragment.missingPermissionSummary(requireContext()));
                gestures.setFragment(PermissionGuideFragment.class.getName());
                gestures.getExtras().putString(PermissionGuideFragment.ARG_TYPE,
                        PermissionGuideFragment.TYPE_GESTURES);
                gestures.getExtras().putString(PermissionGuideFragment.ARG_SERVICE,
                        gestureService().flattenToString());
            }
        }

        private ComponentName gestureService() {
            return new ComponentName(requireContext(), GlobalActionService.class);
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
                // While the service is on, open the system page directly; otherwise the
                // preference's fragment (the guide) is shown.
                gestures.setOnPreferenceClickListener(p -> {
                    if (p.getFragment() != null) {
                        return false;
                    }
                    PermissionGuideFragment.openAccessibilitySettings(
                            requireContext(), gestureService().flattenToString());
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
