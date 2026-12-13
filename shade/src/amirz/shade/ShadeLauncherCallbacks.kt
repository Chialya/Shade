package amirz.shade

import android.app.SearchManager
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.LauncherCallbacks
import com.android.launcher3.LauncherState.Companion.ALL_APPS
import com.android.launcher3.Utilities
import com.android.launcher3.allapps.PersonalWorkSlidingTabStrip.Companion.KEY_SHOWED_PEEK_WORK_TAB
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.settings.SettingsActivity.Companion.GRID_OPTIONS_PREFERENCE_KEY
import com.android.searchlauncher.SmartspaceQsbWidget.Companion.KEY_SMARTSPACE
import amirz.shade.ShadeFont.DEFAULT_FONT
import amirz.shade.ShadeFont.KEY_FONT
import amirz.shade.animations.TransitionManager
import amirz.shade.animations.TransitionManager.Companion.KEY_FADING_TRANSITION
import amirz.shade.hidden.HiddenAppsDrawerState
import amirz.shade.search.AllAppsQsb
import amirz.shade.sleep.WorkspaceSleepListener
import amirz.unread.UnreadSession
import java.io.FileDescriptor
import java.io.PrintWriter

class ShadeLauncherCallbacks internal constructor(private val mLauncher: ShadeLauncher) :
    LauncherCallbacks, SharedPreferences.OnSharedPreferenceChangeListener {

    private val mHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = Utilities.getPrefs(mLauncher)
        setDefaultValues(prefs)
        prefs.registerOnSharedPreferenceChangeListener(this)
        UnreadSession.getInstance(mLauncher).onCreate()
        WorkspaceSleepListener.override(mLauncher)
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        if (KEY_FADING_TRANSITION == key) {
            val transitions = mLauncher.appTransitionManager as TransitionManager
            transitions.applyWindowPreference(mLauncher)
        } else if (KEY_FONT == key) {
            mLauncher.recreate()
        } else if (KEY_SMARTSPACE == key || KEY_IDP_GRID_NAME == key) {
            mLauncher.kill()
        }
    }

    private fun setDefaultValues(prefs: SharedPreferences) {
        prefs.edit().putBoolean(KEY_SMARTSPACE, prefs.getBoolean(KEY_SMARTSPACE, true))
            .putString(KEY_FONT, prefs.getString(KEY_FONT, DEFAULT_FONT))
            .putString(KEY_IDP_GRID_NAME, prefs.getString(KEY_IDP_GRID_NAME, null))
            .putBoolean(GRID_OPTIONS_PREFERENCE_KEY, true)
            .apply()

        // Removes the permanent bounce when there is a work profile but no work apps.
        if (UserManagerCompat.getInstance(mLauncher).hasWorkProfile() && !hasWorkApp()) {
            prefs.edit().putBoolean(KEY_SHOWED_PEEK_WORK_TAB, true).apply()
        }
    }

    private fun hasWorkApp(): Boolean {
        val store = mLauncher.appsView.appsStore
        val myUser = Process.myUserHandle()
        for (info in store.apps) {
            if (info.user != myUser) {
                return true
            }
        }
        return false
    }

    override fun onResume() {
        UnreadSession.getInstance(mLauncher).onResume(mLauncher)
        if (!mLauncher.appsView.apps.hasFilter()) {
            HiddenAppsDrawerState.getInstance(mLauncher).isRevealed = false
        }
    }

    override fun onStart() {
        val transitions = mLauncher.appTransitionManager as TransitionManager
        transitions.applyWindowPreference(mLauncher)
    }

    override fun onStop() {}

    override fun onPause() {
        UnreadSession.getInstance(mLauncher).onPause(mLauncher)
    }

    override fun onDestroy() {
        Utilities.getPrefs(mLauncher).unregisterOnSharedPreferenceChangeListener(this)
        UnreadSession.getInstance(mLauncher).onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle?) {}

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {}

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>?,
        grantResults: IntArray?
    ) {}

    override fun onAttachedToWindow() {}

    override fun onDetachedFromWindow() {}

    override fun dump(prefix: String?, fd: FileDescriptor?, w: PrintWriter?, args: Array<String>?) {}

    override fun onHomeIntent(internalStateHandled: Boolean) {}

    override fun handleBackPressed(): Boolean {
        if (!mLauncher.dragController.isDragging) {
            val topView = AbstractFloatingView.getTopOpenView(mLauncher)
            if (topView != null && topView.onBackPressed()) {
                // Override base because we do not want to call onBackPressed twice.
                return true
            } else if (mLauncher.isInState(ALL_APPS)) {
                val search = mLauncher.appsView.searchUiManager as AllAppsQsb
                return search.tryClearSearch()
            }
        }
        return false
    }

    override fun onTrimMemory(level: Int) {}

    override fun onStateChanged() {}

    override fun onLauncherProviderChange() {}

    override fun startSearch(
        initialQuery: String?,
        selectInitialQuery: Boolean,
        appSearchData: Bundle?
    ): Boolean {
        val sm = mLauncher.getSystemService(SearchManager::class.java)
        if (sm == null || sm.globalSearchActivity == null) {
            val search = mLauncher.appsView.searchView as AllAppsQsb
            search.requestSearch()
            mHandler.post { mLauncher.stateManager.goToState(ALL_APPS, true) }
            return true
        }
        return false
    }

    private companion object {
        const val KEY_IDP_GRID_NAME = "idp_grid_name"
    }
}
