package com.android.launcher3

import android.app.ActivityManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.AttributeSet
import android.view.View
import android.view.ViewDebug
import android.view.WindowInsets
import com.android.launcher3.util.SystemUiController.Companion.FLAG_DARK_NAV
import com.android.launcher3.util.SystemUiController.Companion.UI_STATE_ROOT_VIEW

open class LauncherRootView(context: Context, attrs: AttributeSet?) :
    InsettableFrameLayout(context, attrs) {

    private val mTempRect = Rect()

    private val mLauncher: Launcher = Launcher.getLauncher(context)

    private val mOpaquePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.FILL
    }

    @ViewDebug.ExportedProperty(category = "launcher")
    private val mConsumedInsets = Rect()

    private var mAlignedView: View? = null
    private var mWindowStateListener: WindowStateListener? = null

    @ViewDebug.ExportedProperty(category = "launcher")
    private var mDisallowBackGesture = false

    override fun onFinishInflate() {
        if (childCount > 0) {
            // LauncherRootView contains only one child, which should be aligned
            // based on the horizontal insets.
            mAlignedView = getChildAt(0)
        }
        super.onFinishInflate()
    }

    private fun handleSystemWindowInsets(insets: Rect) {
        mConsumedInsets.setEmpty()
        var drawInsetBar = false
        if (mLauncher.isInMultiWindowMode &&
            (insets.left > 0 || insets.right > 0 || insets.bottom > 0)
        ) {
            mConsumedInsets.left = insets.left
            mConsumedInsets.right = insets.right
            mConsumedInsets.bottom = insets.bottom
            insets.set(0, insets.top, 0, 0)
            drawInsetBar = true
        } else if ((insets.right > 0 || insets.left > 0) &&
            context.getSystemService(ActivityManager::class.java).isLowRamDevice
        ) {
            mConsumedInsets.left = insets.left
            mConsumedInsets.right = insets.right
            insets.set(0, insets.top, 0, insets.bottom)
            drawInsetBar = true
        }

        mLauncher.systemUiController.updateUiState(
            UI_STATE_ROOT_VIEW, if (drawInsetBar) FLAG_DARK_NAV else 0
        )

        // Update device profile before notifying th children.
        mLauncher.updateInsets(insets)
        val resetState = insets != mInsets
        setInsets(insets)

        val alignedView = mAlignedView
        if (alignedView != null) {
            // Apply margins on aligned view to handle consumed insets.
            val lp = alignedView.layoutParams as MarginLayoutParams
            if (lp.leftMargin != mConsumedInsets.left || lp.rightMargin != mConsumedInsets.right ||
                lp.bottomMargin != mConsumedInsets.bottom
            ) {
                lp.leftMargin = mConsumedInsets.left
                lp.rightMargin = mConsumedInsets.right
                lp.topMargin = mConsumedInsets.top
                lp.bottomMargin = mConsumedInsets.bottom
                alignedView.layoutParams = lp
            }
        }
        if (resetState) {
            mLauncher.stateManager.reapplyState(true /* cancelCurrentAnimation */)
        }
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        // Same insets as the former getSystemWindowInsets() for an adjustPan window.
        val systemInsets = insets.getInsets(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
        )
        mTempRect.set(
            systemInsets.left, systemInsets.top,
            systemInsets.right, systemInsets.bottom
        )
        handleSystemWindowInsets(mTempRect)
        return insets.inset(
            mConsumedInsets.left, mConsumedInsets.top,
            mConsumedInsets.right, mConsumedInsets.bottom
        )
    }

    override fun setInsets(insets: Rect) {
        // If the insets haven't changed, this is a no-op. Avoid unnecessary layout caused by
        // modifying child layout params.
        if (insets != mInsets) {
            super.setInsets(insets)
        }
    }

    fun dispatchInsets() {
        mLauncher.updateInsets(mInsets)
        super.setInsets(mInsets)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)

        // If the right inset is opaque, draw a black rectangle to ensure that is stays opaque.
        if (mConsumedInsets.right > 0) {
            val width = width
            canvas.drawRect(
                (width - mConsumedInsets.right).toFloat(), 0f, width.toFloat(),
                height.toFloat(), mOpaquePaint
            )
        }
        if (mConsumedInsets.left > 0) {
            canvas.drawRect(0f, 0f, mConsumedInsets.left.toFloat(), height.toFloat(), mOpaquePaint)
        }
        if (mConsumedInsets.bottom > 0) {
            val height = height
            canvas.drawRect(
                0f, (height - mConsumedInsets.bottom).toFloat(), width.toFloat(),
                height.toFloat(), mOpaquePaint
            )
        }
    }

    fun setWindowStateListener(listener: WindowStateListener?) {
        mWindowStateListener = listener
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        mWindowStateListener?.onWindowFocusChanged(hasWindowFocus)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        mWindowStateListener?.onWindowVisibilityChanged(visibility)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        SYSTEM_GESTURE_EXCLUSION_RECT[0].set(l, t, r, b)
        setDisallowBackGesture(mDisallowBackGesture)
    }

    fun setDisallowBackGesture(disallowBackGesture: Boolean) {
        mDisallowBackGesture = disallowBackGesture
        systemGestureExclusionRects = if (mDisallowBackGesture)
            SYSTEM_GESTURE_EXCLUSION_RECT
        else
            emptyList()
    }

    interface WindowStateListener {

        fun onWindowFocusChanged(hasFocus: Boolean)

        fun onWindowVisibilityChanged(visibility: Int)
    }

    companion object {
        @ViewDebug.ExportedProperty(category = "launcher")
        private val SYSTEM_GESTURE_EXCLUSION_RECT: List<Rect> = listOf(Rect())
    }
}
