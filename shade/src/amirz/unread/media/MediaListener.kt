package amirz.unread.media

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.util.Log
import android.view.KeyEvent
import android.view.View
import com.android.launcher3.notification.NotificationListener
import amirz.unread.notifications.NotificationList
import amirz.unread.notifications.PendingIntentSender

class MediaListener(
    context: Context,
    private val mWorkerHandler: Handler,
    private val mOnChange: Runnable,
    private val mNotifs: NotificationList,
    private val mSender: PendingIntentSender
) : MediaController.Callback(), MediaSessionManager.OnActiveSessionsChangedListener,
    View.OnClickListener {

    private val mComponent = ComponentName(context, NotificationListener::class.java)
    private val mManager: MediaSessionManager =
        context.getSystemService(MediaSessionManager::class.java)
    private val mTaps = MultiClickListener(MULTI_CLICK_DELAY)

    private var mControllers: List<MediaController> = emptyList()
    private var mTracking: MediaController? = null

    init {
        mTaps.setListeners(
            MultiClickListener.OnClickListener { v, finalClick -> toggle(v, finalClick) },
            MultiClickListener.OnClickListener { v, finalClick -> next(v, finalClick) },
            MultiClickListener.OnClickListener { v, finalClick -> previous(v, finalClick) })
    }

    fun onCreate() {
        try {
            mManager.addOnActiveSessionsChangedListener(this, mComponent, mWorkerHandler)
        } catch (e: SecurityException) {
            e.message?.let { Log.d(TAG, it) }
        }
        onActiveSessionsChanged(null) // Bind all current controllers.
    }

    fun onDestroy() {
        mManager.removeOnActiveSessionsChangedListener(this)
        onActiveSessionsChanged(emptyList()) // Unbind all previous controllers.
    }

    fun isTracking(): Boolean = mTracking != null

    fun isPausedOrPlaying(): Boolean {
        val tracking = mTracking ?: return false
        return isPausedOrPlaying(tracking) && hasNotification(tracking)
    }

    private fun hasNotification(mc: MediaController): Boolean = getNotification(mc) != null

    private fun getNotification(mc: MediaController): StatusBarNotification? {
        for (sbn in mNotifs.getMap().keys) {
            if (mc.packageName == sbn.packageName) {
                if (sbn.notification.extras.getParcelable(Notification.EXTRA_MEDIA_SESSION,
                        MediaSession.Token::class.java) != null) {
                    return sbn
                }
            }
        }
        Log.d(TAG, "MediaController has no notification")
        return null
    }

    fun getTitle(): CharSequence? =
        mTracking!!.metadata?.getText(MediaMetadata.METADATA_KEY_TITLE)

    fun getArtist(): CharSequence? =
        mTracking!!.metadata?.getText(MediaMetadata.METADATA_KEY_ARTIST)

    fun getAlbum(): CharSequence? =
        mTracking!!.metadata?.getText(MediaMetadata.METADATA_KEY_ALBUM)

    fun getPackage(): String = mTracking!!.packageName

    private fun updateControllers(controllers: List<MediaController>) {
        for (mc in mControllers) {
            mc.unregisterCallback(this)
        }
        for (mc in controllers) {
            mc.registerCallback(this, mWorkerHandler)
        }
        mControllers = controllers
    }

    override fun onActiveSessionsChanged(controllers: List<MediaController>?) {
        val active: List<MediaController> = controllers ?: try {
            mManager.getActiveSessions(mComponent)
        } catch (e: SecurityException) {
            e.message?.let { Log.d(TAG, it) }
            emptyList()
        }
        updateControllers(active)

        // If the current controller is not paused or playing, stop tracking it.
        val tracking = mTracking
        if (tracking != null && (!active.contains(tracking) || !isPausedOrPlaying(tracking))) {
            mTracking = null
        }

        for (mc in active) {
            // Either we are not tracking a controller and this one is valid,
            // or this one is playing while the one we track is not.
            val current = mTracking
            if ((current == null && isPausedOrPlaying(mc)) ||
                    (current != null && isPlaying(mc) && !isPlaying(current))) {
                mTracking = mc
            }
        }

        Log.d(TAG, "onActiveSessionsChanged mTracking=" + (mTracking != null))
        mOnChange.run()
    }

    private fun pressButton(keyCode: Int) {
        val tracking = mTracking ?: return
        tracking.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        tracking.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    override fun onClick(v: View) {
        mTaps.onClick(v)
    }

    fun open(v: View): Boolean {
        val tracking = mTracking ?: return false
        Log.d(TAG, "Open")
        val pi = getNotification(tracking)?.notification?.contentIntent ?: return false
        mSender.onClickNotification(pi).onClick(v)
        return true
    }

    @Suppress("UNUSED_PARAMETER")
    private fun toggle(v: View, finalClick: Boolean) {
        if (finalClick) {
            Log.d(TAG, "Toggle")
            pressButton(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        }
    }

    @Suppress("UNUSED_PARAMETER")
    private fun next(v: View, finalClick: Boolean) {
        if (finalClick) {
            Log.d(TAG, "Next")
            pressButton(KeyEvent.KEYCODE_MEDIA_NEXT)
            pressButton(KeyEvent.KEYCODE_MEDIA_PLAY)
        }
    }

    @Suppress("UNUSED_PARAMETER")
    private fun previous(v: View, finalClick: Boolean) {
        if (finalClick) {
            Log.d(TAG, "Previous")
            pressButton(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            pressButton(KeyEvent.KEYCODE_MEDIA_PLAY)
        }
    }

    private fun isPlaying(mc: MediaController): Boolean {
        if (!hasTitle(mc)) {
            return false
        }
        val state = mc.playbackState ?: return false
        return state.state == PlaybackState.STATE_PLAYING
    }

    private fun isPausedOrPlaying(mc: MediaController): Boolean {
        if (!hasTitle(mc)) {
            return false
        }
        val state = mc.playbackState?.state ?: return false
        return state == PlaybackState.STATE_PAUSED || state == PlaybackState.STATE_PLAYING
    }

    private fun hasTitle(mc: MediaController?): Boolean =
        !TextUtils.isEmpty(mc?.metadata?.getText(MediaMetadata.METADATA_KEY_TITLE))

    /**
     * Events that refresh the current handler.
     */
    override fun onPlaybackStateChanged(state: PlaybackState?) {
        super.onPlaybackStateChanged(state)
        onActiveSessionsChanged(null)
    }

    override fun onMetadataChanged(metadata: MediaMetadata?) {
        super.onMetadataChanged(metadata)
        onActiveSessionsChanged(null)
    }

    companion object {
        private const val TAG = "MediaListener"
        private const val MULTI_CLICK_DELAY = 200
    }
}
