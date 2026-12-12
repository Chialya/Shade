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
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.IntentSender
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserHandle
import android.util.Log
import android.widget.Toast
import com.android.launcher3.LauncherSettings
import com.android.launcher3.R
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.icons.ComponentWithLabel
import com.android.launcher3.icons.IconCache

/**
 * Wrapper class for representing a shortcut configure activity.
 */
abstract class ShortcutConfigActivityInfo protected constructor(
    private val mCn: ComponentName, private val mUser: UserHandle
) : ComponentWithLabel {

    override val component: ComponentName
        get() = mCn

    override val user: UserHandle
        get() = mUser

    open val itemType: Int
        get() = LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT

    abstract fun getFullResIcon(cache: IconCache): Drawable?

    /**
     * Return a WorkspaceItemInfo, if it can be created directly on drop, without requiring any
     * [startConfigActivity].
     */
    open fun createWorkspaceItemInfo(): WorkspaceItemInfo? = null

    open fun startConfigActivity(activity: Activity, requestCode: Int): Boolean {
        val intent = Intent(Intent.ACTION_CREATE_SHORTCUT)
            .setComponent(component)
        try {
            activity.startActivityForResult(intent, requestCode)
            return true
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(activity, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            Toast.makeText(activity, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
            Log.e(TAG, "Launcher does not have the permission to launch " + intent +
                ". Make sure to create a MAIN intent-filter for the corresponding activity " +
                "or use the exported attribute for this activity.", e)
        }
        return false
    }

    /**
     * Returns true if various properties ([getLabel], [getFullResIcon]) can be safely persisted.
     */
    open val isPersistable: Boolean
        get() = true

    @TargetApi(26)
    open class ShortcutConfigActivityInfoVO(private val mInfo: LauncherActivityInfo) :
        ShortcutConfigActivityInfo(mInfo.componentName, mInfo.user) {

        override fun getLabel(pm: PackageManager): CharSequence? = mInfo.label

        override fun getFullResIcon(cache: IconCache): Drawable? = cache.getFullResIcon(mInfo)

        override fun startConfigActivity(activity: Activity, requestCode: Int): Boolean {
            if (user == Process.myUserHandle()) {
                return super.startConfigActivity(activity, requestCode)
            }
            val `is`: IntentSender? = activity.getSystemService(LauncherApps::class.java)
                .getShortcutConfigActivityIntent(mInfo)
            return try {
                activity.startIntentSenderForResult(`is`, requestCode, null, 0, 0, 0)
                true
            } catch (e: IntentSender.SendIntentException) {
                Toast.makeText(activity, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
                false
            }
        }
    }

    companion object {
        private const val TAG = "SCActivityInfo"
    }
}
