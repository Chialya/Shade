/*
 * Copyright (C) 2014 The Android Open Source Project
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

package com.android.launcher3.compat

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionCallback
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.os.Bundle
import android.os.UserHandle
import com.android.launcher3.util.LooperExecutor
import com.android.launcher3.util.PackageUserKey

abstract class LauncherAppsCompat protected constructor() {

    interface OnAppsChangedCallbackCompat {
        fun onPackageRemoved(packageName: String?, user: UserHandle?) {}
        fun onPackageAdded(packageName: String?, user: UserHandle?) {}
        fun onPackageChanged(packageName: String?, user: UserHandle?) {}
        fun onPackagesAvailable(packageNames: Array<String>?, user: UserHandle?,
            replacing: Boolean) {}
        fun onPackagesUnavailable(packageNames: Array<String>?, user: UserHandle?,
            replacing: Boolean) {}
        fun onPackagesSuspended(packageNames: Array<String>?, user: UserHandle?) {}
        fun onPackagesUnsuspended(packageNames: Array<String>?, user: UserHandle?) {}
        fun onShortcutsChanged(packageName: String?, shortcuts: List<ShortcutInfo>?,
            user: UserHandle?) {}
    }

    abstract fun getActivityList(packageName: String?, user: UserHandle?): List<LauncherActivityInfo>
    abstract fun resolveActivity(intent: Intent?, user: UserHandle?): LauncherActivityInfo?
    abstract fun startActivityForProfile(component: ComponentName?, user: UserHandle?,
        sourceBounds: Rect?, opts: Bundle?)
    abstract fun getApplicationInfo(
        packageName: String?, flags: Int, user: UserHandle?): ApplicationInfo?
    abstract fun showAppDetailsForProfile(component: ComponentName?, user: UserHandle?,
        sourceBounds: Rect?, opts: Bundle?)
    abstract fun addOnAppsChangedCallback(listener: OnAppsChangedCallbackCompat)
    abstract fun removeOnAppsChangedCallback(listener: OnAppsChangedCallbackCompat)
    abstract fun isPackageEnabledForProfile(packageName: String?, user: UserHandle?): Boolean
    abstract fun isActivityEnabledForProfile(component: ComponentName?, user: UserHandle?): Boolean
    abstract fun getCustomShortcutActivityList(
        packageUser: PackageUserKey?): List<ShortcutConfigActivityInfo>
    abstract fun getAllPackageInstallerSessions(): List<PackageInstaller.SessionInfo>
    abstract fun registerSessionCallback(executor: LooperExecutor, sessionCallback: SessionCallback)
    abstract fun unregisterSessionCallback(sessionCallback: SessionCallback)

    companion object {
        private var sInstance: LauncherAppsCompat? = null
        private val sInstanceLock = Any()

        @JvmStatic
        fun getInstance(context: Context): LauncherAppsCompat {
            synchronized(sInstanceLock) {
                return sInstance ?: LauncherAppsCompatVQ(context.applicationContext)
                    .also { sInstance = it }
            }
        }
    }
}
