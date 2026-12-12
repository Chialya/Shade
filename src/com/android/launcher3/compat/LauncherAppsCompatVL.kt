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
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.os.Bundle
import android.os.UserHandle
import android.util.ArrayMap
import android.util.Log
import com.android.launcher3.testing.TestProtocol
import java.util.Arrays

abstract class LauncherAppsCompatVL internal constructor(
    @JvmField protected val mContext: Context
) : LauncherAppsCompat() {

    @JvmField
    protected val mLauncherApps: LauncherApps =
        mContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps

    private val mCallbacks = ArrayMap<OnAppsChangedCallbackCompat, WrappedCallback>()

    override fun getActivityList(packageName: String?, user: UserHandle?): List<LauncherActivityInfo> =
        mLauncherApps.getActivityList(packageName, user)

    override fun resolveActivity(intent: Intent?, user: UserHandle?): LauncherActivityInfo? =
        mLauncherApps.resolveActivity(intent, user)

    override fun startActivityForProfile(
        component: ComponentName?, user: UserHandle?, sourceBounds: Rect?, opts: Bundle?
    ) {
        mLauncherApps.startMainActivity(component, user, sourceBounds, opts)
    }

    override fun showAppDetailsForProfile(
        component: ComponentName?, user: UserHandle?, sourceBounds: Rect?, opts: Bundle?
    ) {
        mLauncherApps.startAppDetailsActivity(component, user, sourceBounds, opts)
    }

    override fun addOnAppsChangedCallback(listener: OnAppsChangedCallbackCompat) {
        val wrappedCallback = WrappedCallback(listener)
        synchronized(mCallbacks) {
            mCallbacks.put(listener, wrappedCallback)
        }
        mLauncherApps.registerCallback(wrappedCallback)
    }

    override fun removeOnAppsChangedCallback(listener: OnAppsChangedCallbackCompat) {
        val wrappedCallback: WrappedCallback?
        synchronized(mCallbacks) {
            wrappedCallback = mCallbacks.remove(listener)
        }
        if (wrappedCallback != null) {
            mLauncherApps.unregisterCallback(wrappedCallback)
        }
    }

    override fun isPackageEnabledForProfile(packageName: String?, user: UserHandle?): Boolean =
        mLauncherApps.isPackageEnabled(packageName, user)

    override fun isActivityEnabledForProfile(component: ComponentName?, user: UserHandle?): Boolean =
        mLauncherApps.isActivityEnabled(component, user)

    private class WrappedCallback(
        private val mCallback: OnAppsChangedCallbackCompat
    ) : LauncherApps.Callback() {

        override fun onPackageRemoved(packageName: String?, user: UserHandle?) {
            mCallback.onPackageRemoved(packageName, user)
        }

        override fun onPackageAdded(packageName: String?, user: UserHandle?) {
            mCallback.onPackageAdded(packageName, user)
        }

        override fun onPackageChanged(packageName: String?, user: UserHandle?) {
            mCallback.onPackageChanged(packageName, user)
        }

        override fun onPackagesAvailable(
            packageNames: Array<String>?, user: UserHandle?, replacing: Boolean
        ) {
            mCallback.onPackagesAvailable(packageNames, user, replacing)
        }

        override fun onPackagesUnavailable(
            packageNames: Array<String>?, user: UserHandle?, replacing: Boolean
        ) {
            mCallback.onPackagesUnavailable(packageNames, user, replacing)
        }

        override fun onPackagesSuspended(packageNames: Array<String>?, user: UserHandle?) {
            if (TestProtocol.sDebugTracing) {
                Log.d(TestProtocol.APP_NOT_DISABLED, "onPackagesSuspended: " +
                    Arrays.toString(packageNames))
            }
            mCallback.onPackagesSuspended(packageNames, user)
        }

        override fun onPackagesUnsuspended(packageNames: Array<String>?, user: UserHandle?) {
            mCallback.onPackagesUnsuspended(packageNames, user)
        }

        override fun onShortcutsChanged(
            packageName: String, shortcuts: List<ShortcutInfo>, user: UserHandle
        ) {
            mCallback.onShortcutsChanged(packageName, shortcuts, user)
        }
    }
}
