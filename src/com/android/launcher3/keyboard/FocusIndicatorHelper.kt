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

package com.android.launcher3.keyboard

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.RectEvaluator
import android.animation.ValueAnimator
import android.animation.ValueAnimator.AnimatorUpdateListener
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.Property
import android.view.View
import android.view.View.OnFocusChangeListener
import com.android.launcher3.R

/**
 * A helper class to draw background of a focused view.
 */
abstract class FocusIndicatorHelper(private val mContainer: View) :
    OnFocusChangeListener, AnimatorUpdateListener {

    private val mPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mMaxAlpha: Int

    private val mDirtyRect = Rect()
    private var mIsDirty = false

    private var mLastFocusedView: View? = null

    private var mCurrentView: View? = null
    private var mTargetView: View? = null
    /**
     * The fraction indicating the position of the focusRect between [mCurrentView]
     * & [mTargetView]
     */
    private var mShift = 0f

    private var mCurrentAnimation: ObjectAnimator? = null
    private var mAlpha = 0f

    init {
        val color = mContainer.resources.getColor(R.color.focused_background, null)
        mMaxAlpha = Color.alpha(color)
        mPaint.color = -0x1000000 or color

        setAlpha(0f)
        mShift = 0f
    }

    protected open fun setAlpha(alpha: Float) {
        mAlpha = alpha
        mPaint.alpha = (mAlpha * mMaxAlpha).toInt()
    }

    override fun onAnimationUpdate(animation: ValueAnimator) {
        invalidateDirty()
    }

    protected open fun invalidateDirty() {
        val wasDirty = mIsDirty
        mIsDirty = false
        if (wasDirty || getDrawRect() != null) {
            mContainer.invalidate()
        }
    }

    fun draw(c: Canvas) {
        if (mAlpha > 0) {
            val newRect = getDrawRect()
            if (newRect != null) {
                mDirtyRect.set(newRect)
                c.drawRect(mDirtyRect, mPaint)
                mIsDirty = true
            }
        }
    }

    private fun getDrawRect(): Rect? {
        val currentView = mCurrentView
        if (currentView != null && currentView.isAttachedToWindow) {
            viewToRect(currentView, sTempRect1)

            val targetView = mTargetView
            return if (mShift > 0 && targetView != null) {
                viewToRect(targetView, sTempRect2)
                RECT_EVALUATOR.evaluate(mShift, sTempRect1, sTempRect2)
            } else {
                sTempRect1
            }
        }
        return null
    }

    override fun onFocusChange(v: View, hasFocus: Boolean) {
        if (hasFocus) {
            endCurrentAnimation()

            if (mAlpha > MIN_VISIBLE_ALPHA) {
                mTargetView = v

                mCurrentAnimation = ObjectAnimator.ofPropertyValuesHolder(this,
                    PropertyValuesHolder.ofFloat(ALPHA, 1f),
                    PropertyValuesHolder.ofFloat(SHIFT, 1f)).also {
                    it.addListener(ViewSetListener(v, true))
                }
            } else {
                setCurrentView(v)

                mCurrentAnimation = ObjectAnimator.ofPropertyValuesHolder(this,
                    PropertyValuesHolder.ofFloat(ALPHA, 1f))
            }

            mLastFocusedView = v
        } else {
            if (mLastFocusedView === v) {
                mLastFocusedView = null
                endCurrentAnimation()
                mCurrentAnimation = ObjectAnimator.ofPropertyValuesHolder(this,
                    PropertyValuesHolder.ofFloat(ALPHA, 0f)).also {
                    it.addListener(ViewSetListener(null, false))
                }
            }
        }

        // invalidate once
        invalidateDirty()

        mLastFocusedView = if (hasFocus) v else null
        mCurrentAnimation?.let {
            it.addUpdateListener(this)
            it.setDuration(ANIM_DURATION).start()
        }
    }

    protected open fun endCurrentAnimation() {
        mCurrentAnimation?.let {
            it.cancel()
            mCurrentAnimation = null
        }
    }

    protected open fun setCurrentView(v: View?) {
        mCurrentView = v
        mShift = 0f
        mTargetView = null
    }

    /**
     * Gets the position of `v` relative to [mContainer].
     */
    abstract fun viewToRect(v: View, outRect: Rect)

    private inner class ViewSetListener(
        private val mViewToSet: View?, private val mCallOnCancel: Boolean
    ) : AnimatorListenerAdapter() {
        private var mCalled = false

        override fun onAnimationCancel(animation: Animator) {
            if (!mCallOnCancel) {
                mCalled = true
            }
        }

        override fun onAnimationEnd(animation: Animator) {
            if (!mCalled) {
                setCurrentView(mViewToSet)
                mCalled = true
            }
        }
    }

    /**
     * Simple subclass which assumes that the target view is a child of the container.
     */
    open class SimpleFocusIndicatorHelper(container: View) : FocusIndicatorHelper(container) {

        override fun viewToRect(v: View, outRect: Rect) {
            outRect.set(v.left, v.top, v.right, v.bottom)
        }
    }

    companion object {
        private const val MIN_VISIBLE_ALPHA = 0.2f
        private const val ANIM_DURATION: Long = 150

        @JvmField
        val ALPHA: Property<FocusIndicatorHelper, Float> =
            object : Property<FocusIndicatorHelper, Float>(Float::class.javaPrimitiveType, "alpha") {
                override fun set(`object`: FocusIndicatorHelper, value: Float) {
                    `object`.setAlpha(value)
                }

                override fun get(`object`: FocusIndicatorHelper): Float = `object`.mAlpha
            }

        @JvmField
        val SHIFT: Property<FocusIndicatorHelper, Float> =
            object : Property<FocusIndicatorHelper, Float>(Float::class.javaPrimitiveType, "shift") {

                override fun set(`object`: FocusIndicatorHelper, value: Float) {
                    `object`.mShift = value
                }

                override fun get(`object`: FocusIndicatorHelper): Float = `object`.mShift
            }

        private val RECT_EVALUATOR = RectEvaluator(Rect())
        private val sTempRect1 = Rect()
        private val sTempRect2 = Rect()
    }
}
