package com.android.launcher3.uioverrides.touchcontrollers

import android.graphics.PointF
import android.util.SparseArray
import android.view.MotionEvent
import android.view.MotionEvent.ACTION_DOWN
import android.view.MotionEvent.ACTION_MOVE
import android.view.ViewConfiguration
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState
import com.android.launcher3.util.TouchController
import amirz.shade.customization.GesturePrefs
import amirz.shade.services.GlobalActionService
import java.io.PrintWriter
import kotlin.math.abs

/**
 * Swipe down on the home screen opens the notification shade. Uses the official accessibility
 * global action (GlobalActionService) instead of the hidden StatusBarManager API, so it only
 * works while Shade's accessibility service is enabled.
 */
class StatusBarTouchController(private val mLauncher: Launcher) : TouchController {

    // Guard against TAPs by increasing the touch slop.
    private val mTouchSlop = (2 * ViewConfiguration.get(mLauncher).scaledTouchSlop).toFloat()
    private val mDownEvents = SparseArray<PointF>()

    /* If `false`, this controller should not handle the input [MotionEvent].*/
    private var mCanIntercept = false
    private var mExpandInvoked = false

    override fun dump(prefix: String, writer: PrintWriter) {
        writer.println(prefix + "mCanIntercept:" + mCanIntercept)
    }

    override fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.actionMasked
        val idx = ev.actionIndex
        val pid = ev.getPointerId(idx)
        if (action == ACTION_DOWN) {
            mExpandInvoked = false
            // Do not consume the gesture if the accessibility service is not enabled.
            mCanIntercept = GlobalActionService.isRunning() &&
                GesturePrefs.isOn(mLauncher, GesturePrefs.SWIPE_DOWN) && canInterceptTouch(ev)
            if (!mCanIntercept) {
                return false
            }
            mDownEvents.put(pid, PointF(ev.x, ev.y))
        } else if (ev.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            mDownEvents.put(pid, PointF(ev.getX(idx), ev.getY(idx)))
        }
        if (!mCanIntercept) {
            return false
        }
        if (action == ACTION_MOVE) {
            val down = mDownEvents.get(pid) ?: return false
            val dy = ev.getY(idx) - down.y
            val dx = ev.getX(idx) - down.x
            if (dy > mTouchSlop && dy > abs(dx) && ev.pointerCount == 1) {
                if (!mExpandInvoked) {
                    mExpandInvoked = true
                    GlobalActionService.openNotifications()
                }
                return true
            }
            if (abs(dx) > mTouchSlop) {
                mCanIntercept = false
            }
        }
        return false
    }

    override fun onControllerTouchEvent(ev: MotionEvent): Boolean = true

    private fun canInterceptTouch(ev: MotionEvent): Boolean {
        if (!mLauncher.isInState(LauncherState.NORMAL) ||
                AbstractFloatingView.getTopOpenViewWithType(mLauncher,
                    AbstractFloatingView.TYPE_STATUS_BAR_SWIPE_DOWN_DISALLOW) != null) {
            return false
        } else {
            // For NORMAL state, only listen if the event originated above the navbar height
            val dp = mLauncher.deviceProfile
            if (ev.y > (mLauncher.dragLayer.height - dp.insets.bottom)) {
                return false
            }
        }
        return true
    }
}
