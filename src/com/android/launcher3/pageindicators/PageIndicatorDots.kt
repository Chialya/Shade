/*
 * Copyright (C) 2016 The Android Open Source Project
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

package com.android.launcher3.pageindicators

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Paint.Style
import android.graphics.RectF
import android.util.AttributeSet
import android.util.Property
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.Interpolator
import android.view.animation.OvershootInterpolator
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.util.Themes

/**
 * [PageIndicator] which shows dots per page. The active page is shown with the current
 * accent color.
 */
open class PageIndicatorDots @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), PageIndicator {

    private val mCirclePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mDotRadius: Float
    private val mActiveColor: Int
    private val mInActiveColor: Int
    private val mIsRtl: Boolean

    private var mNumPages = 0
    private var mActivePage = 0

    /**
     * The current position of the active dot including the animation progress.
     * For ex:
     *   0.0  => Active dot is at position 0
     *   0.33 => Active dot is at position 0 and is moving towards 1
     *   0.50 => Active dot is at position [0, 1]
     *   0.77 => Active dot has left position 0 and is collapsing towards position 1
     *   1.0  => Active dot is at position 1
     */
    private var mCurrentPosition = 0f
    private var mFinalPosition = 0f
    private var mAnimator: ObjectAnimator? = null

    private var mEntryAnimationRadiusFactors: FloatArray? = null

    init {
        mCirclePaint.style = Style.FILL
        mDotRadius = resources.getDimension(R.dimen.page_indicator_dot_size) / 2
        outlineProvider = MyOutlineProver()

        mActiveColor = Themes.getColorAccent(context)
        mInActiveColor = Themes.getAttrColor(context, android.R.attr.colorControlHighlight)

        mIsRtl = Utilities.isRtl(resources)
    }

    override fun setScroll(currentScroll: Int, totalScroll: Int) {
        var currentScroll = currentScroll
        if (mNumPages > 1) {
            if (mIsRtl) {
                currentScroll = totalScroll - currentScroll
            }
            val scrollPerPage = totalScroll / (mNumPages - 1)
            val pageToLeft = currentScroll / scrollPerPage
            val pageToLeftScroll = pageToLeft * scrollPerPage
            val pageToRightScroll = pageToLeftScroll + scrollPerPage

            val scrollThreshold = SHIFT_THRESHOLD * scrollPerPage
            if (currentScroll < pageToLeftScroll + scrollThreshold) {
                // scroll is within the left page's threshold
                animateToPosition(pageToLeft.toFloat())
            } else if (currentScroll > pageToRightScroll - scrollThreshold) {
                // scroll is far enough from left page to go to the right page
                animateToPosition((pageToLeft + 1).toFloat())
            } else {
                // scroll is between left and right page
                animateToPosition(pageToLeft + SHIFT_PER_ANIMATION)
            }
        }
    }

    private fun animateToPosition(position: Float) {
        mFinalPosition = position
        if (Math.abs(mCurrentPosition - mFinalPosition) < SHIFT_THRESHOLD) {
            mCurrentPosition = mFinalPosition
        }
        if (mAnimator == null && mCurrentPosition.compareTo(mFinalPosition) != 0) {
            val positionForThisAnim = if (mCurrentPosition > mFinalPosition)
                mCurrentPosition - SHIFT_PER_ANIMATION else mCurrentPosition + SHIFT_PER_ANIMATION
            val animator = ObjectAnimator.ofFloat(this, CURRENT_POSITION, positionForThisAnim)
            mAnimator = animator
            animator.addListener(AnimationCycleListener())
            animator.duration = ANIMATION_DURATION
            animator.start()
        }
    }

    fun stopAllAnimations() {
        mAnimator?.let {
            it.cancel()
            mAnimator = null
        }
        mFinalPosition = mActivePage.toFloat()
        CURRENT_POSITION.set(this, mFinalPosition)
    }

    /**
     * Sets up up the page indicator to play the entry animation.
     * [playEntryAnimation] must be called after this.
     */
    fun prepareEntryAnimation() {
        mEntryAnimationRadiusFactors = FloatArray(mNumPages)
        invalidate()
    }

    fun playEntryAnimation() {
        val count = mEntryAnimationRadiusFactors!!.size
        if (count == 0) {
            mEntryAnimationRadiusFactors = null
            invalidate()
            return
        }

        val interpolator: Interpolator = OvershootInterpolator(ENTER_ANIMATION_OVERSHOOT_TENSION)
        val animSet = AnimatorSet()
        for (i in 0 until count) {
            val anim = ValueAnimator.ofFloat(0f, 1f).setDuration(ENTER_ANIMATION_DURATION.toLong())
            anim.addUpdateListener { animation ->
                mEntryAnimationRadiusFactors!![i] = animation.animatedValue as Float
                invalidate()
            }
            anim.interpolator = interpolator
            anim.startDelay = (ENTER_ANIMATION_START_DELAY + ENTER_ANIMATION_STAGGERED_DELAY * i).toLong()
            animSet.play(anim)
        }

        animSet.addListener(object : AnimatorListenerAdapter() {

            override fun onAnimationEnd(animation: Animator) {
                mEntryAnimationRadiusFactors = null
                invalidateOutline()
                invalidate()
            }
        })
        animSet.start()
    }

