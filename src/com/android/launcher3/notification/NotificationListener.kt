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

package com.android.launcher3.notification

import android.app.Notification
import android.app.NotificationChannel
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.util.Log
import android.util.Pair
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.IntSet
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.util.SecureSettingsObserver
import com.android.launcher3.util.SecureSettingsObserver.Companion.newNotificationSettingsObserver

/**
 * A [NotificationListenerService] that sends updates to its
 * [NotificationsChangedListener] when notifications are posted or canceled,
 * as well and when this service first connects. An instance of NotificationListener,
 * and its methods for getting notifications, can be obtained via [getInstanceIfConnected].
 */
open class NotificationListener : NotificationListenerService() {

    private val mTempRanking = Ranking()
    /** Maps groupKey's to the corresponding group of notifications.  */
    private val mNotificationGroupMap: MutableMap<String, NotificationGroup> = HashMap()
    /** Maps keys to their corresponding current group key  */
    private val mNotificationGroupKeyMap: MutableMap<String, String?> = HashMap()

    /** The last notification key that was dismissed from launcher UI  */
    private var mLastKeyDismissedByLauncher: String? = null

    private var mNotificationDotsObserver: SecureSettingsObserver? = null

    private val mWorkerCallback = Handler.Callback { message ->
        when (message.what) {
            MSG_NOTIFICATION_POSTED ->
                mUiHandler.obtainMessage(message.what, message.obj).sendToTarget()
            MSG_NOTIFICATION_REMOVED ->
                mUiHandler.obtainMessage(message.what, message.obj).sendToTarget()
            MSG_NOTIFICATION_FULL_REFRESH -> {
                var active: List<StatusBarNotification>?
                if (sIsConnected) {
                    try {
                        active = filterNotifications(getActiveNotifications())
                    } catch (ex: SecurityException) {
                        Log.e(TAG, "SecurityException: failed to fetch notifications")
                        active = ArrayList()
                    }
                } else {
                    active = ArrayList()
                }

                mUiHandler.obtainMessage(message.what, active).sendToTarget()
            }
        }
        true
    }

    private val mUiCallback = Handler.Callback { message ->
        when (message.what) {
            MSG_NOTIFICATION_POSTED -> sNotificationsChangedListener?.let { listener ->
                val msg = message.obj as NotificationPostedMsg
                listener.onNotificationPosted(msg.packageUserKey,
                    msg.notificationKey, msg.shouldBeFilteredOut)
            }
            MSG_NOTIFICATION_REMOVED -> sNotificationsChangedListener?.let { listener ->
                @Suppress("UNCHECKED_CAST")
                val pair = message.obj as Pair<PackageUserKey, NotificationKeyData>
                listener.onNotificationRemoved(pair.first, pair.second)
            }
            MSG_NOTIFICATION_FULL_REFRESH -> sNotificationsChangedListener?.let { listener ->
                @Suppress("UNCHECKED_CAST")
                listener.onNotificationFullRefresh(message.obj as List<StatusBarNotification>?)
            }
        }
        true
    }

    private val mWorkerHandler: Handler = Handler(MODEL_EXECUTOR.looper, mWorkerCallback)
    private val mUiHandler: Handler = Handler(Looper.getMainLooper(), mUiCallback)

    init {
        sNotificationListenerInstance = this
    }

    override fun onCreate() {
        super.onCreate()
        sIsCreated = true
    }

    override fun onDestroy() {
        super.onDestroy()
        sIsCreated = false
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        sIsConnected = true

        val observer = newNotificationSettingsObserver(this) { enabled ->
            onNotificationSettingsChanged(enabled)
        }
        mNotificationDotsObserver = observer
        observer.register()
        observer.dispatchOnChange()

        onNotificationFullRefresh()
    }

    private fun onNotificationSettingsChanged(areNotificationDotsEnabled: Boolean) {
        if (!areNotificationDotsEnabled && sIsConnected) {
            requestUnbind()
        }
    }

