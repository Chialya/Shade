package com.android.launcher3.notification

import android.service.notification.StatusBarNotification
import com.android.launcher3.util.PackageUserKey

open class NotificationListenerProxy private constructor() :
    HashSet<NotificationListener.NotificationsChangedListener>(),
    NotificationListener.NotificationsChangedListener {

    override fun onNotificationPosted(
        postedPackageUserKey: PackageUserKey?,
        notificationKey: NotificationKeyData,
        shouldBeFilteredOut: Boolean
    ) {
        for (listener in this) {
            listener.onNotificationPosted(postedPackageUserKey, notificationKey, shouldBeFilteredOut)
        }
    }

    override fun onNotificationRemoved(
        removedPackageUserKey: PackageUserKey?,
        notificationKey: NotificationKeyData
    ) {
        for (listener in this) {
            listener.onNotificationRemoved(removedPackageUserKey, notificationKey)
        }
    }

    override fun onNotificationFullRefresh(activeNotifications: List<StatusBarNotification>?) {
        for (listener in this) {
            listener.onNotificationFullRefresh(activeNotifications)
        }
    }

    companion object {
        @JvmField
        val INSTANCE = NotificationListenerProxy()
    }
}
