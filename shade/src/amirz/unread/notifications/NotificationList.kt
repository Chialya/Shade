package amirz.unread.notifications

import android.app.Notification
import android.os.Handler
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import com.android.launcher3.notification.NotificationKeyData
import com.android.launcher3.notification.NotificationListener
import com.android.launcher3.util.PackageUserKey

class NotificationList(
    private val mHideTracker: HideTracker,
    private val mWorkerHandler: Handler,
    private val mOnNotificationsChanged: Runnable
) : NotificationListener.NotificationsChangedListener {
    private val mSbn: MutableSet<NotificationKeyData> = HashSet()
    private val mTempRanking = NotificationListenerService.Ranking()

    fun getMap(): Map<StatusBarNotification, Int> = getMap(Int.MIN_VALUE, true)

    fun getMap(minPriority: Int): Map<StatusBarNotification, Int> = getMap(minPriority, false)

    // Warning: Call getMap only from the worker thread, to prevent modification to mSbn.
    private fun getMap(minPriority: Int, all: Boolean): Map<StatusBarNotification, Int> {
        val nls = NotificationListener.getInstanceIfConnected() ?: return emptyMap()

        val map = nls.currentRanking
        val rankedKeys = HashMap<NotificationKeyData, Int>()
        for (n in mSbn) {
            if (map.getRanking(n.notificationKey, mTempRanking)) {
                val priority = getRankedImportance()
                if (priority >= minPriority) {
                    rankedKeys[n] = priority
                }
            }
        }

        val rankedSbn = HashMap<StatusBarNotification, Int>()
        val sbnList = nls.getNotificationsForKeys(ArrayList(rankedKeys.keys))
        for (sbn in sbnList) {
            if (map.getRanking(sbn.key, mTempRanking) && (all || !shouldBeFilteredOut(sbn))) {
                rankedSbn[sbn] = getRankedImportance()
            }
        }
        return rankedSbn
    }

    private fun shouldBeFilteredOut(sbn: StatusBarNotification): Boolean {
        if (!sbn.isClearable) {
            return true
        }
        val notification = sbn.notification
        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE)
        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT)
        val missingTitleAndText = TextUtils.isEmpty(title) && TextUtils.isEmpty(text)
        val isGroupHeader = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        return isGroupHeader || missingTitleAndText ||
                mHideTracker.allActivitiesHidden(sbn.packageName)
    }

    override fun onNotificationPosted(
        postedPackageUserKey: PackageUserKey?,
        notificationKey: NotificationKeyData,
        shouldBeFilteredOut: Boolean
    ) {
        mWorkerHandler.post {
            mSbn.add(notificationKey)
            mOnNotificationsChanged.run()
        }
    }

    override fun onNotificationRemoved(
        removedPackageUserKey: PackageUserKey?,
        notificationKey: NotificationKeyData
    ) {
        mWorkerHandler.post {
            mSbn.remove(notificationKey)
            mOnNotificationsChanged.run()
        }
    }

    override fun onNotificationFullRefresh(activeNotifications: List<StatusBarNotification>?) {
        // Ignore filtered notifications, and instead load all notifications.
        // This is called whenever the service is bound.
        mWorkerHandler.post {
            val newSbn = ArrayList<NotificationKeyData>()
            val nls = NotificationListener.getInstanceIfConnected()
            if (nls != null) {
                try {
                    for (sbn in nls.activeNotifications.orEmpty()) {
                        newSbn.add(NotificationKeyData.fromNotification(sbn))
                    }
                } catch (ignored: SecurityException) {
                    // Can throw an exception when loading another user profile.
                }
            }
            mSbn.clear()
            mSbn.addAll(newSbn)
            mOnNotificationsChanged.run()
        }
    }

    private fun getRankedImportance(): Int = mTempRanking.channel.importance
}
