/*
 * Copyright (C) 2018 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.launcher3.views

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.Keyframe
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.RectEvaluator
import android.content.Context
import android.content.Context.ACCESSIBILITY_SERVICE
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.util.AttributeSet
import android.util.Property
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.MotionEvent.ACTION_DOWN
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityManager.AccessibilityStateChangeListener
import androidx.core.graphics.ColorUtils.compositeColors
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.android.launcher3.Insettable
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState
import com.android.launcher3.LauncherState.Companion.ALL_APPS
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.LauncherStateManager.StateListener
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.anim.Interpolators.ACCEL
import com.android.launcher3.anim.Interpolators.DEACCEL
import com.android.launcher3.icons.GraphicsUtils.setColorAlphaBound
import com.android.launcher3.uioverrides.WallpaperColorInfo
import com.android.launcher3.uioverrides.WallpaperColorInfo.OnChangeListener
import com.android.launcher3.util.MultiValueAlpha
import com.android.launcher3.util.MultiValueAlpha.AlphaProperty
import com.android.launcher3.util.Themes

/**
 * Simple scrim which draws a flat color
 */
open class ScrimView(context: Context, attrs: AttributeSet?) : View(context, attrs), Insettable,
    OnChangeListener, AccessibilityStateChangeListener, StateListener {

    private val mTempRect = Rect()
    private val mTempPos = IntArray(2)

    @JvmField
    protected val mLauncher: Launcher = Launcher.getLauncher(context)
    private val mWallpaperColorInfo: WallpaperColorInfo = WallpaperColorInfo.getInstance(context)
    private val mAM: AccessibilityManager
    @JvmField
    protected val mEndScrim: Int = Themes.getAttrColor(context, R.attr.allAppsScrimColor)

    @JvmField
    protected var mMaxScrimAlpha = 0.7f

    @JvmField
    protected var mProgress = 1f
    @JvmField
    protected var mScrimColor = 0

    @JvmField
    protected var mCurrentFlatColor = 0
    @JvmField
    protected var mEndFlatColor = 0
    @JvmField
    protected var mEndFlatColorAlpha = 0

    @JvmField
    protected val mDragHandleSize: Int =
        context.resources.getDimensionPixelSize(R.dimen.vertical_drag_handle_size)
    @JvmField
    protected var mDragHandleOffset = 0f
    private val mDragHandleBounds = Rect(0, 0, mDragHandleSize, mDragHandleSize)
    private val mHitRect = RectF()

    private val mMultiValueAlpha: MultiValueAlpha

    private val mAccessibilityHelper: AccessibilityHelper
    @JvmField
    protected var mDragHandle: Drawable? = null

    private var mDragHandleAlpha = 255

    init {
        mAccessibilityHelper = createAccessibilityHelper()
        ViewCompat.setAccessibilityDelegate(this, mAccessibilityHelper)

        mAM = context.getSystemService(ACCESSIBILITY_SERVICE) as AccessibilityManager
        isFocusable = false
        mMultiValueAlpha = MultiValueAlpha(this, ALPHA_CHANNEL_COUNT)
    }

    fun getAlphaProperty(index: Int): AlphaProperty = mMultiValueAlpha.getProperty(index)

    protected open fun createAccessibilityHelper(): AccessibilityHelper = AccessibilityHelper()

    override fun setInsets(insets: Rect) {
        updateDragHandleBounds()
        updateDragHandleVisibility(null)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        updateDragHandleBounds()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mWallpaperColorInfo.addOnChangeListener(this)
        onExtractedColorsChanged(mWallpaperColorInfo)

        mAM.addAccessibilityStateChangeListener(this)
        onAccessibilityStateChanged(mAM.isEnabled)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mWallpaperColorInfo.removeOnChangeListener(this)
        mAM.removeAccessibilityStateChangeListener(this)
    }

    override fun hasOverlappingRendering(): Boolean = false

    override fun onExtractedColorsChanged(wallpaperColorInfo: WallpaperColorInfo) {
        mScrimColor = wallpaperColorInfo.getMainColor()
        mEndFlatColor = compositeColors(mEndScrim, setColorAlphaBound(
            mScrimColor, Math.round(mMaxScrimAlpha * 255)))
        mEndFlatColorAlpha = Color.alpha(mEndFlatColor)
        updateColors()
        invalidate()
    }

    fun setProgress(progress: Float) {
        if (mProgress != progress) {
            mProgress = progress
            updateColors()
            updateDragHandleAlpha()
            invalidate()
        }
    }

    open fun reInitUi() {}

    protected open fun updateColors() {
        mCurrentFlatColor = if (mProgress >= 1) 0 else setColorAlphaBound(
            mEndFlatColor, Math.round((1 - mProgress) * mEndFlatColorAlpha))
    }

    protected open fun updateDragHandleAlpha() {
        mDragHandle?.alpha = mDragHandleAlpha
    }

    private fun setDragHandleAlpha(alpha: Int) {
        if (alpha != mDragHandleAlpha) {
            mDragHandleAlpha = alpha
            val handle = mDragHandle
            if (handle != null) {
                handle.alpha = mDragHandleAlpha
                invalidate()
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (mCurrentFlatColor != 0) {
            canvas.drawColor(mCurrentFlatColor)
        }
        drawDragHandle(canvas)
    }

    protected open fun drawDragHandle(canvas: Canvas) {
        val handle = mDragHandle
        if (handle != null) {
            canvas.translate(0f, -mDragHandleOffset)
            handle.draw(canvas)
            canvas.translate(0f, mDragHandleOffset)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val value = super.onTouchEvent(event)
        val handle = mDragHandle
        if (!value && handle != null && event.action == ACTION_DOWN &&
            handle.alpha == 255 &&
            mHitRect.contains(event.x, event.y)) {

            val drawable: Drawable = handle
            mDragHandle = null

            val bounds = Rect(mDragHandleBounds)
            bounds.offset(0, -mDragHandleOffset.toInt())
            drawable.bounds = bounds

            val topBounds = Rect(bounds)
            topBounds.offset(0, -bounds.height() / 2)

            val frameTop = Keyframe.ofObject(0.6f, topBounds)
            frameTop.interpolator = DEACCEL
            val frameBot = Keyframe.ofObject(1f, bounds)
            frameBot.interpolator = ACCEL
            val holder = PropertyValuesHolder.ofKeyframe("bounds",
                Keyframe.ofObject(0f, bounds), frameTop, frameBot)
            holder.setEvaluator(RectEvaluator())

            val anim = ObjectAnimator.ofPropertyValuesHolder(drawable, holder)
            anim.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    overlay.remove(drawable)
                    updateDragHandleVisibility(drawable)
                }
            })
            anim.addUpdateListener { invalidate() }
            overlay.add(drawable)
            anim.start()
            return true
        }
        return value
    }

    protected open fun updateDragHandleBounds() {
        val grid = mLauncher.deviceProfile
        val left: Int
        val width = measuredWidth
        val top = measuredHeight - mDragHandleSize - grid.insets.bottom
        val topMargin: Int

        if (grid.isVerticalBarLayout) {
            topMargin = grid.workspacePadding.bottom
            left = if (grid.isSeascape) {
                width - grid.insets.right - mDragHandleSize
            } else {
                mDragHandleSize + grid.insets.left
            }
        } else {
            left = (width - mDragHandleSize) / 2
            topMargin = grid.hotseatBarSizePx
        }
        mDragHandleBounds.offsetTo(left, top - topMargin)
        mHitRect.set(mDragHandleBounds)
        val inset = (-mDragHandleSize / 2).toFloat()
        mHitRect.inset(inset, inset)

        mDragHandle?.bounds = mDragHandleBounds
    }

    override fun onAccessibilityStateChanged(enabled: Boolean) {
        val stateManager = mLauncher.stateManager
        stateManager.removeStateListener(this)

        if (enabled) {
            stateManager.addStateListener(this)
            handleStateChangedComplete(stateManager.state)
        } else {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        updateDragHandleVisibility(null)
    }

    private fun updateDragHandleVisibility(recycle: Drawable?) {
        val visible = mLauncher.deviceProfile.isVerticalBarLayout
        val wasVisible = mDragHandle != null
        if (visible != wasVisible) {
            if (visible) {
                val handle = recycle ?: mLauncher.getDrawable(R.drawable.drag_handle_indicator)!!
                mDragHandle = handle
                handle.bounds = mDragHandleBounds

                updateDragHandleAlpha()
            } else {
                mDragHandle = null
            }
            invalidate()
        }
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean =
        mAccessibilityHelper.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        mAccessibilityHelper.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)

    public override fun onFocusChanged(
        gainFocus: Boolean, direction: Int,
        previouslyFocusedRect: Rect?
    ) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        mAccessibilityHelper.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
    }

    override fun onStateTransitionStart(toState: LauncherState) {}

    override fun onStateTransitionComplete(finalState: LauncherState) {
        handleStateChangedComplete(finalState)
    }

    private fun handleStateChangedComplete(finalState: LauncherState) {
        importantForAccessibility = if (finalState === ALL_APPS)
            IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        else
            IMPORTANT_FOR_ACCESSIBILITY_AUTO
    }

    protected open inner class AccessibilityHelper : ExploreByTouchHelper(this@ScrimView) {

        override fun getVirtualViewAt(x: Float, y: Float): Int =
            if (mDragHandleBounds.contains(x.toInt(), y.toInt())) DRAG_HANDLE_ID else INVALID_ID

        override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) {
            virtualViewIds.add(DRAG_HANDLE_ID)
        }

        @Suppress("DEPRECATION")
        override fun onPopulateNodeForVirtualView(
            virtualViewId: Int,
            node: AccessibilityNodeInfoCompat
        ) {
            node.contentDescription = context.getString(R.string.all_apps_button_label)
            node.setBoundsInParent(mDragHandleBounds)

            getLocationOnScreen(mTempPos)
            mTempRect.set(mDragHandleBounds)
            mTempRect.offset(mTempPos[0], mTempPos[1])
            node.setBoundsInScreen(mTempRect)

            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
            node.isClickable = true
            node.isFocusable = true

            if (mLauncher.isInState(NORMAL)) {
                val context = context
                if (Utilities.isWallpaperAllowed(context)) {
                    node.addAction(
                        AccessibilityActionCompat(WALLPAPERS, context.getText(WALLPAPERS)))
                }
                node.addAction(AccessibilityActionCompat(WIDGETS, context.getText(WIDGETS)))
                node.addAction(AccessibilityActionCompat(SETTINGS, context.getText(SETTINGS)))
            }
        }

        override fun onPerformActionForVirtualView(
            virtualViewId: Int, action: Int, arguments: Bundle?
        ): Boolean {
            if (action == AccessibilityNodeInfoCompat.ACTION_CLICK) {
                mLauncher.stateManager.goToState(ALL_APPS)
                return true
            } else if (action == WALLPAPERS) {
                return OptionsPopupView.startWallpaperPicker(this@ScrimView)
            } else if (action == WIDGETS) {
                val originalImportanceForAccessibility = importantForAccessibility
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                val widgetsFullSheet = OptionsPopupView.openWidgets(mLauncher)
                if (widgetsFullSheet == null) {
                    importantForAccessibility = originalImportanceForAccessibility
                    return false
                }
                widgetsFullSheet.addOnAttachStateChangeListener(
                    object : OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(view: View) {}

                        override fun onViewDetachedFromWindow(view: View) {
                            importantForAccessibility = originalImportanceForAccessibility
                            widgetsFullSheet.removeOnAttachStateChangeListener(this)
                        }
                    })
                return true
            } else if (action == SETTINGS) {
                return OptionsPopupView.startSettings(this@ScrimView)
            }

            return false
        }
    }

    val dragHandleSize: Int
        get() = mDragHandleSize

    companion object {
        @JvmField
        val DRAG_HANDLE_ALPHA: Property<ScrimView, Int> =
            object : Property<ScrimView, Int>(Int::class.javaPrimitiveType, "dragHandleAlpha") {
                override fun get(scrimView: ScrimView): Int = scrimView.mDragHandleAlpha

                override fun set(scrimView: ScrimView, value: Int) {
                    scrimView.setDragHandleAlpha(value)
                }
            }
        private val WALLPAPERS = R.string.wallpaper_button_text
        private val WIDGETS = R.string.widget_button_text
        private val SETTINGS = R.string.settings_button_text
        private const val ALPHA_CHANNEL_COUNT = 1
        private const val DRAG_HANDLE_ID = 1
    }
}
