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

package com.android.launcher3.accessibility

import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherSettings
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.R
import com.android.launcher3.notification.NotificationMainView
import com.android.launcher3.shortcuts.DeepShortcutView

/**
 * Extension of [LauncherAccessibilityDelegate] with actions specific to shortcuts in
 * deep shortcuts menu.
 */
class ShortcutMenuAccessibilityDelegate(launcher: Launcher) :
    LauncherAccessibilityDelegate(launcher) {

    init {
        mActions.put(DISMISS_NOTIFICATION, AccessibilityAction(DISMISS_NOTIFICATION,
            launcher.getText(R.string.action_dismiss_notification)))
    }

    override fun addSupportedActions(host: View, info: AccessibilityNodeInfo, fromKeyboard: Boolean) {
        if (host.parent is DeepShortcutView) {
            info.addAction(mActions.get(ADD_TO_WORKSPACE))
        } else if (host is NotificationMainView) {
            if (host.canChildBeDismissed()) {
                info.addAction(mActions.get(DISMISS_NOTIFICATION))
            }
        }
    }

    override fun performAction(host: View, item: ItemInfo, action: Int): Boolean {
        if (action == ADD_TO_WORKSPACE) {
            val parent = host.parent as? DeepShortcutView ?: return false
            val info = parent.finalInfo
            val coordinates = IntArray(2)
            val screenId = findSpaceOnWorkspace(item, coordinates)
            val onComplete = Runnable {
                mLauncher.modelWriter.addItemToDatabase(info,
                    LauncherSettings.Favorites.CONTAINER_DESKTOP,
                    screenId, coordinates[0], coordinates[1])
                val itemList = ArrayList<ItemInfo>()
                itemList.add(info)
                mLauncher.bindItems(itemList, true)
                AbstractFloatingView.closeAllOpenViews(mLauncher)
                announceConfirmation(R.string.item_added_to_workspace)
            }

            mLauncher.stateManager.goToState(NORMAL, true, onComplete)
            return true
        } else if (action == DISMISS_NOTIFICATION) {
            if (host !is NotificationMainView) {
                return false
            }
            host.onChildDismissed()
            announceConfirmation(R.string.notification_dismissed)
            return true
        }
        return false
    }

    companion object {
        private val DISMISS_NOTIFICATION = R.id.action_dismiss_notification
    }
}
