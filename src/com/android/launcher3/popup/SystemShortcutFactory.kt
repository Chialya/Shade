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
package com.android.launcher3.popup

import com.android.launcher3.BaseDraggingActivity
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.util.MainThreadInitializedObject
import com.android.launcher3.util.ResourceBasedOverride

open class SystemShortcutFactory protected constructor(
    /** Note that these are in order of priority.  */
    private vararg val mAllShortcuts: SystemShortcut<*>
) : ResourceBasedOverride {

    @Suppress("unused")
    constructor() : this(
        SystemShortcut.AppInfo(),
        SystemShortcut.Widgets(),
        SystemShortcut.Install())

    fun getEnabledShortcuts(launcher: Launcher, info: ItemInfo): List<SystemShortcut<*>> {
        val systemShortcuts: MutableList<SystemShortcut<*>> = ArrayList()
        for (systemShortcut in mAllShortcuts) {
            @Suppress("UNCHECKED_CAST")
            val shortcut = systemShortcut as SystemShortcut<BaseDraggingActivity>
            if (shortcut.getOnClickListener(launcher, info) != null) {
                systemShortcuts.add(systemShortcut)
            }
        }

        return systemShortcuts
    }

    companion object {
        @JvmField
        val INSTANCE: MainThreadInitializedObject<SystemShortcutFactory> =
            MainThreadInitializedObject.forOverride(
                SystemShortcutFactory::class.java, R.string.system_shortcut_factory_class)
    }
}
