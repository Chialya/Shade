package com.android.searchlauncher

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.MotionEvent.ACTION_CANCEL
import android.view.MotionEvent.ACTION_DOWN
import android.view.MotionEvent.ACTION_MOVE
import android.view.MotionEvent.ACTION_UP
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import com.android.launcher3.CheckLongPressHelper
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.qsb.QsbWidgetHostView
import com.android.launcher3.views.BaseDragLayer
import com.android.launcher3.views.OptionsPopupView
import kotlin.math.max
import kotlin.math.min

open class SmartspaceHostView(context: Context) : QsbWidgetHostView(context),
    View.OnLongClickListener, BaseDragLayer.TouchCompleteListener {

    private val mLauncher: Launcher = Launcher.getLauncher(context)
    private val mLongPressHelper = CheckLongPressHelper(this, this)
    private val mSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    override fun getErrorView(): View = SmartspaceQsbWidget.getDateView(this)

    override fun onLongClick(v: View): Boolean {
        if (!hasSettings(v.context)) {
            return false
        }

        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val rect = Rect()
        mLauncher.dragLayer.getDescendantRectRelativeToSelf(this, rect)

        val rectF = RectF()
        val midX = rect.exactCenterX()
        rectF.right = midX
        rectF.left = midX
        rectF.top = 0f
        rectF.bottom = rect.bottom.toFloat()
        rectF.bottom = min(findBottomRecur(this, rect.top, rect).toFloat(), rectF.bottom)

        val item = OptionsPopupView.OptionItem(
            R.string.smartspace_preferences,
            R.drawable.ic_smartspace_preferences
        ) { openSettings(it) }
        OptionsPopupView.show(mLauncher, rectF, listOf(item))
        return true
    }

    private fun findBottomRecur(view: View, start: Int, rect: Rect): Int {
        var i = start
        if (view.visibility != View.VISIBLE) {
            return i
        }

        if (view is ViewGroup) {
            for (childCount in view.childCount - 1 downTo 0) {
                i = max(findBottomRecur(view.getChildAt(childCount), i, rect), i)
            }
        }

        if (view.willNotDraw()) {
            return i
        }

        mLauncher.dragLayer.getDescendantRectRelativeToSelf(view, rect)
        return max(i, rect.bottom)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == 0) {
            mLongPressHelper.cancelLongPress()
        }
        if (!mLongPressHelper.hasPerformedLongPress()) {
            return onTouchEvent(ev)
        }
        mLongPressHelper.cancelLongPress()
        return true
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.action
        if (action == ACTION_DOWN) {
            mLongPressHelper.cancelLongPress()
            mLongPressHelper.postCheckForLongPress()
            mLauncher.dragLayer.setTouchCompleteListener(this)
            return false
        }
        if (action == ACTION_UP) {
            mLongPressHelper.cancelLongPress()
            return false
        }
        if (action == ACTION_MOVE) {
            if (Utilities.pointInView(this, ev.x, ev.y, mSlop)) {
                return false
            }
        } else if (action != ACTION_CANCEL) {
            return false
        }
        mLongPressHelper.cancelLongPress()
        return false
    }

    override fun cancelLongPress() {
        super.cancelLongPress()
        mLongPressHelper.cancelLongPress()
    }

    override fun onTouchComplete() {
        if (!mLongPressHelper.hasPerformedLongPress()) {
            mLongPressHelper.cancelLongPress()
        }
    }

    private fun openSettings(v: View): Boolean {
        val launcher = Launcher.getLauncher(v.context)
        val opts = launcher.appTransitionManager.getActivityLaunchOptions(launcher, v).toBundle()
        launcher.startActivity(createSettingsIntent(), opts)
        return true
    }

    companion object {
        private const val SETTINGS_INTENT_ACTION = "com.google.android.apps.gsa.smartspace.SETTINGS"

        @JvmStatic
        fun hasSettings(context: Context): Boolean =
            context.packageManager.resolveActivity(createSettingsIntent(), 0) != null

        @JvmStatic
        fun createSettingsIntent(): Intent = Intent(SETTINGS_INTENT_ACTION)
            .setPackage(SmartspaceQsbWidget.WIDGET_PACKAGE_NAME)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_NO_HISTORY or
                    Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
    }
}
