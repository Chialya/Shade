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

import android.service.notification.StatusBarNotification
import android.util.Log
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.dot.DotInfo
import com.android.launcher3.model.WidgetItem
import com.android.launcher3.notification.NotificationKeyData
import com.android.launcher3.notification.NotificationListener
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.util.ShortcutUtil
import com.android.launcher3.widget.WidgetListRowEntry
import java.util.function.Predicate

/**
 * Provides data for the popup menu that appears after long-clicking on apps.
 */
open class PopupDataProvider(private val mLauncher: Launcher) :
    NotificationListener.NotificationsChangedListener {

    /** Maps launcher activity components to a count of how many shortcuts they have.  */
    private var mDeepShortcutMap = HashMap<ComponentKey, Int>()
    /** Maps packages to their DotInfo's .  */
    private val mPackageUserToDotInfos: MutableMap<PackageUserKey, DotInfo> = HashMap()
    /** Maps packages to their Widgets  */
    private var mAllWidgets = ArrayList<WidgetListRowEntry>()

    private var mChangeListener: PopupDataChangeListener = PopupDataChangeListener.INSTANCE

    private fun updateNotificationDots(updatedDots: Predicate<PackageUserKey>) {
        mLauncher.updateNotificationDots(updatedDots)
        mChangeListener.onNotificationDotsUpdated(updatedDots)
    }

    override fun onNotificationPosted(
        postedPackageUserKey: PackageUserKey?,
        notificationKey: NotificationKeyData, shouldBeFilteredOut: Boolean
    ) {
        val key = postedPackageUserKey!!
        val dotInfo = mPackageUserToDotInfos[key]
        val dotShouldBeRefreshed: Boolean
        if (dotInfo == null) {
            if (!shouldBeFilteredOut) {
                val newDotInfo = DotInfo()
                newDotInfo.addOrUpdateNotificationKey(notificationKey)
                mPackageUserToDotInfos[key] = newDotInfo
                dotShouldBeRefreshed = true
            } else {
                dotShouldBeRefreshed = false
            }
        } else {
            dotShouldBeRefreshed = if (shouldBeFilteredOut)
                dotInfo.removeNotificationKey(notificationKey)
            else
                dotInfo.addOrUpdateNotificationKey(notificationKey)
            if (dotInfo.notificationKeys.isEmpty()) {
                mPackageUserToDotInfos.remove(key)
            }
        }
        if (dotShouldBeRefreshed) {
            updateNotificationDots { t -> key == t }
        }
    }

    override fun onNotificationRemoved(
        removedPackageUserKey: PackageUserKey?,
        notificationKey: NotificationKeyData
    ) {
        val key = removedPackageUserKey!!
        val oldDotInfo = mPackageUserToDotInfos[key]
        if (oldDotInfo != null && oldDotInfo.removeNotificationKey(notificationKey)) {
            if (oldDotInfo.notificationKeys.isEmpty()) {
                mPackageUserToDotInfos.remove(key)
            }
            updateNotificationDots { t -> key == t }
            trimNotifications(mPackageUserToDotInfos)
        }
    }

    override fun onNotificationFullRefresh(activeNotifications: List<StatusBarNotification>?) {
        if (activeNotifications == null) return
        // This will contain the PackageUserKeys which have updated dots.
        val updatedDots = HashMap(mPackageUserToDotInfos)
        mPackageUserToDotInfos.clear()
        for (notification in activeNotifications) {
            val packageUserKey = PackageUserKey.fromNotification(notification)
            var dotInfo = mPackageUserToDotInfos[packageUserKey]
            if (dotInfo == null) {
                dotInfo = DotInfo()
                mPackageUserToDotInfos[packageUserKey] = dotInfo
            }
            dotInfo.addOrUpdateNotificationKey(NotificationKeyData.fromNotification(notification))
        }

        // Add and remove from updatedDots so it contains the PackageUserKeys of updated dots.
        for (packageUserKey in mPackageUserToDotInfos.keys) {
            val prevDot = updatedDots[packageUserKey]
            val newDot = mPackageUserToDotInfos[packageUserKey]!!
            if (prevDot == null || prevDot.notificationCount != newDot.notificationCount) {
                updatedDots[packageUserKey] = newDot
            } else {
                // No need to update the dot if it already existed (no visual change).
                // Note that if the dot was removed entirely, we wouldn't reach this point because
                // this loop only includes active notifications added above.
                updatedDots.remove(packageUserKey)
            }
        }

        if (updatedDots.isNotEmpty()) {
            updateNotificationDots { key -> updatedDots.containsKey(key) }
        }
        trimNotifications(updatedDots)
    }

    private fun trimNotifications(updatedDots: Map<PackageUserKey, DotInfo>) {
        mChangeListener.trimNotifications(updatedDots)
    }

    fun setDeepShortcutMap(deepShortcutMapCopy: HashMap<ComponentKey, Int>) {
        mDeepShortcutMap = deepShortcutMapCopy
        if (LOGD) Log.d(TAG, "bindDeepShortcutMap: $mDeepShortcutMap")
    }

    fun getShortcutCountForItem(info: ItemInfo): Int {
        if (!ShortcutUtil.supportsDeepShortcuts(info)) {
            return 0
        }
        val component = info.targetComponent ?: return 0

        val count = mDeepShortcutMap[ComponentKey(component, info.user)]
        return count ?: 0
    }

    fun getDotInfoForItem(info: ItemInfo): DotInfo? {
        if (!ShortcutUtil.supportsShortcuts(info)) {
            return null
        }
        val dotInfo = PackageUserKey.fromItemInfo(info)?.let { mPackageUserToDotInfos[it] }
            ?: return null
        val notifications = getNotificationsForItem(info, dotInfo.notificationKeys)
        if (notifications.isEmpty()) {
            return null
        }
        return dotInfo
    }

    fun getNotificationKeysForItem(info: ItemInfo): List<NotificationKeyData> {
        val dotInfo = getDotInfoForItem(info)
        return if (dotInfo == null) emptyList()
        else getNotificationsForItem(info, dotInfo.notificationKeys)
    }

    /** This makes a potentially expensive binder call and should be run on a background thread.  */
    fun getStatusBarNotificationsForKeys(
        notificationKeys: List<NotificationKeyData>
    ): List<StatusBarNotification> {
        val notificationListener = NotificationListener.getInstanceIfConnected()
        return notificationListener?.getNotificationsForKeys(notificationKeys) ?: emptyList()
    }

    fun cancelNotification(notificationKey: String) {
        val notificationListener = NotificationListener.getInstanceIfConnected() ?: return
        notificationListener.cancelNotificationFromLauncher(notificationKey)
    }

    fun setAllWidgets(allWidgets: ArrayList<WidgetListRowEntry>) {
        mAllWidgets = allWidgets
        mChangeListener.onWidgetsBound()
    }

    fun setChangeListener(listener: PopupDataChangeListener?) {
        mChangeListener = listener ?: PopupDataChangeListener.INSTANCE
    }

    fun getAllWidgets(): ArrayList<WidgetListRowEntry> = mAllWidgets

    fun getWidgetsForPackageUser(packageUserKey: PackageUserKey): List<WidgetItem>? {
        for (entry in mAllWidgets) {
            if (entry.pkgItem.packageName == packageUserKey.mPackageName) {
                val widgets = ArrayList(entry.widgets)
                // Remove widgets not associated with the correct user.
                val iterator = widgets.iterator()
                while (iterator.hasNext()) {
                    if (iterator.next().user != packageUserKey.mUser) {
                        iterator.remove()
                    }
                }
                return if (widgets.isEmpty()) null else widgets
            }
        }
        return null
    }

    interface PopupDataChangeListener {

        fun onNotificationDotsUpdated(updatedDots: Predicate<PackageUserKey>) {}

        fun trimNotifications(updatedDots: Map<PackageUserKey, @JvmSuppressWildcards DotInfo>) {}

        fun onWidgetsBound() {}

        companion object {
            @JvmField
            val INSTANCE: PopupDataChangeListener = object : PopupDataChangeListener {}
        }
    }

    companion object {
        private const val LOGD = false
        private const val TAG = "PopupDataProvider"

        /**
         * Returns a list of notifications that are relevant to given ItemInfo.
         */
        @JvmStatic
        fun getNotificationsForItem(
            info: ItemInfo, notifications: List<NotificationKeyData>
        ): List<NotificationKeyData> {
            val shortcutId = ShortcutUtil.getShortcutIdIfPinnedShortcut(info)
                ?: return notifications
            val personKeys = ShortcutUtil.getPersonKeysIfPinnedShortcut(info)
            return notifications.filter { notification ->
                if (notification.shortcutId != null) {
                    return@filter notification.shortcutId == shortcutId
                }
                if (notification.personKeysFromNotification.isNotEmpty()) {
                    return@filter notification.personKeysFromNotification.contentEquals(personKeys)
                }
                false
            }
        }
    }
}
