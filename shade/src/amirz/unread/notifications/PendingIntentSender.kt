package amirz.unread.notifications

import android.app.PendingIntent
import android.view.View
import com.android.launcher3.Launcher

class PendingIntentSender {
    // Delay updates to keep the notification showing after pressing it.
    var lastClick: Long = 0
        private set

    fun onClickNotification(pi: PendingIntent?): View.OnClickListener = View.OnClickListener { v ->
        if (pi != null) {
            lastClick = System.currentTimeMillis()
            try {
                val launcher = Launcher.getLauncher(v.context)
                val b = launcher.appTransitionManager
                    .getActivityLaunchOptions(launcher, v).toBundle()
                pi.send(null, 0, null, null, null, null, b)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
