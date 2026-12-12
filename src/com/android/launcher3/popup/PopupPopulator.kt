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

package com.android.launcher3.popup

import android.content.pm.ShortcutInfo
import android.os.Handler
import androidx.annotation.VisibleForTesting
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.notification.NotificationInfo
import com.android.launcher3.notification.NotificationKeyData
import com.android.launcher3.shortcuts.DeepShortcutManager
import com.android.launcher3.shortcuts.DeepShortcutView
import com.android.launcher3.util.PackageUserKey

/**
 * Contains logic relevant to populating a [PopupContainerWithArrow]. In particular,
 * this class determines which items appear in the container, and in what order.
 */
object PopupPopulator {

    const val MAX_SHORTCUTS = 4
    @VisibleForTesting
    const val NUM_DYNAMIC = 2
    const val MAX_SHORTCUTS_IF_NOTIFICATIONS = 2

    /**
     * Sorts shortcuts in rank order, with manifest shortcuts coming before dynamic shortcuts.
     */
    private val SHORTCUT_RANK_COMPARATOR = Comparator<ShortcutInfo> { a, b ->
        if (a.isDeclaredInManifest && !b.isDeclaredInManifest) {
            return@Comparator -1
        }
        if (!a.isDeclaredInManifest && b.isDeclaredInManifest) {
            return@Comparator 1
        }
        Integer.compare(a.rank, b.rank)
    }

    /**
     * Filters the shortcuts so that only MAX_SHORTCUTS or fewer shortcuts are retained.
     * We want the filter to include both static and dynamic shortcuts, so we always
     * include NUM_DYNAMIC dynamic shortcuts, if at least that many are present.
     *
     * @param shortcutIdToRemoveFirst An id that should be filtered out first, if any.
     * @return a subset of shortcuts, in sorted order, with size <= MAX_SHORTCUTS.
     */
    @JvmStatic
    fun sortAndFilterShortcuts(
        shortcuts: MutableList<ShortcutInfo>, shortcutIdToRemoveFirst: String?
    ): MutableList<ShortcutInfo> {
        // Remove up to one specific shortcut before sorting and doing somewhat fancy filtering.
        if (shortcutIdToRemoveFirst != null) {
            val shortcutIterator = shortcuts.iterator()
            while (shortcutIterator.hasNext()) {
                if (shortcutIterator.next().id == shortcutIdToRemoveFirst) {
                    shortcutIterator.remove()
                    break
                }
            }
        }

        shortcuts.sortWith(SHORTCUT_RANK_COMPARATOR)
        if (shortcuts.size <= MAX_SHORTCUTS) {
            return shortcuts
        }

        // The list of shortcuts is now sorted with static shortcuts followed by dynamic
        // shortcuts. We want to preserve this order, but only keep MAX_SHORTCUTS.
        val filteredShortcuts: MutableList<ShortcutInfo> = ArrayList(MAX_SHORTCUTS)
        var numDynamic = 0
        val size = shortcuts.size
        for (i in 0 until size) {
            val shortcut = shortcuts[i]
            val filteredSize = filteredShortcuts.size
            if (filteredSize < MAX_SHORTCUTS) {
                // Always add the first MAX_SHORTCUTS to the filtered list.
                filteredShortcuts.add(shortcut)
                if (shortcut.isDynamic) {
                    numDynamic++
                }
                continue
            }
            // At this point, we have MAX_SHORTCUTS already, but they may all be static.
            // If there are dynamic shortcuts, remove static shortcuts to add them.
            if (shortcut.isDynamic && numDynamic < NUM_DYNAMIC) {
                numDynamic++
                val lastStaticIndex = filteredSize - numDynamic
                filteredShortcuts.removeAt(lastStaticIndex)
                filteredShortcuts.add(shortcut)
            }
        }
        return filteredShortcuts
    }

    @JvmStatic
    fun createUpdateRunnable(
        launcher: Launcher, originalInfo: ItemInfo,
        uiHandler: Handler, container: PopupContainerWithArrow,
        shortcutViews: List<DeepShortcutView>,
        notificationKeys: List<NotificationKeyData>
    ): Runnable {
        val activity = originalInfo.targetComponent
        val user = originalInfo.user
        return Runnable {
            if (notificationKeys.isNotEmpty()) {
                val notifications = launcher.popupDataProvider
                    .getStatusBarNotificationsForKeys(notificationKeys)
                val infos: MutableList<NotificationInfo> = ArrayList(notifications.size)
                for (i in notifications.indices) {
                    val notification = notifications[i]
                    infos.add(NotificationInfo(launcher, notification))
                }
                uiHandler.post { container.applyNotificationInfos(infos) }
            }

            var shortcuts: MutableList<ShortcutInfo> = DeepShortcutManager.getInstance(launcher)
                .queryForShortcutsContainer(activity, user)
            val shortcutIdToDeDupe =
                if (notificationKeys.isEmpty()) null else notificationKeys[0].shortcutId
            shortcuts = sortAndFilterShortcuts(shortcuts, shortcutIdToDeDupe)
            var i = 0
            while (i < shortcuts.size && i < shortcutViews.size) {
                val shortcut = shortcuts[i]
                val si = WorkspaceItemInfo(shortcut, launcher)
                // Use unbadged icon for the menu.
                val li = LauncherIcons.obtain(launcher)
                si.applyFrom(li.createShortcutIcon(shortcut, false /* badged */))
                li.recycle()
                si.rank = i

                val view = shortcutViews[i]
                uiHandler.post { view.applyShortcutInfo(si, shortcut, container) }
                i++
            }

            // This ensures that mLauncher.getWidgetsForPackageUser()
            // doesn't return null (it puts all the widgets in memory).
            uiHandler.post {
                launcher.refreshAndBindWidgetsForPackageUser(
                    PackageUserKey.fromItemInfo(originalInfo))
            }
        }
    }
}
