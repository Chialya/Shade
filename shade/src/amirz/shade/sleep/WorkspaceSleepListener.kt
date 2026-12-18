package amirz.shade.sleep

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.util.Log
import amirz.shade.customization.GesturePrefs
import android.view.MotionEvent
import com.android.launcher3.Launcher
import com.android.launcher3.Workspace
import com.android.launcher3.touch.WorkspaceTouchListener
import amirz.shade.services.GlobalActionService
import amirz.shade.util.HapticFeedback

@SuppressLint("ClickableViewAccessibility")
class WorkspaceSleepListener private constructor(
    private val mLauncher: Launcher,
    workspace: Workspace
) : WorkspaceTouchListener(mLauncher, workspace) {
    private val mHandler = Handler(Looper.getMainLooper())

    override fun onDoubleTap(e: MotionEvent): Boolean {
        if (GlobalActionService.isRunning() && GesturePrefs.isOn(mLauncher, GesturePrefs.DOUBLE_TAP)) {
            Log.d(TAG, "Activating double tap to sleep")
            HapticFeedback.vibrate(mLauncher)
            GlobalActionService.lockScreen()

            val ev = MotionEvent.obtain(e)
            mHandler.post {
                ev.action = MotionEvent.ACTION_UP
                onTouch(mLauncher.workspace, ev)
                ev.recycle()
            }
            return true
        }
        return false
    }

    companion object {
        private const val TAG = "WorkspaceSleepListener"

        @JvmStatic
        fun override(launcher: Launcher) {
            val workspace = launcher.workspace
            workspace.setOnTouchListener(WorkspaceSleepListener(launcher, workspace))
        }
    }
}