    override fun setActiveMarker(activePage: Int) {
        if (mActivePage != activePage) {
            mActivePage = activePage
        }
    }

    override fun setMarkersCount(numMarkers: Int) {
        mNumPages = numMarkers
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Add extra spacing of mDotRadius on all sides so than entry animation could be run.
        val width = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY)
            MeasureSpec.getSize(widthMeasureSpec) else ((mNumPages * 3 + 2) * mDotRadius).toInt()
        val height = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY)
            MeasureSpec.getSize(heightMeasureSpec) else (4 * mDotRadius).toInt()
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        // Draw all page indicators;
        var circleGap = 3 * mDotRadius
        val startX = (width - mNumPages * circleGap + mDotRadius) / 2

        var x = startX + mDotRadius
        val y = (height / 2).toFloat()

        val factors = mEntryAnimationRadiusFactors
        if (factors != null) {
            // During entry animation, only draw the circles
            if (mIsRtl) {
                x = width - x
                circleGap = -circleGap
            }
            for (i in factors.indices) {
                mCirclePaint.color = if (i == mActivePage) mActiveColor else mInActiveColor
                canvas.drawCircle(x, y, mDotRadius * factors[i], mCirclePaint)
                x += circleGap
            }
        } else {
            mCirclePaint.color = mInActiveColor
            for (i in 0 until mNumPages) {
                canvas.drawCircle(x, y, mDotRadius, mCirclePaint)
                x += circleGap
            }

            mCirclePaint.color = mActiveColor
            canvas.drawRoundRect(getActiveRect(), mDotRadius, mDotRadius, mCirclePaint)
        }
    }

    private fun getActiveRect(): RectF {
        val startCircle = mCurrentPosition.toInt().toFloat()
        var delta = mCurrentPosition - startCircle
        val diameter = 2 * mDotRadius
        val circleGap = 3 * mDotRadius
        val startX = (width - mNumPages * circleGap + mDotRadius) / 2

        sTempRect.top = height * 0.5f - mDotRadius
        sTempRect.bottom = height * 0.5f + mDotRadius
        sTempRect.left = startX + startCircle * circleGap
        sTempRect.right = sTempRect.left + diameter

        if (delta < SHIFT_PER_ANIMATION) {
            // dot is capturing the right circle.
            sTempRect.right += delta * circleGap * 2
        } else {
            // Dot is leaving the left circle.
            sTempRect.right += circleGap

            delta -= SHIFT_PER_ANIMATION
            sTempRect.left += delta * circleGap * 2
        }

        if (mIsRtl) {
            val rectWidth = sTempRect.width()
            sTempRect.right = width - sTempRect.left
            sTempRect.left = sTempRect.right - rectWidth
        }
        return sTempRect
    }

    private inner class MyOutlineProver : ViewOutlineProvider() {

        override fun getOutline(view: View, outline: Outline) {
            if (mEntryAnimationRadiusFactors == null) {
                val activeRect = getActiveRect()
                outline.setRoundRect(
                    activeRect.left.toInt(),
                    activeRect.top.toInt(),
                    activeRect.right.toInt(),
                    activeRect.bottom.toInt(),
                    mDotRadius
                )
            }
        }
    }

    /**
     * Listener for keep running the animation until the final state is reached.
     */
    private inner class AnimationCycleListener : AnimatorListenerAdapter() {

        private var mCancelled = false

        override fun onAnimationCancel(animation: Animator) {
            mCancelled = true
        }

        override fun onAnimationEnd(animation: Animator) {
            if (!mCancelled) {
                mAnimator = null
                animateToPosition(mFinalPosition)
            }
        }
    }

    companion object {
        private const val SHIFT_PER_ANIMATION = 0.5f
        private const val SHIFT_THRESHOLD = 0.1f
        private const val ANIMATION_DURATION: Long = 150

        private const val ENTER_ANIMATION_START_DELAY = 300
        private const val ENTER_ANIMATION_STAGGERED_DELAY = 150
        private const val ENTER_ANIMATION_DURATION = 400

        // This value approximately overshoots to 1.5 times the original size.
        private const val ENTER_ANIMATION_OVERSHOOT_TENSION = 4.9f

        private val sTempRect = RectF()

        private val CURRENT_POSITION: Property<PageIndicatorDots, Float> =
            object : Property<PageIndicatorDots, Float>(Float::class.javaPrimitiveType, "current_position") {
                override fun get(obj: PageIndicatorDots): Float = obj.mCurrentPosition

                override fun set(obj: PageIndicatorDots, pos: Float) {
                    obj.mCurrentPosition = pos
                    obj.invalidate()
                    obj.invalidateOutline()
                }
            }
    }
}
