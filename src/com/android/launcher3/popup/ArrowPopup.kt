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

package com.android.launcher3.popup

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.CornerPathEffect
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.drawable.ShapeDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAnimUtils
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.anim.Interpolators.ACCEL_DEACCEL
import com.android.launcher3.anim.RevealOutlineAnimation
import com.android.launcher3.anim.RoundedRectRevealOutlineProvider
import com.android.launcher3.graphics.TriangleShape
import com.android.launcher3.util.Themes
import com.android.launcher3.views.BaseDragLayer

/**
 * A container for shortcuts to deep links and notifications associated with an app.
 */
abstract class ArrowPopup @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : AbstractFloatingView(context, attrs, defStyleAttr) {

    private val mTempRect = Rect()

    @JvmField
    protected val mInflater: LayoutInflater = LayoutInflater.from(context)
    private val mOutlineRadius: Float = Themes.getDialogCornerRadius(context)
    @JvmField
    protected val mLauncher: Launcher = Launcher.getLauncher(context)
    @JvmField
    protected val mIsRtl: Boolean = Utilities.isRtl(resources)

    private val mArrowOffset: Int
    private val mArrow: View

    @JvmField
    protected var mIsLeftAligned = false
    @JvmField
    protected var mIsAboveIcon = false
    private var mGravity = 0

    @JvmField
    protected var mOpenCloseAnimator: Animator? = null
    @JvmField
    protected var mDeferContainerRemoval = false
    private val mStartRect = Rect()
    private val mEndRect = Rect()

