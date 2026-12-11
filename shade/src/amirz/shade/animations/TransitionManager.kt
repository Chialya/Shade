package amirz.shade.animations

import android.app.ActivityOptions
import android.content.Context
import android.view.View
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAppTransitionManager
import com.android.launcher3.R
import com.android.launcher3.Utilities

@Suppress("unused", "UNUSED_PARAMETER")
class TransitionManager(context: Context) : LauncherAppTransitionManager() {
    private var mDefaultAnimations = -1

    override fun getActivityLaunchOptions(launcher: Launcher, v: View?): ActivityOptions =
        if (isOverrideEnabled(launcher)) {
            ActivityOptions.makeCustomAnimation(launcher, R.anim.enter_app, R.anim.exit_launcher)
        } else {
            super.getActivityLaunchOptions(launcher, v)
        }

    fun applyWindowPreference(launcher: Launcher) {
        val window = launcher.window
        val attributes = window.attributes
        if (mDefaultAnimations == -1) {
            // Save the default in case we need to restore it later.
            mDefaultAnimations = attributes.windowAnimations
        }
        attributes.windowAnimations =
            if (isOverrideEnabled(launcher)) R.style.ShadeAnimations else mDefaultAnimations
        window.attributes = attributes
    }

    private fun isOverrideEnabled(context: Context): Boolean =
        Utilities.getPrefs(context).getBoolean(KEY_FADING_TRANSITION, true)

    companion object {
        const val KEY_FADING_TRANSITION = "pref_transition"
    }
}
