/*
 * Copyright (C) 2017 The Android Open Source Project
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

import android.annotation.TargetApi
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.LauncherApps.PinItemRequest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.UserHandle
import com.android.launcher3.LauncherAppState
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.compat.ShortcutConfigActivityInfo.ShortcutConfigActivityInfoVO
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.PackageUserKey

@TargetApi(26)
abstract class LauncherAppsCompatVO internal constructor(context: Context) :
    LauncherAppsCompatVL(context) {

    override fun getApplicationInfo(packageName: String?, flags: Int, user: UserHandle?): ApplicationInfo? {
        return try {
            val info = mLauncherApps.getApplicationInfo(packageName!!, flags, user!!)
            if ((info.flags and ApplicationInfo.FLAG_INSTALLED) == 0 || !info.enabled) null
            else info
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    override fun getCustomShortcutActivityList(
        packageUser: PackageUserKey?
    ): List<ShortcutConfigActivityInfo> {
        val result: MutableList<ShortcutConfigActivityInfo> = ArrayList()
        val myUser = Process.myUserHandle()

        val users: List<UserHandle?>
        val packageName: String?
        if (packageUser == null) {
            users = UserManagerCompat.getInstance(mContext).userProfiles
            packageName = null
        } else {
            val list = ArrayList<UserHandle?>(1)
            list.add(packageUser.mUser)
            users = list
            packageName = packageUser.mPackageName
        }
        for (user in users) {
            val ignoreTargetSdk = myUser == user
            val activities = mLauncherApps.getShortcutConfigActivityList(packageName, user!!)
            for (activityInfo in activities) {
                if (ignoreTargetSdk || activityInfo.applicationInfo.targetSdkVersion >=
                    Build.VERSION_CODES.O) {
                    result.add(ShortcutConfigActivityInfoVO(activityInfo))
                }
            }
        }

        return result
    }

    companion object {
        /**
         * request.accept() will initiate the following flow:
         *      -> go-to-system-process for actual processing (a)
         *      -> callback-to-launcher on UI thread (b)
         *      -> post callback on the worker thread (c)
         *      -> Update model and unpin (in system) any shortcut not in out model. (d)
         *
         * Note that (b) will take at-least one frame as it involves posting callback from binder
         * thread to UI thread.
         * If (d) happens before we add this shortcut to our model, we will end up unpinning
         * the shortcut in the system.
         * Here its the caller's responsibility to add the newly created WorkspaceItemInfo immediately
         * to the model (which may involves a single post-to-worker-thread). That will guarantee
         * that (d) happens after model is updated.
         */
        @JvmStatic
        fun createWorkspaceItemFromPinItemRequest(
            context: Context, request: PinItemRequest?, acceptDelay: Long
        ): WorkspaceItemInfo? {
            if (request != null &&
                request.requestType == PinItemRequest.REQUEST_TYPE_SHORTCUT &&
                request.isValid) {

                if (acceptDelay <= 0) {
                    if (!request.accept()) {
                        return null
                    }
                } else {
                    // Block the worker thread until the accept() is called.
                    MODEL_EXECUTOR.execute {
                        try {
                            Thread.sleep(acceptDelay)
                        } catch (e: InterruptedException) {
                            // Ignore
                        }
                        if (request.isValid) {
                            request.accept()
                        }
                    }
                }

                val si = request.shortcutInfo!!
                val info = WorkspaceItemInfo(si, context)
                // Apply the unbadged icon and fetch the actual icon asynchronously.
                val li = LauncherIcons.obtain(context)
                info.applyFrom(li.createShortcutIcon(si, false /* badged */))
                li.recycle()
                LauncherAppState.getInstance(context).model
                    .updateAndBindWorkspaceItem(info, si)
                return info
            } else {
                return null
            }
        }

        @JvmStatic
        fun getPinItemRequest(intent: Intent): PinItemRequest? =
            intent.getParcelableExtra(LauncherApps.EXTRA_PIN_ITEM_REQUEST,
                PinItemRequest::class.java)
    }
}
