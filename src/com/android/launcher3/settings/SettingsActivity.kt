/*
 * Copyright (C) 2015 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.launcher3.settings

import android.content.ComponentName
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.View
import android.view.WindowInsets
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.ACTION_ACCESSIBILITY_FOCUS
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceFragmentCompat.OnPreferenceStartFragmentCallback
import androidx.preference.PreferenceFragmentCompat.OnPreferenceStartScreenCallback
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceGroup.PreferencePositionCallback
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.PreferenceScreen
import androidx.preference.PreferenceViewHolder
import androidx.recyclerview.widget.RecyclerView
import com.android.launcher3.LauncherFiles
import com.android.launcher3.R
import com.android.launcher3.SessionCommitReceiver.Companion.ADD_ICON_PREFERENCE_KEY
import com.android.launcher3.Utilities
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.graphics.GridOptionsProvider
import com.android.launcher3.states.RotationHelper.Companion.ALLOW_ROTATION_PREFERENCE_KEY
import com.android.launcher3.states.RotationHelper.Companion.getAllowRotationDefaultValue
import com.android.launcher3.uioverrides.plugins.PluginManagerWrapper
import com.android.launcher3.util.SecureSettingsObserver
import com.android.launcher3.util.SecureSettingsObserver.Companion.newNotificationSettingsObserver
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.CollapsingToolbarLayout
import com.google.android.material.transition.MaterialSharedAxis

/**
 * Settings activity for Launcher. Currently implements the following setting: Allow rotation
 */
