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
package com.android.launcher3.touch

import android.graphics.PointF
import android.util.Log
import android.view.MotionEvent
import android.view.MotionEvent.INVALID_POINTER_ID
import android.view.VelocityTracker
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.max

/**
 * Scroll/drag/swipe gesture detector.
 *
 * Definition of swipe is different from android system in that this detector handles
 * 'swipe to dismiss', 'swiping up/down a container' but also keeps scrolling state before
 * swipe action happens.
 *
 * @see SingleAxisSwipeDetector
 * @see BothAxesSwipeDetector
 */
abstract class BaseSwipeDetector protected constructor(
    config: ViewConfiguration,
    @JvmField protected val mIsRtl: Boolean
) {

    private val mDownPos = PointF()
    private val mLastPos = PointF()
    @JvmField
    protected val mTouchSlop: Float = config.scaledTouchSlop.toFloat()
    @JvmField
    protected val mMaxVelocity: Float = config.scaledMaximumFlingVelocity.toFloat()

    private var mActivePointerId = INVALID_POINTER_ID
    private var mVelocityTracker: VelocityTracker? = null
    private val mLastDisplacement = PointF()
    private val mDisplacement = PointF()
    @JvmField
    protected var mSubtractDisplacement = PointF()
    private var mState = ScrollState.IDLE

    @JvmField
    protected var mIgnoreSlopWhenSettling = false

    private enum class ScrollState {
        IDLE,
        DRAGGING,      // onDragStart, onDrag
        SETTLING       // onDragEnd
    }

    val downX: Int
        get() = mDownPos.x.toInt()

    val downY: Int
        get() = mDownPos.y.toInt()

    /**
     * There's no touch and there's no animation.
     */
    val isIdleState: Boolean
        get() = mState == ScrollState.IDLE

    val isSettlingState: Boolean
        get() = mState == ScrollState.SETTLING

    val isDraggingState: Boolean
        get() = mState == ScrollState.DRAGGING

    val isDraggingOrSettling: Boolean
        get() = mState == ScrollState.DRAGGING || mState == ScrollState.SETTLING

    fun finishedScrolling() {
        setState(ScrollState.IDLE)
    }

    fun isFling(velocity: Float): Boolean {
        return abs(velocity) > RELEASE_VELOCITY_PX_MS
    }

    fun onTouchEvent(ev: MotionEvent): Boolean {
        val actionMasked = ev.actionMasked
        if (actionMasked == MotionEvent.ACTION_DOWN && mVelocityTracker != null) {
            mVelocityTracker!!.clear()
        }
        if (mVelocityTracker == null) {
            mVelocityTracker = VelocityTracker.obtain()
        }
        mVelocityTracker!!.addMovement(ev)

        when (actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mActivePointerId = ev.getPointerId(0)
                mDownPos.set(ev.x, ev.y)
                mLastPos.set(mDownPos)
                mLastDisplacement.set(0f, 0f)
                mDisplacement.set(0f, 0f)

                if (mState == ScrollState.SETTLING && mIgnoreSlopWhenSettling) {
                    setState(ScrollState.DRAGGING)
                }
            }
            //case MotionEvent.ACTION_POINTER_DOWN:
            MotionEvent.ACTION_POINTER_UP -> {
                val ptrIdx = ev.actionIndex
                val ptrId = ev.getPointerId(ptrIdx)
                if (ptrId == mActivePointerId) {
                    val newPointerIdx = if (ptrIdx == 0) 1 else 0
                    mDownPos.set(
                        ev.getX(newPointerIdx) - (mLastPos.x - mDownPos.x),
                        ev.getY(newPointerIdx) - (mLastPos.y - mDownPos.y)
                    )
                    mLastPos.set(ev.getX(newPointerIdx), ev.getY(newPointerIdx))
                    mActivePointerId = ev.getPointerId(newPointerIdx)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val pointerIndex = ev.findPointerIndex(mActivePointerId)
                if (pointerIndex != INVALID_POINTER_ID) {
                    mDisplacement.set(
                        ev.getX(pointerIndex) - mDownPos.x,
                        ev.getY(pointerIndex) - mDownPos.y
                    )
                    if (mIsRtl) {
                        mDisplacement.x = -mDisplacement.x
                    }

                    // handle state and listener calls.
                    if (mState != ScrollState.DRAGGING && shouldScrollStart(mDisplacement)) {
                        setState(ScrollState.DRAGGING)
                    }
                    if (mState == ScrollState.DRAGGING) {
                        reportDragging(ev)
                    }
                    mLastPos.set(ev.getX(pointerIndex), ev.getY(pointerIndex))
                }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                // These are synthetic events and there is no need to update internal values.
                if (mState == ScrollState.DRAGGING) {
                    setState(ScrollState.SETTLING)
                }
                mVelocityTracker!!.recycle()
                mVelocityTracker = null
            }
            else -> {}
        }
        return true
    }

    //------------------- ScrollState transition diagram -----------------------------------
    //
    // IDLE -> (mDisplacement > mTouchSlop) -> DRAGGING
    // DRAGGING -> (MotionEvent#ACTION_UP, MotionEvent#ACTION_CANCEL) -> SETTLING
    // SETTLING -> (MotionEvent#ACTION_DOWN) -> DRAGGING
    // SETTLING -> (View settled) -> IDLE

    private fun setState(newState: ScrollState) {
        if (DBG) {
            Log.d(TAG, "setState:$mState->$newState")
        }
        // onDragStart and onDragEnd is reported ONLY on state transition
        if (newState == ScrollState.DRAGGING) {
            initializeDragging()
            if (mState == ScrollState.IDLE) {
                reportDragStart(false /* recatch */)
            } else if (mState == ScrollState.SETTLING) {
                reportDragStart(true /* recatch */)
            }
        }
        if (newState == ScrollState.SETTLING) {
            reportDragEnd()
        }

        mState = newState
    }

    private fun initializeDragging() {
        if (mState == ScrollState.SETTLING && mIgnoreSlopWhenSettling) {
            mSubtractDisplacement.set(0f, 0f)
        } else {
            mSubtractDisplacement.x = if (mDisplacement.x > 0) mTouchSlop else -mTouchSlop
            mSubtractDisplacement.y = if (mDisplacement.y > 0) mTouchSlop else -mTouchSlop
        }
    }

    protected abstract fun shouldScrollStart(displacement: PointF): Boolean

    private fun reportDragStart(recatch: Boolean) {
        reportDragStartInternal(recatch)
        if (DBG) {
            Log.d(TAG, "onDragStart recatch:$recatch")
        }
    }

    protected abstract fun reportDragStartInternal(recatch: Boolean)

    private fun reportDragging(event: MotionEvent) {
        if (mDisplacement !== mLastDisplacement) {
            if (DBG) {
                Log.d(TAG, String.format("onDrag disp=%s", mDisplacement))
            }

            mLastDisplacement.set(mDisplacement)
            sTempPoint.set(
                mDisplacement.x - mSubtractDisplacement.x,
                mDisplacement.y - mSubtractDisplacement.y
            )
            reportDraggingInternal(sTempPoint, event)
        }
    }

    protected abstract fun reportDraggingInternal(displacement: PointF, event: MotionEvent)

    private fun reportDragEnd() {
        mVelocityTracker!!.computeCurrentVelocity(1000, mMaxVelocity)
        val velocity = PointF(
            mVelocityTracker!!.xVelocity / 1000,
            mVelocityTracker!!.yVelocity / 1000
        )
        if (mIsRtl) {
            velocity.x = -velocity.x
        }
        if (DBG) {
            Log.d(
                TAG, String.format(
                    "onScrollEnd disp=%.1s, velocity=%.1s",
                    mDisplacement, velocity
                )
            )
        }

        reportDragEndInternal(velocity)
    }

    protected abstract fun reportDragEndInternal(velocity: PointF)

    companion object {
        private const val DBG = false
        private const val TAG = "BaseSwipeDetector"
        private const val ANIMATION_DURATION = 1200f
        /** The minimum release velocity in pixels per millisecond that triggers fling. */
        private const val RELEASE_VELOCITY_PX_MS = 1.0f
        private val sTempPoint = PointF()

        @JvmStatic
        fun calculateDuration(velocity: Float, progressNeeded: Float): Long {
            // TODO: make these values constants after tuning.
            val velocityDivisor = max(2f, abs(0.5f * velocity))
            val travelDistance = max(0.2f, progressNeeded)
            val duration = max(100f, ANIMATION_DURATION / velocityDivisor * travelDistance).toLong()
            if (DBG) {
                Log.d(
                    TAG, String.format(
                        "calculateDuration=%d, v=%f, d=%f", duration, velocity, progressNeeded
                    )
                )
            }
            return duration
        }
    }
}