    init {
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, mOutlineRadius)
            }
        }

        // Initialize arrow view
        val resources = resources
        val arrowWidth = resources.getDimensionPixelSize(R.dimen.popup_arrow_width)
        val arrowHeight = resources.getDimensionPixelSize(R.dimen.popup_arrow_height)
        mArrow = View(context)
        mArrow.layoutParams = BaseDragLayer.LayoutParams(arrowWidth, arrowHeight)
        mArrowOffset = resources.getDimensionPixelSize(R.dimen.popup_arrow_vertical_offset)
    }

    override fun handleClose(animate: Boolean) {
        if (animate) {
            animateClose()
        } else {
            closeComplete()
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : View> inflateAndAdd(resId: Int, container: ViewGroup): T {
        val view = mInflater.inflate(resId, container, false)
        container.addView(view)
        return view as T
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : View> inflateAndAdd(resId: Int, container: ViewGroup, index: Int): T {
        val view = mInflater.inflate(resId, container, false)
        container.addView(view, index)
        return view as T
    }

    /**
     * Called when all view inflation and reordering in complete.
     */
    protected open fun onInflationComplete(isReversed: Boolean) {}

    /**
     * Shows the popup at the desired location, optionally reversing the children.
     * @param viewsToFlip number of views from the top to to flip in case of reverse order
     */
    protected fun reorderAndShow(viewsToFlip: Int) {
        visibility = INVISIBLE
        mIsOpen = true
        getPopupContainer().addView(this)
        orientAboutObject()

        val reverseOrder = mIsAboveIcon
        if (reverseOrder) {
            val count = childCount
            val allViews = ArrayList<View>(count)
            for (i in 0 until count) {
                if (i == viewsToFlip) {
                    allViews.reverse()
                }
                allViews.add(getChildAt(i))
            }
            allViews.reverse()
            removeAllViews()
            for (i in 0 until count) {
                addView(allViews[i])
            }

            orientAboutObject()
        }
        onInflationComplete(reverseOrder)

        // Add the arrow.
        val res = resources
        val arrowCenterOffset = res.getDimensionPixelSize(if (isAlignedWithStart())
            R.dimen.popup_arrow_horizontal_center_start
        else
            R.dimen.popup_arrow_horizontal_center_end)
        val halfArrowWidth = res.getDimensionPixelSize(R.dimen.popup_arrow_width) / 2
        getPopupContainer().addView(mArrow)
        val arrowLp = mArrow.layoutParams as BaseDragLayer.LayoutParams
        if (mIsLeftAligned) {
            mArrow.x = x + arrowCenterOffset - halfArrowWidth
        } else {
            mArrow.x = x + measuredWidth - arrowCenterOffset - halfArrowWidth
        }

        if (Gravity.isVertical(mGravity)) {
            // This is only true if there wasn't room for the container next to the icon,
            // so we centered it instead. In that case we don't want to showDefaultOptions the arrow.
            mArrow.visibility = INVISIBLE
        } else {
            val arrowDrawable = ShapeDrawable(TriangleShape.create(
                arrowLp.width.toFloat(), arrowLp.height.toFloat(), !mIsAboveIcon))
            val arrowPaint = arrowDrawable.paint
            arrowPaint.color = Themes.getAttrColor(context, R.attr.popupColorPrimary)
            // The corner path effect won't be reflected in the shadow, but shouldn't be noticeable.
            val radius = resources.getDimensionPixelSize(R.dimen.popup_arrow_corner_radius)
            arrowPaint.pathEffect = CornerPathEffect(radius.toFloat())
            mArrow.background = arrowDrawable
            // Clip off the part of the arrow that is underneath the popup.
            if (mIsAboveIcon) {
                mArrow.clipBounds = Rect(0, -mArrowOffset, arrowLp.width, arrowLp.height)
            } else {
                mArrow.clipBounds = Rect(0, 0, arrowLp.width, arrowLp.height + mArrowOffset)
            }
            mArrow.elevation = elevation
        }

        mArrow.pivotX = (arrowLp.width / 2).toFloat()
        mArrow.pivotY = (if (mIsAboveIcon) arrowLp.height else 0).toFloat()

        animateOpen()
    }

    protected fun isAlignedWithStart(): Boolean =
        mIsLeftAligned && !mIsRtl || !mIsLeftAligned && mIsRtl

    /**
     * Provide the location of the target object relative to the dragLayer.
     */
    protected abstract fun getTargetObjectLocation(outPos: Rect)

    /**
     * Orients this container above or below the given icon, aligning with the left or right.
     *
     * These are the preferred orientations, in order (RTL prefers right-aligned over left):
     * - Above and left-aligned
     * - Above and right-aligned
     * - Below and left-aligned
     * - Below and right-aligned
     *
     * So we always align left if there is enough horizontal space
     * and align above if there is enough vertical space.
     */
    protected fun orientAboutObject() {
        measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        val width = measuredWidth
        val extraVerticalSpace = mArrow.layoutParams.height + mArrowOffset +
            resources.getDimensionPixelSize(R.dimen.popup_vertical_padding)
        val height = measuredHeight + extraVerticalSpace

        getTargetObjectLocation(mTempRect)
        val dragLayer = getPopupContainer()
        val insets = dragLayer.insets

        // Align left (right in RTL) if there is room.
        val leftAlignedX = mTempRect.left
        val rightAlignedX = mTempRect.right - width
        var x = leftAlignedX
        val canBeLeftAligned = leftAlignedX + width + insets.left < dragLayer.right - insets.right
        val canBeRightAligned = rightAlignedX > dragLayer.left + insets.left
        if (!canBeLeftAligned || (mIsRtl && canBeRightAligned)) {
            x = rightAlignedX
        }
        mIsLeftAligned = x == leftAlignedX

        // Offset x so that the arrow and shortcut icons are center-aligned with the original icon.
        val iconWidth = mTempRect.width()
        val resources = resources
        val xOffset: Int
        if (isAlignedWithStart()) {
            // Aligning with the shortcut icon.
            val shortcutIconWidth = resources.getDimensionPixelSize(R.dimen.deep_shortcut_icon_size)
            val shortcutPaddingStart = resources.getDimensionPixelSize(
                R.dimen.popup_padding_start)
            xOffset = iconWidth / 2 - shortcutIconWidth / 2 - shortcutPaddingStart
        } else {
            // Aligning with the drag handle.
            val shortcutDragHandleWidth = resources.getDimensionPixelSize(
                R.dimen.deep_shortcut_drag_handle_size)
            val shortcutPaddingEnd = resources.getDimensionPixelSize(
                R.dimen.popup_padding_end)
            xOffset = iconWidth / 2 - shortcutDragHandleWidth / 2 - shortcutPaddingEnd
        }
        x += if (mIsLeftAligned) xOffset else -xOffset

        // Open above icon if there is room.
        val iconHeight = mTempRect.height()
        var y = mTempRect.top - height
        mIsAboveIcon = y > dragLayer.top + insets.top
        if (!mIsAboveIcon) {
            y = mTempRect.top + iconHeight + extraVerticalSpace
        }

        // Insets are added later, so subtract them now.
        x -= insets.left
        y -= insets.top

        mGravity = 0
        if (y + height > dragLayer.bottom - insets.bottom) {
            // The container is opening off the screen, so just center it in the drag layer instead.
            mGravity = Gravity.CENTER_VERTICAL
            // Put the container next to the icon, preferring the right side in ltr (left in rtl).
            val rightSide = leftAlignedX + iconWidth - insets.left
            val leftSide = rightAlignedX - iconWidth - insets.left
            if (!mIsRtl) {
                if (rightSide + width < dragLayer.right) {
                    x = rightSide
                    mIsLeftAligned = true
                } else {
                    x = leftSide
                    mIsLeftAligned = false
                }
            } else {
                if (leftSide > dragLayer.left) {
                    x = leftSide
                    mIsLeftAligned = false
                } else {
                    x = rightSide
                    mIsLeftAligned = true
                }
            }
            mIsAboveIcon = true
        }

        this.x = x.toFloat()
        if (Gravity.isVertical(mGravity)) {
            return
        }

        val lp = layoutParams as FrameLayout.LayoutParams
        val arrowLp = mArrow.layoutParams as FrameLayout.LayoutParams
        if (mIsAboveIcon) {
            lp.gravity = Gravity.BOTTOM
            arrowLp.gravity = lp.gravity
            lp.bottomMargin = getPopupContainer().height - y - measuredHeight - insets.top
            arrowLp.bottomMargin = lp.bottomMargin - arrowLp.height - mArrowOffset - insets.bottom
        } else {
            lp.gravity = Gravity.TOP
            arrowLp.gravity = lp.gravity
            lp.topMargin = y + insets.top
            arrowLp.topMargin = lp.topMargin - insets.top - arrowLp.height - mArrowOffset
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)

        // enforce contained is within screen
        val dragLayer: ViewGroup = getPopupContainer()
        if (translationX + l < 0 || translationX + r > dragLayer.width) {
            // If we are still off screen, center horizontally too.
            mGravity = mGravity or Gravity.CENTER_HORIZONTAL
        }

        if (Gravity.isHorizontal(mGravity)) {
            x = (dragLayer.width / 2 - measuredWidth / 2).toFloat()
            mArrow.visibility = INVISIBLE
        }
        if (Gravity.isVertical(mGravity)) {
            y = (dragLayer.height / 2 - measuredHeight / 2).toFloat()
        }
    }

    private fun animateOpen() {
        visibility = VISIBLE

        val openAnim = AnimatorSet()
        val res = resources
        val revealDuration = res.getInteger(R.integer.config_popupOpenCloseDuration).toLong()
        val arrowDuration = res.getInteger(R.integer.config_popupArrowOpenCloseDuration).toLong()
        val revealInterpolator: TimeInterpolator = ACCEL_DEACCEL

        // Rectangular reveal.
        mEndRect.set(0, 0, measuredWidth, measuredHeight)
        val revealAnim = createOpenCloseOutlineProvider().createRevealAnimator(this, false)
        revealAnim.duration = revealDuration
        revealAnim.interpolator = revealInterpolator
        // Clip the popup to the initial outline while the notification dot and arrow animate.
        revealAnim.start()
        revealAnim.pause()

        val fadeIn = ValueAnimator.ofFloat(0f, 1f)
        fadeIn.duration = revealDuration + arrowDuration
        fadeIn.interpolator = revealInterpolator
        fadeIn.addUpdateListener { anim ->
            val alpha = anim.animatedValue as Float
            mArrow.alpha = alpha
            this.alpha = if (revealAnim.isStarted) alpha else 0f
        }
        openAnim.play(fadeIn)

        // Animate the arrow.
        mArrow.scaleX = 0f
        mArrow.scaleY = 0f
        val arrowScale: Animator =
            ObjectAnimator.ofFloat(mArrow, LauncherAnimUtils.SCALE_PROPERTY, 1f)
                .setDuration(arrowDuration)

        openAnim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                alpha = 1f
                announceAccessibilityChanges()
                mOpenCloseAnimator = null
            }
        })

        mOpenCloseAnimator = openAnim
        openAnim.playSequentially(arrowScale, revealAnim)
        openAnim.start()
    }

    protected open fun animateClose() {
        if (!mIsOpen) {
            return
        }
        val provider = outlineProvider
        if (provider is RevealOutlineAnimation) {
            provider.getOutline(mEndRect)
        }
        mOpenCloseAnimator?.cancel()
        mIsOpen = false

        val closeAnim = AnimatorSet()
        val res = resources
        val revealInterpolator: TimeInterpolator = ACCEL_DEACCEL
        val revealDuration = res.getInteger(R.integer.config_popupOpenCloseDuration).toLong()
        val arrowDuration = res.getInteger(R.integer.config_popupArrowOpenCloseDuration).toLong()

        // Hide the arrow
        val scaleArrow: Animator =
            ObjectAnimator.ofFloat(mArrow, LauncherAnimUtils.SCALE_PROPERTY, 0f)
                .setDuration(arrowDuration)

        // Rectangular reveal (reversed).
        val revealAnim = createOpenCloseOutlineProvider().createRevealAnimator(this, true)
        revealAnim.duration = revealDuration
        revealAnim.interpolator = revealInterpolator
        closeAnim.playSequentially(revealAnim, scaleArrow)

        val fadeOut = ValueAnimator.ofFloat(alpha, 0f)
        fadeOut.duration = revealDuration + arrowDuration
        fadeOut.interpolator = revealInterpolator
        fadeOut.addUpdateListener { anim ->
            val alpha = anim.animatedValue as Float
            mArrow.alpha = alpha
            this.alpha = if (scaleArrow.isStarted) 0f else alpha
        }
        closeAnim.play(fadeOut)

        onCreateCloseAnimation(closeAnim)
        closeAnim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                mOpenCloseAnimator = null
                if (mDeferContainerRemoval) {
                    visibility = INVISIBLE
                } else {
                    closeComplete()
                }
            }
        })
        mOpenCloseAnimator = closeAnim
        closeAnim.start()
    }

    /**
     * Called when creating the close transition allowing subclass can add additional animations.
     */
    protected open fun onCreateCloseAnimation(anim: AnimatorSet) {}

    private fun createOpenCloseOutlineProvider(): RoundedRectRevealOutlineProvider {
        val res = resources
        var arrowCenterX = res.getDimensionPixelSize(if (mIsLeftAligned xor mIsRtl)
            R.dimen.popup_arrow_horizontal_center_start
        else
            R.dimen.popup_arrow_horizontal_center_end)
        val halfArrowWidth = res.getDimensionPixelSize(R.dimen.popup_arrow_width) / 2
        val arrowCornerRadius = res.getDimension(R.dimen.popup_arrow_corner_radius)
        if (!mIsLeftAligned) {
            arrowCenterX = measuredWidth - arrowCenterX
        }
        val arrowCenterY = if (mIsAboveIcon) measuredHeight else 0

        mStartRect.set(arrowCenterX - halfArrowWidth, arrowCenterY,
            arrowCenterX + halfArrowWidth, arrowCenterY)

        return RoundedRectRevealOutlineProvider(
            arrowCornerRadius, mOutlineRadius, mStartRect, mEndRect)
    }

    /**
     * Closes the popup without animation.
     */
    protected open fun closeComplete() {
        mOpenCloseAnimator?.cancel()
        mOpenCloseAnimator = null
        mIsOpen = false
        mDeferContainerRemoval = false
        getPopupContainer().removeView(this)
        getPopupContainer().removeView(mArrow)
    }

    protected open fun getPopupContainer(): BaseDragLayer<*> = mLauncher.dragLayer
}
