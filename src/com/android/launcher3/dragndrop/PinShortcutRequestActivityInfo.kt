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
package com.android.launcher3.dragndrop

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.LauncherApps.PinItemRequest
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable
import android.os.Process
import com.android.launcher3.FastBitmapDrawable
import com.android.launcher3.LauncherAnimUtils
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherSettings
import com.android.launcher3.R
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.compat.LauncherAppsCompatVO
import com.android.launcher3.compat.ShortcutConfigActivityInfo
import com.android.launcher3.icons.IconCache

/**
 * Extension of ShortcutConfigActivityInfo to be used in the confirmation prompt for pin item
 * request.
 */
internal class PinShortcutRequestActivityInfo(
    private val mRequest: PinItemRequest,
    private val mContext: Context
) : ShortcutConfigActivityInfo(
    ComponentName(mRequest.shortcutInfo!!.getPackage(), DUMMY_COMPONENT_CLASS),
    mRequest.shortcutInfo!!.userHandle
) {

    private val mInfo: ShortcutInfo = mRequest.shortcutInfo!!

    override val itemType: Int
        get() = LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT

    override fun getLabel(pm: PackageManager): CharSequence? = mInfo.shortLabel

    override fun getFullResIcon(cache: IconCache): Drawable? {
        var d = mContext.getSystemService(LauncherApps::class.java)
            .getShortcutIconDrawable(mInfo, LauncherAppState.getIDP(mContext).fillResIconDpi)
        if (d == null) {
            d = FastBitmapDrawable(cache.getDefaultIcon(Process.myUserHandle()))
        }
        return d
    }

    override fun createWorkspaceItemInfo(): WorkspaceItemInfo? {
        // Total duration for the drop animation to complete.
        val duration: Long =
            mContext.resources.getInteger(R.integer.config_dropAnimMaxDuration) +
                    LauncherAnimUtils.SPRING_LOADED_EXIT_DELAY.toLong() +
                    LauncherAnimUtils.SPRING_LOADED_TRANSITION_MS.toLong()
        // Delay the actual accept() call until the drop animation is complete.
        return LauncherAppsCompatVO.createWorkspaceItemFromPinItemRequest(
            mContext, mRequest, duration)
    }

    override fun startConfigActivity(activity: Activity, requestCode: Int): Boolean = false

    override val isPersistable: Boolean
        get() = false

    companion object {
        // Class name used in the target component, such that it will never represent an
        // actual existing class.
        private const val DUMMY_COMPONENT_CLASS = "pinned-shortcut"
    }
}
