/*
 * Copyright (C) 2018 The Android Open Source Project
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

import android.annotation.TargetApi
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.ArrayMap
import android.util.ArraySet
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceDataStore
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceScreen
import androidx.preference.PreferenceViewHolder
import androidx.preference.SwitchPreference
import com.android.launcher3.R
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.config.FlagTogglerPrefUi
import com.android.launcher3.uioverrides.plugins.PluginManagerWrapper
import com.android.launcher3.uioverrides.plugins.PluginManagerWrapper.Companion.PLUGIN_CHANGED
import com.android.launcher3.uioverrides.plugins.PluginManagerWrapper.Companion.pluginEnabledKey

/**
 * Dev-build only UI allowing developers to toggle flag settings and plugins.
 * See [com.android.launcher3.config.FeatureFlags].
 */
@TargetApi(Build.VERSION_CODES.O)
class DeveloperOptionsFragment : PreferenceFragmentCompat() {

    private val mPluginReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            loadPluginPrefs()
        }
    }

    private var mPreferenceScreen: PreferenceScreen? = null

    private var mPluginsCategory: PreferenceCategory? = null
    private var mFlagTogglerPrefUi: FlagTogglerPrefUi? = null

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED)
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED)
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED)
        filter.addDataScheme("package")
        requireContext().registerReceiver(mPluginReceiver, filter)
        requireContext().registerReceiver(
            mPluginReceiver,
            IntentFilter(Intent.ACTION_USER_UNLOCKED)
        )

        mPreferenceScreen = preferenceManager.createPreferenceScreen(requireContext())
        preferenceScreen = mPreferenceScreen

        initFlags()
        loadPluginPrefs()
    }

    override fun onDestroy() {
        super.onDestroy()
        requireContext().unregisterReceiver(mPluginReceiver)
    }

    private fun newCategory(title: String): PreferenceCategory {
        val category = PreferenceCategory(requireContext())
        category.order = Preference.DEFAULT_ORDER
        category.title = title
        mPreferenceScreen!!.addPreference(category)
        return category
    }

    private fun initFlags() {
        if (!BaseFlags.showFlagTogglerUi(requireContext())) {
            return
        }

        val flagTogglerPrefUi = FlagTogglerPrefUi(this)
        mFlagTogglerPrefUi = flagTogglerPrefUi
        flagTogglerPrefUi.applyTo(newCategory("Feature flags"))
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, inflater: MenuInflater) {
                mFlagTogglerPrefUi?.onCreateOptionsMenu(menu)
            }

            override fun onMenuItemSelected(item: MenuItem): Boolean {
                return mFlagTogglerPrefUi?.onOptionsItemSelected(item) == true
            }
        }, viewLifecycleOwner, Lifecycle.State.RESUMED)
    }

    override fun onStop() {
        mFlagTogglerPrefUi?.onStop()
        super.onStop()
    }

    private fun loadPluginPrefs() {
        mPluginsCategory?.let { mPreferenceScreen!!.removePreference(it) }
        if (!PluginManagerWrapper.hasPlugins(activity)) {
            mPluginsCategory = null
            return
        }
        val pluginsCategory = newCategory("Plugins")
        mPluginsCategory = pluginsCategory

        val manager = PluginManagerWrapper.INSTANCE.get(requireContext())
        val prefContext = requireContext()
        val pm = requireContext().packageManager

        val pluginActions = manager.getPluginActions()
        val plugins = ArrayMap<String, ArraySet<String>>()
        for (action in pluginActions) {
            val name = toName(action)
            val result = pm.queryIntentServices(
                Intent(action), PackageManager.MATCH_DISABLED_COMPONENTS
            )
            for (info in result) {
                val packageName = info.serviceInfo.packageName
                if (!plugins.containsKey(packageName)) {
                    plugins[packageName] = ArraySet()
                }
                plugins[packageName]!!.add(name)
            }
        }

        val apps = pm.getPackagesHoldingPermissions(
            arrayOf(PLUGIN_PERMISSION),
            PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.GET_SERVICES
        )
        val enabled = manager.getPluginEnabler()
        apps.forEach { app ->
            if (!plugins.containsKey(app.packageName)) return@forEach
            val pref: SwitchPreference = PluginPreference(prefContext, app, enabled)
            pref.summary = "Plugins: " + toString(plugins[app.packageName]!!)
            pluginsCategory.addPreference(pref)
        }
    }

    private fun toString(plugins: ArraySet<String>): String {
        val b = StringBuilder()
        for (string in plugins) {
            if (b.isNotEmpty()) {
                b.append(", ")
            }
            b.append(string)
        }
        return b.toString()
    }

    private fun toName(action: String): String {
        val str = action.replace("com.android.systemui.action.PLUGIN_", "")
        val b = StringBuilder()
        for (s in str.split("_")) {
            if (b.isNotEmpty()) {
                b.append(' ')
            }
            b.append(s.substring(0, 1))
            b.append(s.substring(1).lowercase())
        }
        return b.toString()
    }

    private class PluginPreference(
        prefContext: Context, private val mInfo: PackageInfo,
        private val mPluginEnabler: PreferenceDataStore
    ) : SwitchPreference(prefContext) {
        private val mHasSettings: Boolean

        init {
            val pm = prefContext.packageManager
            mHasSettings = pm.resolveActivity(
                Intent(ACTION_PLUGIN_SETTINGS)
                    .setPackage(mInfo.packageName), 0
            ) != null
            title = mInfo.applicationInfo!!.loadLabel(pm)
            isChecked = isPluginEnabled()
            widgetLayoutResource = R.layout.switch_preference_with_settings
        }

        private fun isEnabled(cn: ComponentName): Boolean {
            return mPluginEnabler.getBoolean(pluginEnabledKey(cn), true)
        }

        private fun isPluginEnabled(): Boolean {
            for (service in mInfo.services!!) {
                val componentName = ComponentName(mInfo.packageName, service.name)
                if (!isEnabled(componentName)) {
                    return false
                }
            }
            return true
        }

        override fun persistBoolean(value: Boolean): Boolean {
            var shouldSendBroadcast = false
            for (service in mInfo.services!!) {
                val componentName = ComponentName(mInfo.packageName, service.name)

                if (isEnabled(componentName) != value) {
                    mPluginEnabler.putBoolean(pluginEnabledKey(componentName), value)
                    shouldSendBroadcast = true
                }
            }
            if (shouldSendBroadcast) {
                val pkg = mInfo.packageName
                val intent = Intent(
                    PLUGIN_CHANGED,
                    if (pkg != null) Uri.fromParts("package", pkg, null) else null
                )
                context.sendBroadcast(intent)
            }
            isChecked = value
            return true
        }

        override fun onBindViewHolder(holder: PreferenceViewHolder) {
            super.onBindViewHolder(holder)
            holder.findViewById(R.id.settings)!!.visibility =
                if (mHasSettings) View.VISIBLE else View.GONE
            holder.findViewById(R.id.divider)!!.visibility =
                if (mHasSettings) View.VISIBLE else View.GONE
            holder.findViewById(R.id.settings)!!.setOnClickListener { v ->
                val result = v.context.packageManager.resolveActivity(
                    Intent(ACTION_PLUGIN_SETTINGS).setPackage(
                        mInfo.packageName
                    ), 0
                )
                if (result != null) {
                    v.context.startActivity(
                        Intent().setComponent(
                            ComponentName(
                                result.activityInfo.packageName,
                                result.activityInfo.name
                            )
                        )
                    )
                }
            }
            holder.itemView.setOnLongClickListener {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                intent.data = Uri.fromParts("package", mInfo.packageName, null)
                context.startActivity(intent)
                true
            }
        }
    }

    companion object {
        private const val ACTION_PLUGIN_SETTINGS = "com.android.systemui.action.PLUGIN_SETTINGS"
        private const val PLUGIN_PERMISSION = "com.android.systemui.permission.PLUGIN"
    }
}
