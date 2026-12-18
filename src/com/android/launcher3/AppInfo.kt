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

package com.android.launcher3

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.os.Build
import android.os.Process
import android.os.UserHandle
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.PackageManagerHelper

/**
 * Represents an app in AllAppsView.
 */
open class AppInfo : ItemInfoWithIcon {

    /**
     * The intent used to start the application.
     */
    @JvmField var intent: Intent? = null

    @JvmField var componentName: ComponentName? = null

    // Section name used for indexing.
    @JvmField var sectionName: String? = ""

    constructor() {
        itemType = LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
    }

    override fun getIntent(): Intent? {
        return intent
    }

    /**
     * Must not hold the Context.
     */
    constructor(context: Context, info: LauncherActivityInfo, user: UserHandle) :
            this(info, user, UserManagerCompat.getInstance(context).isQuietModeEnabled(user))

    constructor(info: LauncherActivityInfo, user: UserHandle, quietModeEnabled: Boolean) {
        this.componentName = info.componentName
        this.container = NO_ID
        this.user = user
        intent = makeLaunchIntent(info)

        if (quietModeEnabled) {
            runtimeStatusFlags = runtimeStatusFlags or FLAG_DISABLED_QUIET_USER
        }
        updateRuntimeFlagsForActivityTarget(this, info)
    }

    constructor(info: AppInfo) : super(info) {
        componentName = info.componentName
        title = Utilities.trim(info.title)
        intent = Intent(info.intent)
        user = info.user
        runtimeStatusFlags = info.runtimeStatusFlags
    }

    override fun dumpProperties(): String {
        return super.dumpProperties() + " componentName=" + componentName
    }

    open fun makeWorkspaceItem(): WorkspaceItemInfo {
        return WorkspaceItemInfo(this)
    }

    fun toComponentKey(): ComponentKey {
        return ComponentKey(componentName, user)
    }

    override fun clone(): AppInfo {
        return AppInfo(this)
    }

    companion object {
        @JvmField
        var EMPTY_ARRAY = arrayOf<AppInfo>()

        @JvmField
        var COMPONENT_KEY_COMPARATOR: Comparator<AppInfo> = Comparator { a, b ->
            val uc = a.user.hashCode() - b.user.hashCode()
            if (uc != 0) uc else a.componentName!!.compareTo(b.componentName!!)
        }

        @JvmStatic
        fun makeLaunchIntent(info: LauncherActivityInfo): Intent {
            return makeLaunchIntent(info.componentName)
        }

        @JvmStatic
        fun makeLaunchIntent(cn: ComponentName?): Intent {
            return Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(cn)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }

        @JvmStatic
        fun updateRuntimeFlagsForActivityTarget(
            info: ItemInfoWithIcon, lai: LauncherActivityInfo
        ) {
            val appInfo = lai.applicationInfo
            if (PackageManagerHelper.isAppSuspended(appInfo)) {
                info.runtimeStatusFlags = info.runtimeStatusFlags or FLAG_DISABLED_SUSPENDED
            }
            info.runtimeStatusFlags = if (appInfo.isArchived)
                info.runtimeStatusFlags or ItemInfoWithIcon.FLAG_ARCHIVED
            else info.runtimeStatusFlags and ItemInfoWithIcon.FLAG_ARCHIVED.inv()
            info.runtimeStatusFlags = info.runtimeStatusFlags or
                    if ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0)
                        FLAG_SYSTEM_NO else FLAG_SYSTEM_YES

            if (appInfo.targetSdkVersion >= Build.VERSION_CODES.O
                && Process.myUserHandle() == lai.user
            ) {
                // The icon for a non-primary user is badged, hence it's not exactly an adaptive icon.
                info.runtimeStatusFlags = info.runtimeStatusFlags or FLAG_ADAPTIVE_ICON
            }
        }
    }
}
