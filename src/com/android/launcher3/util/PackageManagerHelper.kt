/*
 * Copyright (C) 2016 The Android Open Source Project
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
package com.android.launcher3.util

import android.app.AppOpsManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.NameNotFoundException
import android.content.res.Resources
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PatternMatcher
import android.os.UserHandle
import android.text.TextUtils
import android.util.Log
import android.util.Pair
import android.widget.Toast
import com.android.launcher3.AppInfo
import com.android.launcher3.ItemInfo
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.PendingAddItemInfo
import com.android.launcher3.PromiseAppInfo
import com.android.launcher3.R
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.compat.LauncherAppsCompat
import java.net.URISyntaxException

/**
 * Utility methods using package manager
 */
open class PackageManagerHelper(private val mContext: Context) {

    private val mPm: PackageManager = mContext.packageManager
    private val mLauncherApps: LauncherAppsCompat = LauncherAppsCompat.getInstance(mContext)

    /**
     * Returns true if the app can possibly be on the SDCard. This is just a workaround and doesn't
     * guarantee that the app is on SD card.
     */
    fun isAppOnSdcard(packageName: String?, user: UserHandle?): Boolean {
        val info = mLauncherApps.getApplicationInfo(
            packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES, user)
        return info != null && info.flags and ApplicationInfo.FLAG_EXTERNAL_STORAGE != 0
    }

    /**
     * Returns whether the target app is suspended for a given user as per
     * [android.app.admin.DevicePolicyManager.isPackageSuspended].
     */
    fun isAppSuspended(packageName: String?, user: UserHandle?): Boolean {
        val info = mLauncherApps.getApplicationInfo(packageName, 0, user)
        return info != null && isAppSuspended(info)
    }

    val isSafeMode: Boolean
        get() = mContext.packageManager.isSafeMode

    fun getAppLaunchIntent(pkg: String?, user: UserHandle?): Intent? {
        val activities = mLauncherApps.getActivityList(pkg, user)
        return if (activities.isEmpty()) null else AppInfo.makeLaunchIntent(activities[0])
    }

    /**
     * Returns true if {@param srcPackage} has the permission required to start the activity from
     * {@param intent}. If {@param srcPackage} is null, then the activity should not need
     * any permissions
     */
    fun hasPermissionForActivity(intent: Intent, srcPackage: String?): Boolean {
        val target = mPm.resolveActivity(intent, 0)
            ?: // Not a valid target
            return false
        if (TextUtils.isEmpty(target.activityInfo.permission)) {
            // No permission is needed
            return true
        }
        if (srcPackage == null || TextUtils.isEmpty(srcPackage)) {
            // The activity requires some permission but there is no source.
            return false
        }

        // Source does not have sufficient permissions.
        if (mPm.checkPermission(target.activityInfo.permission, srcPackage) !=
            PackageManager.PERMISSION_GRANTED) {
            return false
        }

        // On M and above also check AppOpsManager for compatibility mode permissions.
        if (TextUtils.isEmpty(AppOpsManager.permissionToOp(target.activityInfo.permission))) {
            // There is no app-op for this permission, which could have been disabled.
            return true
        }

        // There is no direct way to check if the app-op is allowed for a particular app. Since
        // app-op is only enabled for apps running in compatibility mode, simply block such apps.
        try {
            return mPm.getApplicationInfo(srcPackage, 0).targetSdkVersion >= Build.VERSION_CODES.M
        } catch (e: NameNotFoundException) {
        }

        return false
    }

    fun getMarketIntent(packageName: String?): Intent {
        return Intent(Intent.ACTION_VIEW)
            .setData(Uri.Builder()
                .scheme("market")
                .authority("details")
                .appendQueryParameter("id", packageName)
                .build())
            .putExtra(Intent.EXTRA_REFERRER, Uri.Builder().scheme("android-app")
                .authority(mContext.packageName).build())
    }

