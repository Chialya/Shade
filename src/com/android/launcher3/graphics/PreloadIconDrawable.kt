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


package com.android.launcher3.graphics

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Rect
import android.util.Property
import android.util.SparseArray
import com.android.launcher3.FastBitmapDrawable
import com.android.launcher3.ItemInfoWithIcon
import com.android.launcher3.anim.Interpolators
import java.lang.ref.WeakReference

/**
 * Extension of [FastBitmapDrawable] which shows a progress bar around the icon.
 *
 * @param progressPath fixed path in the bounds [0, 0, 100, 100] representing a progress bar.
 */
open class PreloadIconDrawable(
    info: ItemInfoWithIcon,
    progressPath: Path,
    context: Context
) : FastBitmapDrawable(info) {

    private val mTmpMatrix = Matrix()
    private val mPathMeasure = PathMeasure()

    private val mItem: ItemInfoWithIcon = info

    // Path in [0, 100] bounds.
    private val mProgressPath: Path = progressPath

    private val mScaledTrackPath = Path()
    private val mScaledProgressPath = Path()
    private val mProgressPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private var mShadowBitmap: Bitmap? = null
    private val mIndicatorColor: Int

    private var mTrackAlpha = 0
    private var mTrackLength = 0f
    private var mIconScale = 0f

    private var mRanFinishAnimation = false

    // Progress of the internal state. [0, 1] indicates the fraction of completed progress,
    // [1, (1 + COMPLETE_ANIM_FRACTION)] indicates the progress of zoom animation.
    private var mInternalStateProgress = 0f

    private var mCurrentAnim: ObjectAnimator? = null

    init {
        mProgressPaint.style = Paint.Style.STROKE
        mProgressPaint.strokeCap = Paint.Cap.ROUND
        mIndicatorColor = IconPalette.getPreloadProgressColor(context, mIconColor)

        setInternalProgress(0f)
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        mTmpMatrix.setScale(
            (bounds.width() - 2 * PROGRESS_WIDTH - 2 * PROGRESS_GAP) / IconShape.DEFAULT_PATH_SIZE,
            (bounds.height() - 2 * PROGRESS_WIDTH - 2 * PROGRESS_GAP) / IconShape.DEFAULT_PATH_SIZE)
        mTmpMatrix.postTranslate(
            bounds.left + PROGRESS_WIDTH + PROGRESS_GAP,
            bounds.top + PROGRESS_WIDTH + PROGRESS_GAP)

        mProgressPath.transform(mTmpMatrix, mScaledTrackPath)
        val scale = (bounds.width() / IconShape.DEFAULT_PATH_SIZE).toFloat()
        mProgressPaint.strokeWidth = PROGRESS_WIDTH * scale

        mShadowBitmap = getShadowBitmap(bounds.width(), bounds.height(), PROGRESS_GAP * scale)
        mPathMeasure.setPath(mScaledTrackPath, true)
        mTrackLength = mPathMeasure.length

        setInternalProgress(mInternalStateProgress)
    }

    private fun getShadowBitmap(width: Int, height: Int, shadowRadius: Float): Bitmap {
        val key = (width shl 16) or height
        val shadowRef = sShadowCache.get(key)
        var shadow = shadowRef?.get()
        if (shadow != null) {
            return shadow
        }
        shadow = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(shadow)
        mProgressPaint.setShadowLayer(shadowRadius, 0f, 0f, COLOR_SHADOW)
        mProgressPaint.color = COLOR_TRACK
        mProgressPaint.alpha = MAX_PAINT_ALPHA
        c.drawPath(mScaledTrackPath, mProgressPaint)
        mProgressPaint.clearShadowLayer()
        c.setBitmap(null)

        sShadowCache.put(key, WeakReference(shadow))
        return shadow
    }

    public override fun drawInternal(canvas: Canvas, bounds: Rect) {
        if (mRanFinishAnimation) {
            super.drawInternal(canvas, bounds)
            return
        }

        // Draw track.
        mProgressPaint.color = mIndicatorColor
        mProgressPaint.alpha = mTrackAlpha
        mShadowBitmap?.let {
            canvas.drawBitmap(it, bounds.left.toFloat(), bounds.top.toFloat(), mProgressPaint)
        }
        canvas.drawPath(mScaledProgressPath, mProgressPaint)

        val saveCount = canvas.save()
        canvas.scale(mIconScale, mIconScale, bounds.exactCenterX(), bounds.exactCenterY())
        super.drawInternal(canvas, bounds)
        canvas.restoreToCount(saveCount)
    }

    /**
     * Updates the install progress based on the level
     */
    override fun onLevelChange(level: Int): Boolean {
        // Run the animation if we have already been bound.
        updateInternalState(level * 0.01f, bounds.width() > 0, false)
        return true
    }

    /**
     * Runs the finish animation if it is has not been run after last call to
     * [onLevelChange]
     */
    fun maybePerformFinishedAnimation() {
        // If the drawable was recently initialized, skip the progress animation.
        if (mInternalStateProgress == 0f) {
            mInternalStateProgress = 1f
        }
        updateInternalState(1 + COMPLETE_ANIM_FRACTION, true, true)
    }

    fun hasNotCompleted(): Boolean = !mRanFinishAnimation

    private fun updateInternalState(finalProgress: Float, animate: Boolean, isFinish: Boolean) {
        var shouldAnimate = animate
        mCurrentAnim?.cancel()
        mCurrentAnim = null

        if (finalProgress.compareTo(mInternalStateProgress) == 0) {
            return
        }
        if (finalProgress < mInternalStateProgress) {
            shouldAnimate = false
        }
        if (!shouldAnimate || mRanFinishAnimation) {
            setInternalProgress(finalProgress)
        } else {
            val anim = ObjectAnimator.ofFloat(this, INTERNAL_STATE, finalProgress)
            mCurrentAnim = anim
            anim.duration = ((finalProgress - mInternalStateProgress) * DURATION_SCALE).toLong()
            anim.interpolator = Interpolators.LINEAR
            if (isFinish) {
                anim.addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        mRanFinishAnimation = true
                    }
                })
            }
            anim.start()
        }
    }

    /**
     * Sets the internal progress and updates the UI accordingly
     * for progress <= 0:
     * - icon in the small scale and disabled state
     * - progress track is visible
     * - progress bar is not visible
     * for 0 < progress < 1
     * - icon in the small scale and disabled state
     * - progress track is visible
     * - progress bar is visible with dominant color. Progress bar is drawn as a fraction of
     * [mScaledTrackPath].
     * @see PathMeasure.getSegment
     * for 1 <= progress < (1 + COMPLETE_ANIM_FRACTION)
     * - we calculate fraction of progress in the above range
     * - progress track is drawn with alpha based on fraction
     * - progress bar is drawn at 100% with alpha based on fraction
     * - icon is scaled up based on fraction and is drawn in enabled state
     * for progress >= (1 + COMPLETE_ANIM_FRACTION)
     * - only icon is drawn in normal state
     */
    private fun setInternalProgress(progress: Float) {
        mInternalStateProgress = progress
        if (progress <= 0) {
            mIconScale = SMALL_SCALE
            mScaledTrackPath.reset()
            mTrackAlpha = MAX_PAINT_ALPHA
            setIsDisabled(true)
        }

        if (progress < 1 && progress > 0) {
            mPathMeasure.getSegment(0f, progress * mTrackLength, mScaledProgressPath, true)
            mIconScale = SMALL_SCALE
            mTrackAlpha = MAX_PAINT_ALPHA
            setIsDisabled(true)
        } else if (progress >= 1) {
            setIsDisabled(mItem.isDisabled)
            mScaledTrackPath.set(mScaledProgressPath)
            val fraction = (progress - 1) / COMPLETE_ANIM_FRACTION

            if (fraction >= 1) {
                // Animation has completed
                mIconScale = 1f
                mTrackAlpha = 0
            } else {
                mTrackAlpha = Math.round((1 - fraction) * MAX_PAINT_ALPHA)
                mIconScale = SMALL_SCALE + (1 - SMALL_SCALE) * fraction
            }
        }
        invalidateSelf()
    }

    companion object {
        private val INTERNAL_STATE: Property<PreloadIconDrawable, Float> =
            object : Property<PreloadIconDrawable, Float>(
                java.lang.Float.TYPE, "internalStateProgress") {
                override fun get(obj: PreloadIconDrawable): Float = obj.mInternalStateProgress

                override fun set(obj: PreloadIconDrawable, value: Float) {
                    obj.setInternalProgress(value)
                }
            }

        private const val PROGRESS_WIDTH = 7f
        private const val PROGRESS_GAP = 2f
        private const val MAX_PAINT_ALPHA = 255

        private const val DURATION_SCALE = 500L

        // The smaller the number, the faster the animation would be.
        // Duration = COMPLETE_ANIM_FRACTION * DURATION_SCALE
        private const val COMPLETE_ANIM_FRACTION = 0.3f

        private const val COLOR_TRACK = 0x77EEEEEE
        private const val COLOR_SHADOW = 0x55000000

        private const val SMALL_SCALE = 0.6f

        private val sShadowCache = SparseArray<WeakReference<Bitmap>>()
    }
}
