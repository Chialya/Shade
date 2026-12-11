package amirz.shade

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.MenuItem
import androidx.preference.ListPreference
import androidx.preference.Preference
import com.google.android.material.color.DynamicColors
import com.android.launcher3.BuildConfig
import com.android.launcher3.R
import com.android.launcher3.settings.GearPreference
import com.android.launcher3.settings.PermissionGuideFragment
import com.android.launcher3.settings.SettingsActivity
import amirz.shade.ShadeFont.KEY_FONT
import amirz.shade.customization.IconShapeOverride
import amirz.shade.customization.IconShapeOverride.KEY_ICON_SHAPE
import amirz.shade.customization.ShadeStyle
import amirz.shade.services.GlobalActionService

class ShadeSettings : SettingsActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        ShadeFont.override(this)
        ShadeStyle.override(this)
        applyMaterialColors()
        super.onCreate(savedInstanceState)
        supportActionBar!!.setDisplayHomeAsUpEnabled(true)
        styleBackButton()
    }

    /** Material 3 colours from the Android system palette, like the system settings. */
    private fun applyMaterialColors() {
        DynamicColors.applyToActivityIfAvailable(this)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            onBackPressedDispatcher.onBackPressed()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    @Suppress("unused")
    class ShadeSettingsFragment : SettingsActivity.LauncherSettingsFragment() {

        override fun onResume() {
            super.onResume()
            // The service can be switched on or off in the system settings while we are away.
            val gestures = findPreference<Preference>(KEY_GESTURES) ?: return
            val on = PermissionGuideFragment.isAccessibilityServiceEnabled(
                requireContext(), gestureService())
            if (on) {
                gestures.setSummary(R.string.notification_dots_desc_on)
            } else {
                gestures.summary = PermissionGuideFragment.missingPermissionSummary(requireContext())
            }
            gestures.extras.putString(PermissionGuideFragment.ARG_TYPE,
                PermissionGuideFragment.TYPE_GESTURES)
            gestures.extras.putString(PermissionGuideFragment.ARG_SERVICE,
                gestureService().flattenToString())
        }

        private fun gestureService(): ComponentName =
            ComponentName(requireContext(), GlobalActionService::class.java)

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            super.onCreatePreferences(savedInstanceState, rootKey)
            val context = requireActivity()

            val iconShapeOverride = findPreference<Preference>(KEY_ICON_SHAPE)
            if (iconShapeOverride != null) {
                IconShapeOverride.handlePreferenceUi(iconShapeOverride as ListPreference)
            }

            val restart = Preference.OnPreferenceChangeListener { _, _ ->
                startActivity(requireActivity().intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    ActivityOptions.makeCustomAnimation(
                        context, R.anim.fade_in, R.anim.fade_out).toBundle())
                true
            }
            findPreference<Preference>(KEY_FONT)!!.onPreferenceChangeListener = restart

            val gestures = findPreference<Preference>(KEY_GESTURES)
            if (gestures is GearPreference) {
                initGearPreference(gestures)
                gestures.setOnInfoClickListener {
                    val args = Bundle()
                    args.putString(PermissionGuideFragment.ARG_TYPE,
                        PermissionGuideFragment.TYPE_GESTURES_INFO)
                    (requireActivity() as SettingsActivity).startFragment(
                        PermissionGuideFragment::class.java.name, args, gestures.title)
                }
            }

            // About
            var versionName: String? = BuildConfig.VERSION_NAME
            val pm = context.packageManager
            try {
                versionName = pm.getPackageInfo(BuildConfig.APPLICATION_ID, 0).versionName
            } catch (e: PackageManager.NameNotFoundException) {
                e.printStackTrace()
            }
            val version = findPreference<Preference>(KEY_APP_VERSION)!!
            version.summary = context.getString(R.string.about_app_version_value,
                versionName, BuildConfig.BUILD_TYPE)
            val intentData = Uri.parse("package:" + BuildConfig.APPLICATION_ID)
            version.intent = version.intent!!.setData(intentData)
        }

        private companion object {
            const val KEY_APP_VERSION = "pref_app_version"
            const val KEY_GESTURES = "pref_gestures"
        }
    }
}
