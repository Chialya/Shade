/*
 * Copyright (C) 2018 The Android Open Source Project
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

package com.android.launcher3.popup

import android.app.PendingIntent
import android.app.RemoteAction
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.Toast
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.BaseDraggingActivity
import com.android.launcher3.ItemInfo
import com.android.launcher3.R
import com.android.launcher3.Utilities

open class RemoteActionShortcut(private val mAction: RemoteAction) :
    SystemShortcut<BaseDraggingActivity>(mAction.icon, mAction.title, mAction.contentDescription,
        R.id.action_remote_action_shortcut) {

    override fun getOnClickListener(
        activity: BaseDraggingActivity, itemInfo: ItemInfo
    ): View.OnClickListener? {
        return View.OnClickListener {
            AbstractFloatingView.closeAllOpenViews(activity)

            val actionIdentity = mAction.title.toString() + ", " +
                itemInfo.targetComponent!!.packageName
            try {
                if (DEBUG) Log.d(TAG, "Sending action: $actionIdentity")
                mAction.actionIntent.send(
                    activity,
                    0,
                    Intent().putExtra(
                        Intent.EXTRA_PACKAGE_NAME,
                        itemInfo.targetComponent!!.packageName),
                    PendingIntent.OnFinished { _, _, _, resultData, _ ->
                        if (DEBUG) Log.d(TAG, "Action is complete: $actionIdentity")
                        if (resultData != null && resultData.isNotEmpty()) {
                            Log.e(TAG, "Remote action returned result: " + actionIdentity +
                                " : " + resultData)
                            Toast.makeText(activity, resultData, Toast.LENGTH_SHORT).show()
                        }
                    },
                    Handler(Looper.getMainLooper()))
            } catch (e: PendingIntent.CanceledException) {
                Log.e(TAG, "Remote action canceled: $actionIdentity", e)
                Toast.makeText(activity, activity.getString(
                    R.string.remote_action_failed,
                    mAction.title),
                    Toast.LENGTH_SHORT)
                    .show()
            }
        }
    }

    override fun isLeftGroup(): Boolean = true

    companion object {
        private const val TAG = "RemoteActionShortcut"
        private val DEBUG = Utilities.IS_DEBUG_DEVICE
    }
}
