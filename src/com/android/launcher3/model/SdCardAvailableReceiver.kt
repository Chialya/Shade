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

package com.android.launcher3.model

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserHandle
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherModel
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.util.MultiHashMap
import com.android.launcher3.util.PackageManagerHelper

/**
 * Helper class to re-query app status when SD-card becomes available.
 *
 * During first load, just after reboot, some apps on sdcard might not be available immediately due
 * to some race conditions in the system. We wait for ACTION_BOOT_COMPLETED and process such
 * apps again.
 */
class SdCardAvailableReceiver(
    app: LauncherAppState,
    private val mPackages: MultiHashMap<UserHandle, String>
) : BroadcastReceiver() {

    private val mModel: LauncherModel = app.model
    private val mContext: Context = app.context

    override fun onReceive(context: Context, intent: Intent) {
        val launcherApps = LauncherAppsCompat.getInstance(context)
        val pmHelper = PackageManagerHelper(context)
        for ((user, value) in mPackages) {
            val packagesRemoved = ArrayList<String>()
            val packagesUnavailable = ArrayList<String>()
            for (pkg in HashSet(value)) {
                if (!launcherApps.isPackageEnabledForProfile(pkg, user)) {
                    if (pmHelper.isAppOnSdcard(pkg, user)) {
                        packagesUnavailable.add(pkg)
                    } else {
                        packagesRemoved.add(pkg)
                    }
                }
            }
            if (packagesRemoved.isNotEmpty()) {
                mModel.onPackagesRemoved(user, *packagesRemoved.toTypedArray())
            }
            if (packagesUnavailable.isNotEmpty()) {
                mModel.onPackagesUnavailable(
                    packagesUnavailable.toTypedArray(),
                    user, false
                )
            }
        }

        // Unregister the broadcast receiver, just in case
        mContext.unregisterReceiver(this)
    }
}
