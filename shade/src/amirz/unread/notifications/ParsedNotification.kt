package amirz.unread.notifications

import android.app.PendingIntent
import android.content.Context
import android.service.notification.StatusBarNotification
import com.android.launcher3.notification.NotificationInfo

class ParsedNotification(context: Context, sbn: StatusBarNotification) {
    @JvmField var pi: PendingIntent?
    @JvmField var pkg: String
    @JvmField var splitTitle: Array<String>
    @JvmField var body: String

    init {
        val notif = NotificationInfo(context, sbn)
        pi = notif.intent
        pkg = notif.packageUserKey.mPackageName!!
        val title = notif.title?.toString() ?: ""
        splitTitle = splitTitle(title)
        body = notif.text?.toString()?.trim()?.split("\n")?.get(0) ?: "" // First line
    }

    private fun splitTitle(title: String): Array<String> {
        val delimiters = arrayOf(": ", " - ", " • ")
        for (del in delimiters) {
            if (title.contains(del)) {
                return title.split(del, limit = 2).toTypedArray()
            }
        }
        return arrayOf(title)
    }
}
