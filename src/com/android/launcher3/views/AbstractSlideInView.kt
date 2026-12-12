/*
 * Copyright (C) 2017 The Android Open Source Project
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
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Context
import android.util.AttributeSet
import android.util.Property
import android.view.MotionEvent
import android.view.View
import android.view.animation.Interpolator
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.Launcher
import com.android.launcher3.Utilities
import com.android.launcher3.anim.Interpolators
import com.android.launcher3.anim.Interpolators.scrollInterpolatorForVelocity
import com.android.launcher3.touch.BaseSwipeDetector
import com.android.launcher3.touch.SingleAxisSwipeDetector

/**
 * Extension of AbstractFloatingView with common methods for sliding in from bottom
 */
abstract class AbstractSlideInView(context: Context, attrs: AttributeSet?, defStyleAttr: Int) :
    AbstractFloatingView(context, attrs, defStyleAttr), SingleAxisSwipeDetector.Listener {

    @JvmField
    protected val mLauncher: Launcher = Launcher.getLauncher(context)
    @JvmField
    protected val mSwipeDetector: SingleAxisSwipeDetector
    @JvmField
    protected val mOpenCloseAnimator: ObjectAnimator

    protected lateinit var mContent: View
    @JvmField
    protected var mScrollInterpolator: Interpolator = Interpolators.SCROLL_CUBIC

    // range [0, 1], 0=> completely open, 1=> completely closed
    @JvmField
    protected var mTranslationShift = TRANSLATION_SHIFT_CLOSED

    @JvmField
    protected var mNoIntercept = false

    init {
        mSwipeDetector = SingleAxisSwipeDetector(context, this,
            SingleAxisSwipeDetector.VERTICAL)

        mOpenCloseAnimator = ObjectAnimator.ofPropertyValuesHolder(this)
        mOpenCloseAnimator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                mSwipeDetector.finishedScrolling()
                announceAccessibilityChanges()
            }
        })
    }

    protected open fun setTranslationShift(translationShift: Float) {
        mTranslationShift = translationShift
        mContent.translationY = mTranslationShift * mContent.height
    }

    override fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (mNoIntercept) {
            return false
        }

        val directionsToDetectScroll = if (mSwipeDetector.isIdleState)
            SingleAxisSwipeDetector.DIRECTION_NEGATIVE else 0
        mSwipeDetector.setDetectableScrollConditions(
            directionsToDetectScroll, false)
        mSwipeDetector.onTouchEvent(ev)
        return mSwipeDetector.isDraggingOrSettling ||
                !getPopupContainer().isEventOverView(mContent, ev)
    }

    override fun onControllerTouchEvent(ev: MotionEvent): Boolean {
        mSwipeDetector.onTouchEvent(ev)
        if (ev.action == MotionEvent.ACTION_UP && mSwipeDetector.isIdleState &&
            !isOpeningAnimationRunning()) {
            // If we got ACTION_UP without ever starting swipe, close the panel.
            if (!getPopupContainer().isEventOverView(mContent, ev)) {
                close(true)
            }
        }
        return true
    }

    private fun isOpeningAnimationRunning(): Boolean = mIsOpen && mOpenCloseAnimator.isRunning

    /* SingleAxisSwipeDetector.Listener */

    override fun onDragStart(start: Boolean) {}

    override fun onDrag(displacement: Float): Boolean {
        val range = mContent.height.toFloat()
        val bounded = Utilities.boundToRange(displacement, 0f, range)
        setTranslationShift(bounded / range)
        return true
    }

    override fun onDragEnd(velocity: Float) {
        if ((mSwipeDetector.isFling(velocity) && velocity > 0) || mTranslationShift > 0.5f) {
            mScrollInterpolator = scrollInterpolatorForVelocity(velocity)
            mOpenCloseAnimator.duration = BaseSwipeDetector.calculateDuration(
                velocity, TRANSLATION_SHIFT_CLOSED - mTranslationShift)
            close(true)
        } else {
            mOpenCloseAnimator.setValues(PropertyValuesHolder.ofFloat(
                TRANSLATION_SHIFT, TRANSLATION_SHIFT_OPENED))
            mOpenCloseAnimator.setDuration(
                BaseSwipeDetector.calculateDuration(velocity, mTranslationShift))
                .interpolator = Interpolators.DEACCEL
            mOpenCloseAnimator.start()
        }
    }

    protected fun handleClose(animate: Boolean, defaultDuration: Long) {
        if (!mIsOpen) {
            return
        }
        if (!animate) {
            mOpenCloseAnimator.cancel()
            setTranslationShift(TRANSLATION_SHIFT_CLOSED)
            onCloseComplete()
            return
        }
        mOpenCloseAnimator.setValues(
            PropertyValuesHolder.ofFloat(TRANSLATION_SHIFT, TRANSLATION_SHIFT_CLOSED))
        mOpenCloseAnimator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                onCloseComplete()
            }
        })
        if (mSwipeDetector.isIdleState) {
            mOpenCloseAnimator
                .setDuration(defaultDuration)
                .interpolator = Interpolators.ACCEL
        } else {
            mOpenCloseAnimator.interpolator = mScrollInterpolator
        }
        mOpenCloseAnimator.start()
    }

    protected open fun onCloseComplete() {
        mIsOpen = false
        getPopupContainer().removeView(this)
    }

    protected open fun getPopupContainer(): BaseDragLayer<*> = mLauncher.dragLayer

    companion object {
        @JvmField
        val TRANSLATION_SHIFT: Property<AbstractSlideInView, Float> =
            object : Property<AbstractSlideInView, Float>(Float::class.java, "translationShift") {
                override fun get(view: AbstractSlideInView): Float = view.mTranslationShift

                override fun set(view: AbstractSlideInView, value: Float) {
                    view.setTranslationShift(value)
                }
            }
        const val TRANSLATION_SHIFT_CLOSED = 1f
        const val TRANSLATION_SHIFT_OPENED = 0f
    }
}
