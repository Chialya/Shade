/*
 * Copyright (C) 2013 The Android Open Source Project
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

import android.animation.ValueAnimator
import android.animation.ValueAnimator.AnimatorUpdateListener
import android.util.Log
import android.view.View
import android.view.View.OnAttachStateChangeListener
import android.view.ViewTreeObserver.OnDrawListener
import com.android.launcher3.util.DefaultDisplay.Companion.getSingleFrameMs

/*
 *  This is a helper class that listens to updates from the corresponding animation.
 *  For the first two frames, it adjusts the current play time of the animation to
 *  prevent jank at the beginning of the animation
 */
class FirstFrameAnimatorHelper(target: View) : OnDrawListener, OnAttachStateChangeListener {

    private var mRootView: View? = null
    private var mGlobalFrameCount: Long = 0

    init {
        target.addOnAttachStateChangeListener(this)
        if (target.isAttachedToWindow) {
            onViewAttachedToWindow(target)
        }
    }

    fun <T : ValueAnimator> addTo(anim: T): T {
        anim.addUpdateListener(MyListener())
        return anim
    }

    override fun onDraw() {
        mGlobalFrameCount++
    }

    override fun onViewAttachedToWindow(view: View) {
        val root = view.rootView
        mRootView = root
        root.viewTreeObserver.addOnDrawListener(this)
    }

    override fun onViewDetachedFromWindow(view: View) {
        mRootView?.let {
            it.viewTreeObserver.removeOnDrawListener(this)
            mRootView = null
        }
    }

    private inner class MyListener : AnimatorUpdateListener {

        private var mStartFrame: Long = 0
        private var mStartTime: Long = -1
        private var mHandlingOnAnimationUpdate = false
        private var mAdjustedSecondFrameTime = false

        override fun onAnimationUpdate(animation: ValueAnimator) {
            val currentTime = System.currentTimeMillis()
            if (mStartTime == -1L) {
                mStartFrame = mGlobalFrameCount
                mStartTime = currentTime
            }

            val currentPlayTime = animation.currentPlayTime
            val isFinalFrame = 1f.compareTo(animation.animatedFraction) == 0
            val rootView = mRootView

            if (!mHandlingOnAnimationUpdate &&
                rootView != null &&
                rootView.windowVisibility == View.VISIBLE &&
                // If the current play time exceeds the duration, or the animated fraction is 1,
                // the animation will get finished, even if we call setCurrentPlayTime --
                // therefore don't adjust the animation in that case
                currentPlayTime < animation.duration && !isFinalFrame
            ) {
                mHandlingOnAnimationUpdate = true
                val frameNum = mGlobalFrameCount - mStartFrame

                // If we haven't drawn our first frame, reset the time to t = 0
                // (give up after MAX_DELAY ms of waiting though - might happen, for example, if we
                // are no longer in the foreground and no frames are being rendered ever)
                if (frameNum == 0L && currentTime < mStartTime + MAX_DELAY && currentPlayTime > 0) {
                    // The first frame on animations doesn't always trigger an invalidate...
                    // force an invalidate here to make sure the animation continues to advance
                    rootView.invalidate()
                    animation.currentPlayTime = 0
                    // For the second frame, if the first frame took more than 16ms,
                    // adjust the start time and pretend it took only 16ms anyway. This
                    // prevents a large jump in the animation due to an expensive first frame
                } else {
                    val singleFrameMS = getSingleFrameMs(rootView.context)
                    if (frameNum == 1L && currentTime < mStartTime + MAX_DELAY &&
                        !mAdjustedSecondFrameTime &&
                        currentTime > mStartTime + singleFrameMS &&
                        currentPlayTime > singleFrameMS
                    ) {
                        animation.currentPlayTime = singleFrameMS.toLong()
                        mAdjustedSecondFrameTime = true
                    } else {
                        if (frameNum > 1) {
                            rootView.post { animation.removeUpdateListener(this) }
                        }
                        if (DEBUG) print(animation)
                    }
                }
                mHandlingOnAnimationUpdate = false
            } else {
                if (DEBUG) print(animation)
            }
        }

        fun print(animation: ValueAnimator) {
            val flatFraction = animation.currentPlayTime / animation.duration.toFloat()
            Log.d(
                TAG, mGlobalFrameCount.toString() +
                        "(" + (mGlobalFrameCount - mStartFrame) + ") " + mRootView + " dirty? " +
                        mRootView?.isDirty + " " + flatFraction + " " + this + " " + animation
            )
        }
    }

    companion object {
        private const val TAG = "FirstFrameAnimatorHlpr"
        private const val DEBUG = false
        private const val MAX_DELAY = 1000
    }
}
