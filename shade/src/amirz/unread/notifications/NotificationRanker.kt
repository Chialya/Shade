package amirz.unread.notifications

import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat.IMPORTANCE_DEFAULT
import androidx.core.app.NotificationManagerCompat.IMPORTANCE_HIGH

class NotificationRanker(private val mNotifs: NotificationList) {

    fun getBestNotification(): RankedNotification? {
        var bestPriority = PRIORITY_AT_LEAST
        var bestPostTime = 0L
        var bestNotif: StatusBarNotification? = null
        for ((sbn, priority) in mNotifs.getMap(PRIORITY_AT_LEAST)) {
            if (priority > bestPriority ||
                    (priority == bestPriority && sbn.postTime > bestPostTime)) {
                bestPriority = priority
                bestPostTime = sbn.postTime
                bestNotif = sbn
            }
        }
        return bestNotif?.let { RankedNotification(it, bestPriority >= PRIORITY_IMPORTANT) }
    }

    class RankedNotification internal constructor(
        @JvmField val sbn: StatusBarNotification,
        @JvmField val important: Boolean
    )

    companion object {
        private const val PRIORITY_AT_LEAST = IMPORTANCE_DEFAULT
        private const val PRIORITY_IMPORTANT = IMPORTANCE_HIGH
    }
}
