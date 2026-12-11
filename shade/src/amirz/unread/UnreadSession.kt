package amirz.unread

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.text.format.DateUtils
import android.view.View
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.notification.NotificationListenerProxy
import com.android.launcher3.util.Executors.createAndStartNewLooper
import amirz.unread.calendar.DateBroadcastReceiver
import amirz.unread.media.MediaListener
import amirz.unread.notifications.HideTracker
import amirz.unread.notifications.NotificationList
import amirz.unread.notifications.NotificationRanker
import amirz.unread.notifications.ParsedNotification
import amirz.unread.notifications.PendingIntentSender
import kotlin.math.max

class UnreadSession private constructor(private val mAppContext: Context) {
    private val mUpdateListeners: MutableSet<OnUpdateListener> = HashSet()
    private val mSender = PendingIntentSender()
    private val mWorkerHandler = Handler(UNREAD_LOOPER)
    private val mUiHandler = Handler(Looper.getMainLooper())
    private val mLoadText = Runnable { loadEvent() }
    private val mLoadTextOnWorker = Runnable {
        // Collect all callbacks so we do not do excessive work but are always up to date.
        mWorkerHandler.removeCallbacks(mLoadText)
        mWorkerHandler.post(mLoadText)
    }

    private val mRanker: NotificationRanker
    private val mMedia: MediaListener
    private val mDateReceiver: DateBroadcastReceiver
    private val mBatteryReceiver: BatteryBroadcastReceiver

    private var mEvent = UnreadEvent()

    fun interface OnUpdateListener {
        fun onUpdateAvailable()
    }

    init {
        val notificationList = NotificationList(
            HideTracker(mAppContext), mWorkerHandler, mLoadTextOnWorker)
        mRanker = NotificationRanker(notificationList)
        NotificationListenerProxy.INSTANCE.add(notificationList)
        mMedia = MediaListener(mAppContext, mWorkerHandler, mLoadTextOnWorker,
            notificationList, mSender)
        mDateReceiver = DateBroadcastReceiver(mLoadTextOnWorker)
        mBatteryReceiver = BatteryBroadcastReceiver(mAppContext, mLoadTextOnWorker)
    }

    fun onCreate() {
        mWorkerHandler.post { mMedia.onCreate() }
    }

    fun onResume(context: Context) {
        mDateReceiver.onResume(context)
        mBatteryReceiver.onResume(context)

        // Always reload on resume.
        mLoadTextOnWorker.run()
    }

    fun onPause(context: Context) {
        mDateReceiver.onPause(context)
        mBatteryReceiver.onPause(context)
    }

    fun onDestroy() {
        mWorkerHandler.post { mMedia.onDestroy() }
    }

    fun addUpdateListener(listener: OnUpdateListener) {
        mUpdateListeners.add(listener)
    }

    fun removeUpdateListener(listener: OnUpdateListener) {
        mUpdateListeners.remove(listener)
    }

    fun forceUpdate() {
        mLoadTextOnWorker.run()
    }

    fun getEvent(): UnreadEvent = mEvent

    /**
     * Load the latest mEvent on the current thread and then updates the main thread.
     * Should only be called from a background thread.
     */
    private fun loadEvent() {
        val event = UnreadEvent()
        val textList = event.text
        textList.clear()

        // 1. Important notifications.
        val ranked = mRanker.getBestNotification()
        if (ranked != null && ranked.important) {
            extractNotification(ranked.sbn, event)
        }
        // 2. Playing media.
        else if (mMedia.isPausedOrPlaying()) {
            textList.add(mMedia.getTitle().toString())
            val artist = mMedia.getArtist()
            if (TextUtils.isEmpty(artist)) {
                textList.add(getApp(mMedia.getPackage()).toString())
            } else {
                textList.add(artist.toString())
                val album = mMedia.getAlbum()
                if (!TextUtils.isEmpty(album) && !textList.contains(album.toString())) {
                    textList.add(album.toString())
                }
            }
            event.onClickListener = mMedia
            event.onLongClickListener = View.OnLongClickListener { mMedia.open(it) }
        }
        // 3. Less important notifications.
        else if (ranked != null) {
            extractNotification(ranked.sbn, event)
        }
        // 4. Battery charging (less than 100%) with date below.
        else if (mBatteryReceiver.isCharging()) {
            val lvl = mBatteryReceiver.getLevel()
            if (lvl < 100) {
                textList.add(mAppContext.getString(
                    R.string.shadespace_text_charging, mBatteryReceiver.getLevel()))
                textList.add(DateUtils.formatDateTime(mAppContext, System.currentTimeMillis(),
                    DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE))
                event.onClickListener = View.OnClickListener { v ->
                    Launcher.getLauncher(v.context)
                        .startActivitySafely(v, BATTERY_INTENT, null, null)
                }
            }
        }

        // Commit to new event.
        mEvent = event

        // Then update the UI on the UI thread.
        val timeSinceClick = System.currentTimeMillis() - mSender.lastClick
        val delay = max(0L, NOTIF_UPDATE_DELAY - timeSinceClick)
        mUiHandler.postDelayed({
            for (listener in mUpdateListeners) {
                listener.onUpdateAvailable()
            }
        }, delay)
    }

    private fun stripDot(input: String): String =
        if (input.length > 1 && input.endsWith(".") && !input.endsWith("..")) {
            input.substring(0, input.length - 1)
        } else {
            input
        }

    private fun extractNotification(sbn: StatusBarNotification, event: UnreadEvent) {
        val textList = event.text
        val parsed = ParsedNotification(mAppContext, sbn)

        // Body on top if it is not empty.
        if (!TextUtils.isEmpty(parsed.body)) {
            textList.add(stripDot(parsed.body))
        }

        // Then the title split into segments.
        for (i in parsed.splitTitle.indices.reversed()) {
            if (!TextUtils.isEmpty(parsed.splitTitle[i])) {
                textList.add(stripDot(parsed.splitTitle[i]))
            }
        }

        // Finally, the app's title.
        val app = getApp(parsed.pkg).toString()
        if (!textList.contains(app)) {
            textList.add(app)
        }

        event.onClickListener = mSender.onClickNotification(parsed.pi)
    }

    private fun getApp(packageName: String): CharSequence {
        val pm = mAppContext.packageManager
        try {
            return pm.getApplicationLabel(
                pm.getApplicationInfo(packageName, PackageManager.GET_META_DATA))
        } catch (ignored: PackageManager.NameNotFoundException) {
        }
        return packageName
    }

    companion object {
        private const val NOTIF_UPDATE_DELAY = 750L
        private val BATTERY_INTENT = Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
        private val UNREAD_LOOPER: Looper = createAndStartNewLooper("unread")

        @SuppressLint("StaticFieldLeak")
        private var sInstance: UnreadSession? = null

        @JvmStatic
        @Synchronized
        fun getInstance(context: Context): UnreadSession =
            sInstance ?: UnreadSession(context.applicationContext).also { sInstance = it }
    }
}