    private fun onNotificationFullRefresh() {
        mWorkerHandler.obtainMessage(MSG_NOTIFICATION_FULL_REFRESH).sendToTarget()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        sIsConnected = false
        // This method sometimes gets called without ever being connected.
        mNotificationDotsObserver?.unregister()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) {
            // There is a bug in platform where we can get a null notification; just ignore it.
            return
        }
        mWorkerHandler.obtainMessage(MSG_NOTIFICATION_POSTED, NotificationPostedMsg(sbn))
            .sendToTarget()
        sStatusBarNotificationsChangedListener?.onNotificationPosted(sbn)
    }

    /**
     * An object containing data to send to MSG_NOTIFICATION_POSTED targets.
     */
    private inner class NotificationPostedMsg(sbn: StatusBarNotification) {
        val packageUserKey: PackageUserKey = PackageUserKey.fromNotification(sbn)
        val notificationKey: NotificationKeyData = NotificationKeyData.fromNotification(sbn)
        val shouldBeFilteredOut: Boolean = shouldBeFilteredOut(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (sbn == null) {
            // There is a bug in platform where we can get a null notification; just ignore it.
            return
        }
        val packageUserKeyAndNotificationKey = Pair(PackageUserKey.fromNotification(sbn),
            NotificationKeyData.fromNotification(sbn))
        mWorkerHandler.obtainMessage(MSG_NOTIFICATION_REMOVED, packageUserKeyAndNotificationKey)
            .sendToTarget()
        sStatusBarNotificationsChangedListener?.onNotificationRemoved(sbn)

        val notificationGroup = mNotificationGroupMap[sbn.groupKey]
        val key = sbn.key
        if (notificationGroup != null) {
            notificationGroup.removeChildKey(key)
            if (notificationGroup.isEmpty) {
                if (key == mLastKeyDismissedByLauncher) {
                    // Only cancel the group notification if launcher dismissed the last child.
                    cancelNotification(notificationGroup.groupSummaryKey)
                }
                mNotificationGroupMap.remove(sbn.groupKey)
            }
        }
        if (key == mLastKeyDismissedByLauncher) {
            mLastKeyDismissedByLauncher = null
        }
    }

    fun cancelNotificationFromLauncher(key: String) {
        mLastKeyDismissedByLauncher = key
        cancelNotification(key)
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) {
        super.onNotificationRankingUpdate(rankingMap)
        if (rankingMap == null) return
        val keys = rankingMap.orderedKeys
        for (sbn in getActiveNotifications(keys)) {
            updateGroupKeyIfNecessary(sbn)
        }
    }

    private fun updateGroupKeyIfNecessary(sbn: StatusBarNotification) {
        val childKey = sbn.key
        val oldGroupKey = mNotificationGroupKeyMap[childKey]
        val newGroupKey: String? = sbn.groupKey
        if (oldGroupKey == null || oldGroupKey != newGroupKey) {
            // The group key has changed.
            mNotificationGroupKeyMap[childKey] = newGroupKey
            if (oldGroupKey != null && mNotificationGroupMap.containsKey(oldGroupKey)) {
                // Remove the child key from the old group.
                val oldGroup = mNotificationGroupMap[oldGroupKey]!!
                oldGroup.removeChildKey(childKey)
                if (oldGroup.isEmpty) {
                    mNotificationGroupMap.remove(oldGroupKey)
                }
            }
        }
        if (sbn.isGroup && newGroupKey != null) {
            // Maintain group info so we can cancel the summary when the last child is canceled.
            var notificationGroup = mNotificationGroupMap[newGroupKey]
            if (notificationGroup == null) {
                notificationGroup = NotificationGroup()
                mNotificationGroupMap[newGroupKey] = notificationGroup
            }
            val isGroupSummary = (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
            if (isGroupSummary) {
                notificationGroup.groupSummaryKey = childKey
            } else {
                notificationGroup.addChildKey(childKey)
            }
        }
    }

    /** This makes a potentially expensive binder call and should be run on a background thread.  */
    fun getNotificationsForKeys(keys: List<NotificationKeyData>): List<StatusBarNotification> {
        val notifications: Array<StatusBarNotification>? =
            getActiveNotifications(NotificationKeyData.extractKeysOnly(keys).toTypedArray())
        return notifications?.asList() ?: emptyList()
    }

    /**
     * Filter out notifications that don't have an intent
     * or are headers for grouped notifications.
     *
     * @see shouldBeFilteredOut
     */
    private fun filterNotifications(
        notifications: Array<StatusBarNotification>?
    ): List<StatusBarNotification>? {
        if (notifications == null) return null
        val removedNotifications = IntSet()
        for (i in notifications.indices) {
            if (shouldBeFilteredOut(notifications[i])) {
                removedNotifications.add(i)
            }
        }
        val filteredNotifications: MutableList<StatusBarNotification> = ArrayList(
            notifications.size - removedNotifications.size())
        for (i in notifications.indices) {
            if (!removedNotifications.contains(i)) {
                filteredNotifications.add(notifications[i])
            }
        }
        return filteredNotifications
    }

    private fun shouldBeFilteredOut(sbn: StatusBarNotification): Boolean {
        val notification = sbn.notification

        updateGroupKeyIfNecessary(sbn)

        currentRanking.getRanking(sbn.key, mTempRanking)
        if (!mTempRanking.canShowBadge()) {
            return true
        }
        if (mTempRanking.channel.id == NotificationChannel.DEFAULT_CHANNEL_ID) {
            // Special filtering for the default, legacy "Miscellaneous" channel.
            if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) {
                return true
            }
        }

        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE)
        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT)
        val missingTitleAndText = TextUtils.isEmpty(title) && TextUtils.isEmpty(text)
        val isGroupHeader = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        return isGroupHeader || missingTitleAndText
    }

    interface NotificationsChangedListener {
        fun onNotificationPosted(
            postedPackageUserKey: PackageUserKey?,
            notificationKey: NotificationKeyData, shouldBeFilteredOut: Boolean
        )

        fun onNotificationRemoved(
            removedPackageUserKey: PackageUserKey?,
            notificationKey: NotificationKeyData
        )

        fun onNotificationFullRefresh(activeNotifications: List<StatusBarNotification>?)
    }

    interface StatusBarNotificationsChangedListener {
        fun onNotificationPosted(sbn: StatusBarNotification)
        fun onNotificationRemoved(sbn: StatusBarNotification)
    }

    companion object {
        const val TAG = "NotificationListener"

        private const val MSG_NOTIFICATION_POSTED = 1
        private const val MSG_NOTIFICATION_REMOVED = 2
        private const val MSG_NOTIFICATION_FULL_REFRESH = 3

        private var sNotificationListenerInstance: NotificationListener? = null
        private var sNotificationsChangedListener: NotificationsChangedListener? = null
        private var sStatusBarNotificationsChangedListener: StatusBarNotificationsChangedListener? =
            null
        private var sIsConnected = false
        private var sIsCreated = false

        @JvmStatic
        fun getInstanceIfConnected(): NotificationListener? =
            if (sIsConnected) sNotificationListenerInstance else null

        @JvmStatic
        fun setNotificationsChangedListener(listener: NotificationsChangedListener?) {
            sNotificationsChangedListener = listener

            val notificationListener = getInstanceIfConnected()
            if (notificationListener != null) {
                notificationListener.onNotificationFullRefresh()
            } else if (!sIsCreated && sNotificationsChangedListener != null) {
                // User turned off dots globally, so we unbound this service;
                // tell the listener that there are no notifications to remove dots.
                sNotificationsChangedListener!!.onNotificationFullRefresh(emptyList())
            }
        }

        @JvmStatic
        fun setStatusBarNotificationsChangedListener(
            listener: StatusBarNotificationsChangedListener?
        ) {
            sStatusBarNotificationsChangedListener = listener
        }

        @JvmStatic
        fun removeNotificationsChangedListener() {
            sNotificationsChangedListener = null
        }

        @JvmStatic
        fun removeStatusBarNotificationsChangedListener() {
            sStatusBarNotificationsChangedListener = null
        }
    }
}
