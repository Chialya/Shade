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

package com.android.launcher3.icons

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.NameNotFoundException
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Process
import android.os.UserHandle
import android.util.Log
import com.android.launcher3.AppInfo
import com.android.launcher3.IconProvider
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.ItemInfoWithIcon
import com.android.launcher3.LauncherFiles
import com.android.launcher3.Utilities
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.icons.ComponentWithLabel.ComponentCachingLogic
import com.android.launcher3.icons.cache.BaseIconCache
import com.android.launcher3.icons.cache.CachingLogic
import com.android.launcher3.icons.cache.HandlerRunnable
import com.android.launcher3.model.PackageItemInfo
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.InstantAppResolver
import com.android.launcher3.util.Preconditions
import java.util.function.Supplier

/**
 * Cache of application icons.  Icons can be made from any thread.
 */
open class IconCache(context: Context, inv: InvariantDeviceProfile) : BaseIconCache(
    context, LauncherFiles.APP_ICONS_DB, MODEL_EXECUTOR.looper,
    inv.fillResIconDpi, inv.iconBitmapSize, true /* inMemoryCache */
) {

    private val mComponentWithLabelCachingLogic: CachingLogic<ComponentWithLabel> =
        ComponentCachingLogic(context, false)

    // The provider may return null; BaseIconCache only hands non-null objects to the logic.
    @Suppress("UNCHECKED_CAST")
    private val mLauncherActivityInfoCachingLogic: CachingLogic<LauncherActivityInfo?> =
        LauncherActivityCachingLogic.newInstance(context) as CachingLogic<LauncherActivityInfo?>

    private val mLauncherApps: LauncherAppsCompat = LauncherAppsCompat.getInstance(mContext)
    private val mUserManager: UserManagerCompat = UserManagerCompat.getInstance(mContext)
    private val mInstantAppResolver: InstantAppResolver = InstantAppResolver.newInstance(mContext)
    private val mIconProvider: IconProvider = IconProvider.INSTANCE.get(context)

    private var mPendingIconRequestCount = 0

    override fun getSerialNumberForUser(user: UserHandle): Long =
        mUserManager.getSerialNumberForUser(user)

    override fun isInstantApp(info: ApplicationInfo): Boolean =
        mInstantAppResolver.isInstantApp(info)

    override fun getIconFactory(): BaseIconFactory = LauncherIcons.obtain(mContext)

    /**
     * Updates the entries related to the given package in memory and persistent DB.
     */
    @Synchronized
    fun updateIconsForPkg(packageName: String, user: UserHandle) {
        removeIconsForPkg(packageName, user)
        try {
            val info = mPackageManager.getPackageInfo(packageName,
                PackageManager.MATCH_UNINSTALLED_PACKAGES)
            val userSerial = mUserManager.getSerialNumberForUser(user)
            for (app in mLauncherApps.getActivityList(packageName, user)) {
                addIconToDBAndMemCache(app, mLauncherActivityInfoCachingLogic, info, userSerial,
                    false /*replace existing*/)
            }
        } catch (e: NameNotFoundException) {
            Log.d(TAG, "Package not found", e)
        }
    }

    /**
     * Fetches high-res icon for the provided ItemInfo and updates the caller when done.
     * @return a request ID that can be used to cancel the request.
     */
    fun updateIconInBackground(
        caller: ItemInfoUpdateReceiver, info: ItemInfoWithIcon
    ): IconLoadRequest {
        Preconditions.assertUIThread()
        if (mPendingIconRequestCount <= 0) {
            MODEL_EXECUTOR.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND)
        }
        mPendingIconRequestCount++

        val request = object : IconLoadRequest(mWorkerHandler, Runnable { onIconRequestEnd() }) {
            override fun run() {
                if (info is AppInfo || info is WorkspaceItemInfo) {
                    getTitleAndIcon(info, false)
                } else if (info is PackageItemInfo) {
                    getTitleAndIconForApp(info, false)
                }
                MAIN_EXECUTOR.execute {
                    caller.reapplyItemInfo(info)
                    onEnd()
                }
            }
        }
        Utilities.postAsyncCallback(mWorkerHandler, request)
        return request
    }

    private fun onIconRequestEnd() {
        mPendingIconRequestCount--
        if (mPendingIconRequestCount <= 0) {
            MODEL_EXECUTOR.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        }
    }

    /**
     * Updates `application` only if a valid entry is found.
     */
    @Synchronized
    fun updateTitleAndIcon(application: AppInfo) {
        val entry = cacheLocked(application.componentName!!,
            application.user, Supplier<LauncherActivityInfo?> { null },
            mLauncherActivityInfoCachingLogic, false, application.usingLowResIcon())
        if (entry.icon != null && !isDefaultIcon(entry.icon, application.user)) {
            applyCacheEntry(entry, application)
        }
    }

    /**
     * Fill in `info` with the icon and label for `activityInfo`
     */
    @Synchronized
    fun getTitleAndIcon(
        info: ItemInfoWithIcon, activityInfo: LauncherActivityInfo?, useLowResIcon: Boolean
    ) {
        // If we already have activity info, no need to use package icon
        getTitleAndIcon(info, Supplier { activityInfo }, false, useLowResIcon)
    }

    /**
     * Fill in `info` with the icon and label. If the
     * corresponding activity is not found, it reverts to the package icon.
     */
    @Synchronized
    fun getTitleAndIcon(info: ItemInfoWithIcon, useLowResIcon: Boolean) {
        // null info means not installed, but if we have a component from the intent then
        // we should still look in the cache for restored app icons.
        if (info.targetComponent == null) {
            info.applyFrom(getDefaultIcon(info.user))
            info.title = ""
            info.contentDescription = ""
        } else {
            val intent = info.getIntent()
            getTitleAndIcon(info, Supplier { mLauncherApps.resolveActivity(intent, info.user) },
                true, useLowResIcon)
        }
    }

    @Synchronized
    fun getTitleNoCache(info: ComponentWithLabel): String? {
        val entry = cacheLocked(info.component, info.user, Supplier { info },
            mComponentWithLabelCachingLogic, false /* usePackageIcon */,
            true /* useLowResIcon */)
        return Utilities.trim(entry.title)
    }

    /**
     * Fill in `infoInOut` with the icon and label for the activity provided by
     * `activityInfoProvider`
     */
    @Synchronized
    private fun getTitleAndIcon(
        infoInOut: ItemInfoWithIcon,
        activityInfoProvider: Supplier<LauncherActivityInfo?>,
        usePkgIcon: Boolean, useLowResIcon: Boolean
    ) {
        val entry = cacheLocked(infoInOut.targetComponent!!, infoInOut.user,
            activityInfoProvider, mLauncherActivityInfoCachingLogic, usePkgIcon, useLowResIcon)
        applyCacheEntry(entry, infoInOut)
    }

    /**
     * Fill in `infoInOut` with the corresponding icon and label.
     */
    @Synchronized
    fun getTitleAndIconForApp(infoInOut: PackageItemInfo, useLowResIcon: Boolean) {
        val entry = getEntryForPackageLocked(
            infoInOut.packageName, infoInOut.user, useLowResIcon)
        applyCacheEntry(entry, infoInOut)
    }

    protected open fun applyCacheEntry(entry: CacheEntry, info: ItemInfoWithIcon) {
        info.title = Utilities.trim(entry.title)
        info.contentDescription = entry.contentDescription
        info.applyFrom(if (entry.icon == null) getDefaultIcon(info.user) else entry)
    }

    @JvmOverloads
    fun getFullResIcon(info: LauncherActivityInfo, flattenDrawable: Boolean = true): Drawable? =
        mIconProvider.getIcon(info, mIconDpi, flattenDrawable)

    override fun getIconSystemState(packageName: String): String =
        mIconProvider.getSystemStateForPackage(mSystemState, packageName) +
            ",flags_asi:" + BaseFlags.APP_SEARCH_IMPROVEMENTS.get()

    abstract class IconLoadRequest internal constructor(handler: Handler, endRunnable: Runnable) :
        HandlerRunnable(handler, endRunnable)

    /**
     * Interface for receiving itemInfo with high-res icon.
     */
    fun interface ItemInfoUpdateReceiver {
        fun reapplyItemInfo(info: ItemInfoWithIcon)
    }

    companion object {
        private const val TAG = "Launcher.IconCache"
    }
}