    /**
     * Starts the details activity for `info`
     */
    fun startDetailsActivityForInfo(info: ItemInfo, sourceBounds: Rect?, opts: Bundle?) {
        if (info is PromiseAppInfo) {
            mContext.startActivity(info.getMarketIntent(mContext))
            return
        }
        var componentName: ComponentName? = null
        if (info is AppInfo) {
            componentName = info.componentName
        } else if (info is WorkspaceItemInfo) {
            componentName = info.getTargetComponent()
        } else if (info is PendingAddItemInfo) {
            componentName = info.componentName
        } else if (info is LauncherAppWidgetInfo) {
            componentName = info.providerName
        }
        if (componentName != null) {
            try {
                mLauncherApps.showAppDetailsForProfile(
                    componentName, info.user, sourceBounds, opts)
            } catch (e: SecurityException) {
                Toast.makeText(mContext, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
                Log.e(TAG, "Unable to launch settings", e)
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(mContext, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
                Log.e(TAG, "Unable to launch settings", e)
            }
        }
    }

    companion object {
        private const val TAG = "PackageManagerHelper"

        /**
         * Returns whether an application is suspended as per
         * [android.app.admin.DevicePolicyManager.isPackageSuspended].
         */
        @JvmStatic
        fun isAppSuspended(info: ApplicationInfo): Boolean {
            return info.flags and ApplicationInfo.FLAG_SUSPENDED != 0
        }

        /**
         * Creates a new market search intent.
         */
        @JvmStatic
        fun getMarketSearchIntent(context: Context, query: String?): Intent {
            try {
                val intent = Intent.parseUri(context.getString(R.string.market_search_intent), 0)
                if (!TextUtils.isEmpty(query)) {
                    intent.data = intent.data!!.buildUpon().appendQueryParameter("q", query).build()
                }
                return intent
            } catch (e: URISyntaxException) {
                throw RuntimeException(e)
            }
        }

        @JvmStatic
        fun getStyleWallpapersIntent(context: Context): Intent {
            return Intent(Intent.ACTION_SET_WALLPAPER).setComponent(
                ComponentName(context.getString(R.string.wallpaper_picker_package),
                    "com.android.customization.picker.CustomizationPickerActivity"))
        }

        /**
         * Creates an intent filter to listen for actions with a specific package in the data field.
         */
        @JvmStatic
        fun getPackageFilter(pkg: String?, vararg actions: String?): IntentFilter {
            val packageFilter = IntentFilter()
            for (action in actions) {
                packageFilter.addAction(action)
            }
            packageFilter.addDataScheme("package")
            packageFilter.addDataSchemeSpecificPart(pkg, PatternMatcher.PATTERN_LITERAL)
            return packageFilter
        }

        @JvmStatic
        fun isSystemApp(context: Context, intent: Intent): Boolean {
            val pm = context.packageManager
            val cn = intent.component
            var packageName: String? = null
            if (cn == null) {
                val info = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                if (info?.activityInfo != null) {
                    packageName = info.activityInfo.packageName
                }
            } else {
                packageName = cn.packageName
            }
            if (packageName == null) {
                packageName = intent.getPackage()
            }
            return if (packageName != null) {
                try {
                    val info = pm.getPackageInfo(packageName, 0)
                    val appInfo = info?.applicationInfo
                    appInfo != null && appInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
                } catch (e: NameNotFoundException) {
                    false
                }
            } else {
                false
            }
        }

        /**
         * Finds a system apk which had a broadcast receiver listening to a particular action.
         * @param action intent action used to find the apk
         * @return a pair of apk package name and the resources.
         */
        @JvmStatic
        fun findSystemApk(action: String?, pm: PackageManager): Pair<String, Resources>? {
            val intent = Intent(action)
            for (info in pm.queryBroadcastReceivers(intent, 0)) {
                if (info.activityInfo != null &&
                    info.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0) {
                    val packageName = info.activityInfo.packageName
                    try {
                        val res = pm.getResourcesForApplication(packageName)
                        return Pair.create(packageName, res)
                    } catch (e: NameNotFoundException) {
                        Log.w(TAG, "Failed to find resources for $packageName")
                    }
                }
            }
            return null
        }

        /**
         * Returns true if the intent is a valid launch intent for a launcher activity of an app.
         * This is used to identify shortcuts which are different from the ones exposed by the
         * applications' manifest file.
         *
         * @param launchIntent The intent that will be launched when the shortcut is clicked.
         */
        @JvmStatic
        fun isLauncherAppTarget(launchIntent: Intent?): Boolean {
            if (launchIntent != null &&
                Intent.ACTION_MAIN == launchIntent.action &&
                launchIntent.component != null &&
                launchIntent.categories != null &&
                launchIntent.categories.size == 1 &&
                launchIntent.hasCategory(Intent.CATEGORY_LAUNCHER) &&
                TextUtils.isEmpty(launchIntent.dataString)) {
                // An app target can either have no extra or have ItemInfo.EXTRA_PROFILE.
                val extras = launchIntent.extras
                return extras == null || extras.keySet().isEmpty()
            }
            return false
        }
    }
}
