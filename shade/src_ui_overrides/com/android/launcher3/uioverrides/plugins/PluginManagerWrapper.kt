/*
 * Copyright (C) 2018 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the specific language governing
 * permissions and limitations under the License.
 */

package com.android.launcher3.uioverrides.plugins

import android.content.ComponentName
import android.content.Context
import androidx.preference.PreferenceDataStore
import com.android.launcher3.util.MainThreadInitializedObject
import com.android.systemui.plugins.Plugin
import com.android.systemui.plugins.PluginListener

@Suppress("UNUSED_PARAMETER")
class PluginManagerWrapper private constructor(c: Context) {

    fun addPluginListener(listener: PluginListener<out Plugin>?, pluginClass: Class<*>?) {}

    fun addPluginListener(
        listener: PluginListener<out Plugin>?,
        pluginClass: Class<*>?,
        allowMultiple: Boolean
    ) {}

    fun removePluginListener(listener: PluginListener<out Plugin>?) {}

    fun getPluginActions(): Set<String> = emptySet()

    fun getPluginEnabler(): PreferenceDataStore = object : PreferenceDataStore() {}

    companion object {
        @JvmField
        val INSTANCE = MainThreadInitializedObject { PluginManagerWrapper(it) }

        private const val PREFIX_PLUGIN_ENABLED = "PLUGIN_ENABLED_"
        const val PLUGIN_CHANGED = "com.android.systemui.action.PLUGIN_CHANGED"

        @JvmStatic
        fun pluginEnabledKey(cn: ComponentName): String =
            PREFIX_PLUGIN_ENABLED + cn.flattenToString()

        @JvmStatic
        fun hasPlugins(context: Context?): Boolean = false
    }
}
