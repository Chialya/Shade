package amirz.shade;

import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.MenuItem;

import androidx.preference.ListPreference;

import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.DynamicColorsOptions;
import androidx.preference.Preference;

import com.android.launcher3.BuildConfig;
import com.android.launcher3.R;
import com.android.launcher3.Utilities;
import com.android.launcher3.settings.SettingsActivity;

import amirz.shade.customization.ShadeStyle;
import amirz.shade.customization.IconShapeOverride;

import static amirz.shade.ShadeFont.KEY_FONT;
import static amirz.shade.customization.ShadeStyle.KEY_THEME;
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

    /**
     * Material 3 colours: the Pixel style (no Shade theme chosen) follows the wallpaper like the
     * system settings, a chosen Shade theme generates the palette from its accent colour.
     */
    private void applyMaterialColors() {
        DynamicColorsOptions.Builder options = new DynamicColorsOptions.Builder();
        String theme = Utilities.getPrefs(this).getString(KEY_THEME, "");
        if (!theme.isEmpty()) {
            TypedValue accent = new TypedValue();
            if (getTheme().resolveAttribute(R.attr.shadeColorAccent, accent, true)) {
                options.setContentBasedSource(accent.data);
            }
        }
        DynamicColors.applyToActivityIfAvailable(this, options.build());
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

            findPreference(KEY_THEME).setOnPreferenceChangeListener(restart);
            findPreference(KEY_FONT).setOnPreferenceChangeListener(restart);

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
