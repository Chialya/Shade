/*
 * Copyright (C) 2011 The Android Open Source Project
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

package com.android.launcher3

import android.animation.TimeInterpolator
import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewDebug
import android.view.ViewPropertyAnimator
import android.widget.FrameLayout
import com.android.launcher3.ButtonDropTarget.Companion.TOOLTIP_DEFAULT
import com.android.launcher3.ButtonDropTarget.Companion.TOOLTIP_LEFT
import com.android.launcher3.ButtonDropTarget.Companion.TOOLTIP_RIGHT
import com.android.launcher3.anim.AlphaUpdateListener.Companion.updateVisibility
import com.android.launcher3.anim.Interpolators
import com.android.launcher3.dragndrop.DragController
import com.android.launcher3.dragndrop.DragController.DragListener
import com.android.launcher3.dragndrop.DragOptions

/*
 * The top bar containing various drop targets: Delete/App Info/Uninstall.
 */
open class DropTargetBar : FrameLayout, DragListener, Insettable {

    private val mFadeAnimationEndRunnable = Runnable { updateVisibility(this@DropTargetBar) }

    @ViewDebug.ExportedProperty(category = "launcher")
    @JvmField
    protected var mDeferOnDragEnd = false

    @ViewDebug.ExportedProperty(category = "launcher")
    @JvmField
    protected var mVisible = false

    private lateinit var mDropTargets: Array<ButtonDropTarget>
    private var mCurrentAnimation: ViewPropertyAnimator? = null

    private var mIsVertical = true

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)

    constructor(context: Context, attrs: AttributeSet?, defStyle: Int) :
            super(context, attrs, defStyle)

    override fun onFinishInflate() {
        super.onFinishInflate()
        mDropTargets = Array(childCount) { i ->
            (getChildAt(i) as ButtonDropTarget).also { it.setDropTargetBar(this) }
        }
    }

    override fun setInsets(insets: Rect) {
        val lp = layoutParams as FrameLayout.LayoutParams
        val grid = Launcher.getLauncher(context).deviceProfile
        mIsVertical = grid.isVerticalBarLayout

        lp.leftMargin = insets.left
        lp.topMargin = insets.top
        lp.bottomMargin = insets.bottom
        lp.rightMargin = insets.right
        var tooltipLocation = TOOLTIP_DEFAULT

        if (grid.isVerticalBarLayout) {
            lp.width = grid.dropTargetBarSizePx
            lp.height = grid.availableHeightPx - 2 * grid.edgeMarginPx
            lp.gravity = if (grid.isSeascape) Gravity.RIGHT else Gravity.LEFT
            tooltipLocation = if (grid.isSeascape) TOOLTIP_LEFT else TOOLTIP_RIGHT
        } else {
            val gap: Int = if (grid.isTablet) {
                // XXX: If the icon size changes across orientations, we will have to take
                //      that into account here too.
                ((grid.widthPx - 2 * grid.edgeMarginPx
                        - grid.inv.numColumns * grid.cellWidthPx)
                        / (2 * (grid.inv.numColumns + 1))
                        + grid.edgeMarginPx)
            } else {
                grid.desiredWorkspaceLeftRightMarginPx - grid.inv.defaultWidgetPadding!!.right
            }
            lp.width = grid.availableWidthPx - 2 * gap

            lp.topMargin += grid.edgeMarginPx
            lp.height = grid.dropTargetBarSizePx
            lp.gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
        }
        layoutParams = lp
        for (button in mDropTargets) {
            button.setToolTipLocation(tooltipLocation)
        }
    }

    fun setup(dragController: DragController) {
        dragController.addDragListener(this)
        for (target in mDropTargets) {
            dragController.addDragListener(target)
            dragController.addDropTarget(target)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)

        if (mIsVertical) {
            val widthSpec = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
            val heightSpec = MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST)

            for (button in mDropTargets) {
                if (button.visibility != GONE) {
                    button.setTextVisible(false)
                    button.measure(widthSpec, heightSpec)
                }
            }
        } else {
            val visibleCount = getVisibleButtonsCount()
            val availableWidth = width / visibleCount
            var textVisible = true
            for (buttons in mDropTargets) {
                if (buttons.visibility != GONE) {
                    textVisible = textVisible && !buttons.isTextTruncated(availableWidth)
                }
            }

            val widthSpec = MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.AT_MOST)
            val heightSpec = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
            for (button in mDropTargets) {
                if (button.visibility != GONE) {
                    button.setTextVisible(textVisible)
                    button.measure(widthSpec, heightSpec)
                }
            }
        }
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        if (mIsVertical) {
            val gap = resources.getDimensionPixelSize(R.dimen.drop_target_vertical_gap)
            var start = gap
            var end: Int

            for (button in mDropTargets) {
                if (button.visibility != GONE) {
                    end = start + button.measuredHeight
                    button.layout(0, start, button.measuredWidth, end)
                    start = end + gap
                }
            }
        } else {
            val visibleCount = getVisibleButtonsCount()
            val frameSize = (right - left) / visibleCount

            var start = frameSize / 2
            var halfWidth: Int
            for (button in mDropTargets) {
                if (button.visibility != GONE) {
                    halfWidth = button.measuredWidth / 2
                    button.layout(
                        start - halfWidth, 0,
                        start + halfWidth, button.measuredHeight
                    )
                    start += frameSize
                }
            }
        }
    }

    private fun getVisibleButtonsCount(): Int {
        var visibleCount = 0
        for (buttons in mDropTargets) {
            if (buttons.visibility != GONE) {
                visibleCount++
            }
        }
        return visibleCount
    }

    fun animateToVisibility(isVisible: Boolean) {
        if (mVisible != isVisible) {
            mVisible = isVisible

            // Cancel any existing animation
            mCurrentAnimation?.let {
                it.cancel()
                mCurrentAnimation = null
            }

            val finalAlpha = if (mVisible) 1f else 0f
            if (java.lang.Float.compare(alpha, finalAlpha) != 0) {
                visibility = View.VISIBLE
                mCurrentAnimation = animate().alpha(finalAlpha)
                    .setInterpolator(DEFAULT_INTERPOLATOR)
                    .setDuration(DEFAULT_DRAG_FADE_DURATION.toLong())
                    .withEndAction(mFadeAnimationEndRunnable)
            }
        }
    }

    /*
     * DragController.DragListener implementation
     */
    override fun onDragStart(dragObject: DropTarget.DragObject, options: DragOptions) {
        animateToVisibility(true)
    }

    /**
     * This is called to defer hiding the delete drop target until the drop animation has completed,
     * instead of hiding immediately when the drag has ended.
     */
    fun deferOnDragEnd() {
        mDeferOnDragEnd = true
    }

    override fun onDragEnd() {
        if (!mDeferOnDragEnd) {
            animateToVisibility(false)
        } else {
            mDeferOnDragEnd = false
        }
    }

    val dropTargets: Array<ButtonDropTarget>
        get() = mDropTargets

    companion object {
        const val DEFAULT_DRAG_FADE_DURATION = 175

        @JvmField
        val DEFAULT_INTERPOLATOR: TimeInterpolator = Interpolators.ACCEL
    }
}
