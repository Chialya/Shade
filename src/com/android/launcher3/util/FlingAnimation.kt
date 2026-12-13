
package com.android.launcher3.util

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.animation.ValueAnimator.AnimatorUpdateListener
import android.graphics.PointF
import android.graphics.Rect
import android.view.animation.AnimationUtils
import android.view.animation.DecelerateInterpolator
import com.android.launcher3.ButtonDropTarget
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.dragndrop.DragLayer
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.dragndrop.DragView
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

open class FlingAnimation(
    d: DragObject,
    vel: PointF,
    private val mDropTarget: ButtonDropTarget,
    private val mLauncher: Launcher,
    options: DragOptions?
) : AnimatorUpdateListener, Runnable {

    @JvmField protected val mDragObject: DragObject = d
    @JvmField protected val mDragOptions: DragOptions? = options
    @JvmField protected val mDragLayer: DragLayer = mLauncher.dragLayer
    @JvmField protected val mAlphaInterpolator: TimeInterpolator = DecelerateInterpolator(0.75f)
    @JvmField protected val mUX: Float = vel.x / 1000
    @JvmField protected val mUY: Float = vel.y / 1000

    @JvmField protected var mIconRect: Rect? = null
    @JvmField protected var mFrom: Rect? = null
    @JvmField protected var mDuration = 0
    @JvmField protected var mAnimationTimeFraction = 0f

    @JvmField protected var mAX = 0f
    @JvmField protected var mAY = 0f

    override fun run() {
        mIconRect = mDropTarget.getIconRect(mDragObject)

        // Initiate from
        val from = Rect()
        mFrom = from
        mDragLayer.getViewRectRelativeToSelf(mDragObject.dragView!!, from)
        val scale = mDragObject.dragView!!.scaleX
        val xOffset = (scale - 1f) * mDragObject.dragView!!.measuredWidth / 2f
        val yOffset = (scale - 1f) * mDragObject.dragView!!.measuredHeight / 2f
        from.left = (from.left + xOffset).toInt()
        from.right = (from.right - xOffset).toInt()
        from.top = (from.top + yOffset).toInt()
        from.bottom = (from.bottom - yOffset).toInt()
        mDuration = if (abs(mUY) > abs(mUX)) initFlingUpDuration() else initFlingLeftDuration()

        mAnimationTimeFraction = mDuration.toFloat() / (mDuration + DRAG_END_DELAY)

        // Don't highlight the icon as it's animating
        mDragObject.dragView!!.setColor(0)

        val duration = mDuration + DRAG_END_DELAY
        val startTime = AnimationUtils.currentAnimationTimeMillis()

        // NOTE: Because it takes time for the first frame of animation to actually be
        // called and we expect the animation to be a continuation of the fling, we have
        // to account for the time that has elapsed since the fling finished.  And since
        // we don't have a startDelay, we will always get call to update when we call
        // start() (which we want to ignore).
        val tInterpolator: TimeInterpolator = object : TimeInterpolator {
            private var mCount = -1
            private var mOffset = 0f

            override fun getInterpolation(t: Float): Float {
                if (mCount < 0) {
                    mCount++
                } else if (mCount == 0) {
                    mOffset = min(0.5f,
                        (AnimationUtils.currentAnimationTimeMillis() - startTime).toFloat() /
                                duration)
                    mCount++
                }
                return min(1f, mOffset + t)
            }
        }

        val onAnimationEndRunnable = Runnable {
            mLauncher.stateManager.goToState(NORMAL)
            mDropTarget.completeDrop(mDragObject)
        }

        mDropTarget.onDrop(mDragObject, mDragOptions!!)
        mDragLayer.animateView(mDragObject.dragView!!, this, duration, tInterpolator,
            onAnimationEndRunnable, DragLayer.ANIMATION_END_DISAPPEAR, null)
    }

    /**
     * The fling animation is based on the following system
     * - Apply a constant force in the y direction to causing the fling to decelerate.
     * - The animation runs for the time taken by the object to go out of the screen.
     * - Calculate a constant acceleration in x direction such that the object reaches
     * [mIconRect] in the given time.
     */
    protected open fun initFlingUpDuration(): Int {
        val from = mFrom!!
        val sY = -from.bottom.toFloat()

        var d = mUY * mUY + 2 * sY * MAX_ACCELERATION
        if (d >= 0) {
            // sY can be reached under the MAX_ACCELERATION. Use MAX_ACCELERATION for y direction.
            mAY = MAX_ACCELERATION
        } else {
            // sY is not reachable, decrease the acceleration so that sY is almost reached.
            d = 0f
            mAY = mUY * mUY / (2 * -sY)
        }
        val t = (-mUY - sqrt(d.toDouble())) / mAY

        val sX = -from.exactCenterX() + mIconRect!!.exactCenterX()

        // Find horizontal acceleration such that: u*t + a*t*t/2 = s
        mAX = ((sX - t * mUX) * 2 / (t * t)).toFloat()
        return Math.round(t).toInt()
    }

    /**
     * The fling animation is based on the following system
     * - Apply a constant force in the x direction to causing the fling to decelerate.
     * - The animation runs for the time taken by the object to go out of the screen.
     * - Calculate a constant acceleration in y direction such that the object reaches
     * [mIconRect] in the given time.
     */
    protected open fun initFlingLeftDuration(): Int {
        val from = mFrom!!
        val sX = -from.right.toFloat()

        var d = mUX * mUX + 2 * sX * MAX_ACCELERATION
        if (d >= 0) {
            // sX can be reached under the MAX_ACCELERATION. Use MAX_ACCELERATION for x direction.
            mAX = MAX_ACCELERATION
        } else {
            // sX is not reachable, decrease the acceleration so that sX is almost reached.
            d = 0f
            mAX = mUX * mUX / (2 * -sX)
        }
        val t = (-mUX - sqrt(d.toDouble())) / mAX

        val sY = -from.exactCenterY() + mIconRect!!.exactCenterY()

        // Find vertical acceleration such that: u*t + a*t*t/2 = s
        mAY = ((sY - t * mUY) * 2 / (t * t)).toFloat()
        return Math.round(t).toInt()
    }

    override fun onAnimationUpdate(animation: ValueAnimator) {
        var t = animation.animatedFraction
        t = if (t > mAnimationTimeFraction) 1f else t / mAnimationTimeFraction
        val from = mFrom!!
        val dragView = mDragLayer.animatedView as DragView
        val time = t * mDuration
        dragView.translationX = time * mUX + from.left + mAX * time * time / 2
        dragView.translationY = time * mUY + from.top + mAY * time * time / 2
        dragView.alpha = 1f - mAlphaInterpolator.getInterpolation(t)
    }

    private companion object {
        /**
         * Maximum acceleration in one dimension (pixels per milliseconds)
         */
        const val MAX_ACCELERATION = 0.5f
        const val DRAG_END_DELAY = 300
    }
}