open class SettingsActivity : AppCompatActivity(), OnPreferenceStartFragmentCallback,
    OnPreferenceStartScreenCallback, SharedPreferences.OnSharedPreferenceChangeListener {

    /** Round background behind the back arrow, always visible like in the Android settings.  */
    protected fun styleBackButton() {
        val toolbar = findViewById<Toolbar>(R.id.settings_toolbar)
        for (i in 0 until toolbar.childCount) {
            val child = toolbar.getChildAt(i)
            if (child is ImageButton && child.drawable != null
                && child.drawable === toolbar.navigationIcon
            ) {
                child.setBackgroundResource(R.drawable.settings_back_background)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Draw behind the system bars with icon colours matching light/dark mode.
        enableEdgeToEdge()
        setContentView(R.layout.settings_activity)
        setSupportActionBar(findViewById(R.id.settings_toolbar))

        // Edge-to-edge: the app bar extends under the status bar, the list stays clear of the
        // navigation bar.
        val root = findViewById<View>(R.id.settings_root)
        val appBar = findViewById<AppBarLayout>(R.id.settings_app_bar)
        if (savedInstanceState == null) {
            // Like the system settings: open with the large title already collapsed into the
            // top bar; scrolling down reveals it again.
            appBar.setExpanded(false, false)
        }
        val container = findViewById<View>(R.id.settings_container)
        root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars()
                        or WindowInsets.Type.displayCutout()
            )
            view.setPadding(bars.left, 0, bars.right, 0)
            appBar.setPadding(0, bars.top, 0, 0)
            container.setPadding(0, 0, 0, bars.bottom)
            WindowInsets.CONSUMED
        }

        val fm = supportFragmentManager
        fm.addOnBackStackChangedListener {
            val count = fm.backStackEntryCount
            val title: CharSequence? =
                if (count == 0) getDefaultTitle() else fm.getBackStackEntryAt(count - 1).name
            setTitle(title)
            // The large header keeps its first title unless it is set explicitly.
            val header = findViewById<CollapsingToolbarLayout>(R.id.settings_collapsing_toolbar)
            header?.title = title
        }

        if (savedInstanceState == null) {
            val args = Bundle()
            val prefKey = intent.getStringExtra(EXTRA_FRAGMENT_ARG_KEY)
            if (!TextUtils.isEmpty(prefKey)) {
                args.putString(EXTRA_FRAGMENT_ARG_KEY, prefKey)
            }

            val f = instantiateFragment(getString(R.string.settings_fragment_name), args)
            // Display the fragment as the main content.
            supportFragmentManager.beginTransaction()
                .replace(R.id.settings_container, f)
                .commit()
        }
        Utilities.getPrefs(applicationContext).registerOnSharedPreferenceChangeListener(this)
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (GRID_OPTIONS_PREFERENCE_KEY == key) {

            val cn = ComponentName(
                applicationContext,
                GridOptionsProvider::class.java
            )
            val c = applicationContext
            val oldValue = c.packageManager.getComponentEnabledSetting(cn)
            val newValue = if (Utilities.getPrefs(c).getBoolean(GRID_OPTIONS_PREFERENCE_KEY, false)) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }

            if (oldValue != newValue) {
                c.packageManager.setComponentEnabledSetting(
                    cn, newValue,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }

    private fun getDefaultTitle(): CharSequence? {
        return try {
            packageManager.getActivityInfo(componentName, 0)
                .loadLabel(packageManager)
        } catch (e: PackageManager.NameNotFoundException) {
            title
        }
    }

    private fun instantiateFragment(className: String, args: Bundle?): Fragment {
        val f = supportFragmentManager.fragmentFactory
            .instantiate(classLoader, className)
        f.arguments = args
        return f
    }

    fun startFragment(fragment: String?, args: Bundle?, title: CharSequence?): Boolean {
        val fm = supportFragmentManager
        if (fm.isStateSaved) {
            // Sometimes onClick can come after onPause because of being posted on the handler.
            // Skip starting new fragments in that case.
            return false
        }
        val f = instantiateFragment(fragment!!, args)
        if (f is DialogFragment) {
            f.show(fm, null)
        } else {
            // Material shared-axis motion like the system settings: the new page slides in from
            // the side, the old one moves out; reversed when going back.
            val current = fm.findFragmentById(R.id.settings_container)
            if (current != null) {
                current.exitTransition = MaterialSharedAxis(MaterialSharedAxis.X, true)
                current.reenterTransition = MaterialSharedAxis(MaterialSharedAxis.X, false)
            }
            f.enterTransition = MaterialSharedAxis(MaterialSharedAxis.X, true)
            f.returnTransition = MaterialSharedAxis(MaterialSharedAxis.X, false)
            fm
                .beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.settings_container, f)
                .addToBackStack(title?.toString())
                .commit()
        }
        return true
    }

    override fun onPreferenceStartFragment(
        caller: PreferenceFragmentCompat, pref: Preference
    ): Boolean {
        return startFragment(pref.fragment, pref.extras, pref.title)
    }

    override fun onPreferenceStartScreen(
        caller: PreferenceFragmentCompat, pref: PreferenceScreen
    ): Boolean {
        val args = Bundle()
        args.putString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT, pref.key)
        return startFragment(getString(R.string.settings_fragment_name), args, pref.title)
    }

    /**
     * This fragment shows the launcher preferences.
     */
    open class LauncherSettingsFragment : PreferenceFragmentCompat() {

        private var mNotificationDotsObserver: SecureSettingsObserver? = null

        private var mHighLightKey: String? = null
        private var mPreferenceHighlighted = false
        private var mCardDecoration: SettingsCardDecoration? = null

        override fun onCreateAdapter(preferenceScreen: PreferenceScreen): RecyclerView.Adapter<*> {
            // Card background with a press ripple per entry, set whenever an entry is bound.
            return object : PreferenceGroupAdapter(preferenceScreen) {
                override fun onBindViewHolder(holder: PreferenceViewHolder, position: Int) {
                    super.onBindViewHolder(holder, position)
                    mCardDecoration?.applyCardBackground(this, holder.itemView, position)
                }
            }
        }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            var root = rootKey
            val args = arguments
            mHighLightKey = args?.getString(EXTRA_FRAGMENT_ARG_KEY)
            if (root == null && !TextUtils.isEmpty(mHighLightKey)) {
                root = getParentKeyForPref(mHighLightKey)
            }

            if (savedInstanceState != null) {
                mPreferenceHighlighted = savedInstanceState.getBoolean(SAVE_HIGHLIGHTED_KEY)
            }

            preferenceManager.sharedPreferencesName = LauncherFiles.SHARED_PREFERENCES_KEY
            setPreferencesFromResource(R.xml.launcher_preferences, root)

            val screen = preferenceScreen
            for (i in screen.preferenceCount - 1 downTo 0) {
                val preference = screen.getPreference(i)
                if (preference is PreferenceCategory) {
                    var j = 0
                    while (j < preference.preferenceCount) {
                        val nestedPref = preference.getPreference(j)
                        if (!initPreference(nestedPref)) {
                            preference.removePreference(nestedPref)
                        }
                        j++
                    }
                } else if (!initPreference(preference)) {
                    screen.removePreference(preference)
                }
            }
            removeIconSpace(screen)
        }

        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
            super.onViewCreated(view, savedInstanceState)
            // Material 3 grouping: no divider lines, each category's entries on a rounded card.
            setDivider(null)
            val cardDecoration = SettingsCardDecoration(view.context)
            mCardDecoration = cardDecoration
            listView.addItemDecoration(cardDecoration)
            // Entry titles medium weight like the system settings. Set on the view directly:
            // the theme's text appearance did not reach the preference titles (#185).
            val list = listView
            list.addOnChildAttachStateChangeListener(
                object : RecyclerView.OnChildAttachStateChangeListener {
                    override fun onChildViewAttachedToWindow(child: View) {
                        val pos = list.getChildAdapterPosition(child)
                        val adapter = list.adapter
                        if (pos == RecyclerView.NO_POSITION
                            || adapter !is PreferenceGroupAdapter
                        ) {
                            return
                        }
                        val p = adapter.getItem(pos)
                        val title = child.findViewById<TextView>(android.R.id.title)
                        if (title != null && p !is PreferenceCategory) {
                            title.typeface = Typeface.create(title.typeface, 500, false)
                        }
                    }

                    override fun onChildViewDetachedFromWindow(child: View) {
                    }
                })
        }

        override fun onSaveInstanceState(outState: Bundle) {
            super.onSaveInstanceState(outState)
            outState.putBoolean(SAVE_HIGHLIGHTED_KEY, mPreferenceHighlighted)
        }

        /**
         * Only the gear is active: it opens the preference's fragment (sub page) with the
         * preference title in the header. A tap on the row does nothing.
         */
        protected fun initGearPreference(pref: GearPreference) {
            pref.isSelectable = false
            pref.setOnGearClickListener {
                val activity = activity
                if (activity is SettingsActivity) {
                    activity.onPreferenceStartFragment(this, pref)
                }
            }
        }

        protected open fun getParentKeyForPref(key: String?): String? {
            return null
        }

        /**
         * Initializes a preference. This is called for every preference. Returning false here
         * will remove that preference from the list.
         */
        protected open fun initPreference(preference: Preference): Boolean {
            when (preference.key) {
                NOTIFICATION_DOTS_PREFERENCE_KEY -> {
                    if (!resources.getBoolean(R.bool.notification_dots_enabled)) {
                        return false
                    }

                    // Listen to system notification dot settings while this UI is active.
                    val observer = newNotificationSettingsObserver(
                        requireActivity(), preference as NotificationDotsPreference
                    )
                    mNotificationDotsObserver = observer
                    observer.register()
                    // Also listen if notification permission changes
                    observer.resolver.registerContentObserver(
                        Settings.Secure.getUriFor(NOTIFICATION_ENABLED_LISTENERS), false,
                        observer
                    )
                    observer.dispatchOnChange()
                    initGearPreference(preference as GearPreference)
                    return true
                }

                ADD_ICON_PREFERENCE_KEY -> return true

                ALLOW_ROTATION_PREFERENCE_KEY -> {
                    if (resources.getBoolean(R.bool.allow_rotation)) {
                        // Launcher supports rotation by default. No need to show this setting.
                        return false
                    }
                    // Initialize the UI once
                    preference.setDefaultValue(getAllowRotationDefaultValue())
                    return true
                }

                FLAGS_PREFERENCE_KEY ->
                    // Only show flag toggler UI if this build variant implements that.
                    return BaseFlags.showFlagTogglerUi(requireContext())

                DEVELOPER_OPTIONS_KEY ->
                    // Show if plugins are enabled or flag UI is enabled.
                    return BaseFlags.showFlagTogglerUi(requireContext()) ||
                            PluginManagerWrapper.hasPlugins(context)

                GRID_OPTIONS_PREFERENCE_KEY ->
                    return Utilities.isDevelopersOptionsEnabled(requireContext()) &&
                            Utilities.IS_DEBUG_DEVICE &&
                            Utilities.existsStyleWallpapers(requireContext())
            }

            return true
        }

        override fun onResume() {
            super.onResume()
            // Access may have been granted or revoked in the system settings meanwhile.
            mNotificationDotsObserver?.dispatchOnChange()

            if (isAdded && !mPreferenceHighlighted) {
                val highlighter = createHighlighter()
                if (highlighter != null) {
                    requireView().postDelayed(highlighter, DELAY_HIGHLIGHT_DURATION_MILLIS.toLong())
                    mPreferenceHighlighted = true
                } else {
                    requestAccessibilityFocus(listView)
                }
            }
        }

        private fun createHighlighter(): PreferenceHighlighter? {
            if (TextUtils.isEmpty(mHighLightKey)) {
                return null
            }

            preferenceScreen ?: return null

            val list = listView
            val callback = list.adapter as PreferencePositionCallback
            val position = callback.getPreferenceAdapterPosition(mHighLightKey!!)
            return if (position >= 0) PreferenceHighlighter(list, position) else null
        }

        private fun requestAccessibilityFocus(rv: RecyclerView) {
            rv.post {
                if (!rv.hasFocus() && rv.childCount > 0) {
                    rv.getChildAt(0)
                        .performAccessibilityAction(ACTION_ACCESSIBILITY_FOCUS, null)
                }
            }
        }

        override fun onDestroy() {
            mNotificationDotsObserver?.let {
                it.unregister()
                mNotificationDotsObserver = null
            }
            super.onDestroy()
        }

        companion object {
            /** Settings have no icons: align text to the card edge like the system settings.  */
            private fun removeIconSpace(group: PreferenceGroup) {
                group.isIconSpaceReserved = false
                for (i in 0 until group.preferenceCount) {
                    val p = group.getPreference(i)
                    if (p is PreferenceGroup) {
                        removeIconSpace(p)
                    } else {
                        p.isIconSpaceReserved = false
                        // Long titles wrap instead of being cut off, like the system settings.
                        p.setSingleLineTitle(false)
                    }
                }
            }
        }
    }

    companion object {
        private const val DEVELOPER_OPTIONS_KEY = "pref_developer_options"
        private const val FLAGS_PREFERENCE_KEY = "flag_toggler"

        private const val NOTIFICATION_DOTS_PREFERENCE_KEY = "pref_icon_badging"
        /** Hidden field Settings.Secure.ENABLED_NOTIFICATION_LISTENERS  */
        private const val NOTIFICATION_ENABLED_LISTENERS = "enabled_notification_listeners"

        const val EXTRA_FRAGMENT_ARG_KEY = ":settings:fragment_args_key"
        const val EXTRA_SHOW_FRAGMENT_ARGS = ":settings:show_fragment_args"
        private const val DELAY_HIGHLIGHT_DURATION_MILLIS = 600
        const val SAVE_HIGHLIGHTED_KEY = "android:preference_highlighted"

        const val GRID_OPTIONS_PREFERENCE_KEY = "pref_grid_options"
    }
}
