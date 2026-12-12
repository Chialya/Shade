/*
 * Copyright (C) 2008 The Android Open Source Project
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

package com.android.launcher3.model

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.os.LocaleList
import android.os.Process
import android.os.UserHandle
import android.util.Log
import com.android.launcher3.AppFilter
import com.android.launcher3.AppInfo
import com.android.launcher3.AppInfo.Companion.COMPONENT_KEY_COMPARATOR
import com.android.launcher3.AppInfo.Companion.EMPTY_ARRAY
import com.android.launcher3.PromiseAppInfo
import com.android.launcher3.compat.AlphabeticIndexCompat
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.compat.PackageInstallerCompat
import com.android.launcher3.compat.PackageInstallerCompat.PackageInstallInfo
import com.android.launcher3.icons.IconCache
import com.android.launcher3.util.FlagOp
import com.android.launcher3.util.ItemInfoMatcher
import com.android.launcher3.util.SafeCloseable
import java.util.Arrays
import java.util.function.Consumer

/**
 * Stores the list of all applications for the all apps view.
 */
class AllAppsList(
    private val mIconCache: IconCache,
    private val mAppFilter: AppFilter
) {

    /** The list off all apps.  */
    @JvmField
    val data = ArrayList<AppInfo>(DEFAULT_APPLICATIONS_NUMBER)

    private var mDataChanged = false
    private var mRemoveListener: Consumer<AppInfo> = NO_OP_CONSUMER

    private var mIndex: AlphabeticIndexCompat = AlphabeticIndexCompat(LocaleList.getDefault())

    /**
     * Returns true if there have been any changes since last call.
     */
    fun getAndResetChangeFlag(): Boolean {
        val result = mDataChanged
        mDataChanged = false
        return result
    }

    /**
     * Add the supplied ApplicationInfo objects to the list, and enqueue it into the
     * list to broadcast when notify() is called.
     *
     * If the app is already in the list, doesn't add it.
     */
    fun add(info: AppInfo, activityInfo: LauncherActivityInfo?) {
        if (!mAppFilter.shouldShowApp(info.componentName!!, info.user)) {
            return
        }
        if (findAppInfo(info.componentName!!, info.user) != null) {
            return
        }
        mIconCache.getTitleAndIcon(info, activityInfo, true /* useLowResIcon */)
        info.sectionName = mIndex.computeSectionName(info.title)

        data.add(info)
        mDataChanged = true
    }

    fun addPromiseApp(
        context: Context,
        installInfo: PackageInstallerCompat.PackageInstallInfo
    ) {
        val applicationInfo = LauncherAppsCompat.getInstance(context)
            .getApplicationInfo(installInfo.packageName, 0, installInfo.user)
        // only if not yet installed
        if (applicationInfo == null) {
            val info = PromiseAppInfo(installInfo)
            mIconCache.getTitleAndIcon(info, info.usingLowResIcon())
            info.sectionName = mIndex.computeSectionName(info.title)

            data.add(info)
            mDataChanged = true
        }
    }

    fun updatePromiseInstallInfo(installInfo: PackageInstallInfo): PromiseAppInfo? {
        val user = Process.myUserHandle()
        var i = 0
        while (i < data.size) {
            val appInfo = data[i]
            val tgtComp = appInfo.targetComponent
            if (tgtComp != null && tgtComp.packageName == installInfo.packageName
                && appInfo.user == user
                && appInfo is PromiseAppInfo
            ) {
                if (installInfo.state == PackageInstallerCompat.STATUS_INSTALLING) {
                    appInfo.level = installInfo.progress
                    return appInfo
                } else if (installInfo.state == PackageInstallerCompat.STATUS_FAILED) {
                    removeApp(i)
                }
            }
            i++
        }
        return null
    }

    private fun removeApp(index: Int) {
        val removed: AppInfo? = data.removeAt(index)
        if (removed != null) {
            mDataChanged = true
            mRemoveListener.accept(removed)
        }
    }

    fun clear() {
        data.clear()
        mDataChanged = false
        // Reset the index as locales might have changed
        mIndex = AlphabeticIndexCompat(LocaleList.getDefault())
    }

    /**
     * Add the icons for the supplied apk called packageName.
     */
    fun addPackage(context: Context, packageName: String, user: UserHandle) {
        val launcherApps = LauncherAppsCompat.getInstance(context)
        val matches = launcherApps.getActivityList(packageName, user)

        for (info in matches) {
            add(AppInfo(context, info, user), info)
        }
    }

    /**
     * Remove the apps for the given apk identified by packageName.
     */
    fun removePackage(packageName: String, user: UserHandle) {
        val data: List<AppInfo> = this.data
        for (i in data.size - 1 downTo 0) {
            val info = data[i]
            if (info.user == user && packageName == info.componentName!!.packageName) {
                removeApp(i)
            }
        }
    }

    /**
     * Updates the disabled flags of apps matching {@param matcher} based on {@param op}.
     */
    fun updateDisabledFlags(matcher: ItemInfoMatcher, op: FlagOp) {
        val data: List<AppInfo> = this.data
        for (i in data.size - 1 downTo 0) {
            val info = data[i]
            if (matcher.matches(info, info.componentName)) {
                info.runtimeStatusFlags = op.apply(info.runtimeStatusFlags)
                mDataChanged = true
            }
        }
    }

    fun updateIconsAndLabels(packages: HashSet<String>, user: UserHandle) {
        for (info in data) {
            if (info.user == user && packages.contains(info.componentName!!.packageName)) {
                mIconCache.updateTitleAndIcon(info)
                info.sectionName = mIndex.computeSectionName(info.title)
                mDataChanged = true
            }
        }
    }

    /**
     * Add and remove icons for this package which has been updated.
     */
    fun updatePackage(context: Context, packageName: String, user: UserHandle) {
        val launcherApps = LauncherAppsCompat.getInstance(context)
        val matches = launcherApps.getActivityList(packageName, user)
        if (matches.size > 0) {
            // Find disabled/removed activities and remove them from data and add them
            // to the removed list.
            for (i in data.size - 1 downTo 0) {
                val applicationInfo = data[i]
                if (user == applicationInfo.user
                    && packageName == applicationInfo.componentName!!.packageName
                ) {
                    if (!findActivity(matches, applicationInfo.componentName!!)
                        || !mAppFilter.shouldShowApp(
                            applicationInfo.componentName!!, applicationInfo.user
                        )
                    ) {
                        Log.w(TAG, "Changing shortcut target due to app component name change.")
                        removeApp(i)
                    }
                }
            }

            // Find enabled activities and add them to the adapter
            // Also updates existing activities with new labels/icons
            for (info in matches) {
                val applicationInfo = findAppInfo(info.componentName, user)
                if (applicationInfo == null) {
                    add(AppInfo(context, info, user), info)
                } else {
                    mIconCache.getTitleAndIcon(applicationInfo, info, true /* useLowResIcon */)
                    applicationInfo.sectionName = mIndex.computeSectionName(applicationInfo.title)

                    mDataChanged = true
                }
            }
        } else {
            // Remove all data for this package.
            for (i in data.size - 1 downTo 0) {
                val applicationInfo = data[i]
                if (user == applicationInfo.user
                    && packageName == applicationInfo.componentName!!.packageName
                ) {
                    mIconCache.remove(applicationInfo.componentName!!, user)
                    removeApp(i)
                }
            }
        }
    }

    /**
     * Find an AppInfo object for the given componentName
     *
     * @return the corresponding AppInfo or null
     */
    private fun findAppInfo(componentName: ComponentName, user: UserHandle): AppInfo? {
        for (info in data) {
            if (componentName == info.componentName && user == info.user) {
                return info
            }
        }
        return null
    }

    fun copyData(): Array<AppInfo> {
        val result = data.toArray(EMPTY_ARRAY)
        Arrays.sort(result, COMPONENT_KEY_COMPARATOR)
        return result
    }

    fun trackRemoves(removeListener: Consumer<AppInfo>): SafeCloseable {
        mRemoveListener = removeListener

        return SafeCloseable { mRemoveListener = NO_OP_CONSUMER }
    }

    companion object {
        private const val TAG = "AllAppsList"
        private val NO_OP_CONSUMER = Consumer<AppInfo> { }

        const val DEFAULT_APPLICATIONS_NUMBER = 42

        /**
         * Returns whether *apps* contains *component*.
         */
        private fun findActivity(
            apps: List<LauncherActivityInfo>,
            component: ComponentName
        ): Boolean {
            for (info in apps) {
                if (info.componentName == component) {
                    return true
                }
            }
            return false
        }
    }
}
