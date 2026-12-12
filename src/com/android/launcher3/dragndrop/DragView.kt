/*
 * Copyright (C) 2008 The Android Open Source Project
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
package com.android.launcher3.dragndrop

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.FloatArrayEvaluator
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.android.launcher3.FastBitmapDrawable
import com.android.launcher3.FirstFrameAnimatorHelper
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherSettings
import com.android.launcher3.LauncherState
import com.android.launcher3.LauncherStateManager
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.Utilities.getBadge
import com.android.launcher3.anim.Interpolators
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.Themes
import com.android.launcher3.views.BaseDragLayer

/**
 * Construct the drag view.
 *
 * The registration point is the point inside our view that the touch events should
 * be centered upon.
 * @param launcher The Launcher instance
 * @param bitmap The view that we're dragging around.  We scale it up when we draw it.
 * @param registrationX The x coordinate of the registration point.
 * @param registrationY The y coordinate of the registration point.
 */
class DragView(
    launcher: Launcher,
    bitmap: Bitmap,
    private val mRegistrationX: Int,
    private val mRegistrationY: Int,
    initialScale: Float,
    private val mScaleOnDrop: Float,
    finalScaleDps: Float
) : View(launcher), LauncherStateManager.StateListener {

    private var mDrawBitmap = true
    private val mBitmap: Bitmap = bitmap
    private var mCrossFadeBitmap: Bitmap? = null
    private var mPaint: Paint
    val blurSizeOutline: Int
    val initialScale: Float = initialScale
    private val mTempLoc = IntArray(2)

    var dragVisualizeOffset: Point? = null
    var dragRegion: Rect? = null
    private val mLauncher: Launcher = launcher
    private val mDragLayer: DragLayer = launcher.dragLayer
    private val mDragController: DragController = launcher.dragController
    @JvmField
    val mFirstFrameAnimatorHelper: FirstFrameAnimatorHelper = FirstFrameAnimatorHelper(this)
    private var mHasDrawn = false
    private var mCrossFadeProgress = 0f
    private var mAnimationCancelled = false

    @JvmField
    var mAnim: ValueAnimator

    // The intrinsic icon scale factor is the scale factor for a drag icon over the workspace
    // size.  This is ignored for non-icons.
    /** The scale of the view over the normal workspace icon size. */
    var intrinsicIconScaleFactor = 1f

    private var mCurrentFilter: FloatArray? = null
    private var mFilterAnimator: ValueAnimator? = null

    private var mLastTouchX = 0
    private var mLastTouchY = 0
    private var mAnimatedShiftX = 0
    private var mAnimatedShiftY = 0

    // Below variable only needed IF FeatureFlags.LAUNCHER3_SPRING_ICONS is {@code true}
    private var mBgSpringDrawable: Drawable? = null
    private var mFgSpringDrawable: Drawable? = null
    private var mTranslateX: SpringFloatValue? = null
    private var mTranslateY: SpringFloatValue? = null
    private var mScaledMaskPath: Path? = null
    private var mBadge: Drawable? = null
    private var mBaseFilter: ColorMatrixColorFilter? = null

    init {
        val scale = (bitmap.width + finalScaleDps) / bitmap.width

        // Set the initial scale to avoid any jumps
        scaleX = initialScale
        scaleY = initialScale

        // Animate the view into the correct position
        mAnim = ValueAnimator.ofFloat(0f, 1f)
        mAnim.duration = VIEW_ZOOM_DURATION.toLong()
        mAnim.addUpdateListener { animation ->
            val value = animation.animatedValue as Float
            scaleX = initialScale + (value * (scale - initialScale))
            scaleY = initialScale + (value * (scale - initialScale))
            if (!isAttachedToWindow) {
                animation.cancel()
            }
        }

        mAnim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (!mAnimationCancelled) {
                    mDragController.onDragViewAnimationEnd()
                }
            }
        })

        dragRegion = Rect(0, 0, bitmap.width, bitmap.height)

        // Force a measure, because Workspace uses getMeasuredHeight() before the layout pass
        val ms = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        measure(ms, ms)
        mPaint = Paint(Paint.FILTER_BITMAP_FLAG)

        blurSizeOutline = resources.getDimensionPixelSize(R.dimen.blur_size_medium_outline)
        elevation = resources.getDimension(R.dimen.drag_elevation)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mLauncher.stateManager.addStateListener(this)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mLauncher.stateManager.removeStateListener(this)
    }

    override fun onStateTransitionStart(toState: LauncherState?) {}

    override fun onStateTransitionComplete(finalState: LauncherState?) {
        visibility = if (finalState === LauncherState.NORMAL ||
            finalState === LauncherState.SPRING_LOADED) VISIBLE else INVISIBLE
    }

    /**
     * Initialize {@code #mIconDrawable} if the item can be represented using
     * an [AdaptiveIconDrawable] or [FolderAdaptiveIcon].
     */
    fun setItemInfo(info: ItemInfo) {
        if (info.itemType != LauncherSettings.Favorites.ITEM_TYPE_APPLICATION &&
            info.itemType != LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT &&
            info.itemType != LauncherSettings.Favorites.ITEM_TYPE_FOLDER) {
            return
        }
        // Load the adaptive icon on a background thread and add the view in ui thread.
        MODEL_EXECUTOR.handler.postAtFrontOfQueue(Runnable {
            val outObj = arrayOfNulls<Any>(1)
            val w = mBitmap.width
            val h = mBitmap.height
            val dr = Utilities.getFullDrawable(mLauncher, info, w, h,
                false /* flattenDrawable */, outObj)

            if (dr is AdaptiveIconDrawable) {
                val blurMargin = mLauncher.resources
                    .getDimension(R.dimen.blur_size_medium_outline).toInt() / 2

                val bounds = Rect(0, 0, w, h)
                bounds.inset(blurMargin, blurMargin)
                // Badge is applied after icon normalization so the bounds for badge should not
                // be scaled down due to icon normalization.
                val badgeBounds = Rect(bounds)
                val badge = getBadge(mLauncher, info, outObj[0])
                badge.bounds = badgeBounds
                mBadge = badge

                // Do not draw the background in case of folder as its translucent
                mDrawBitmap = dr !is FolderAdaptiveIcon

                LauncherIcons.obtain(mLauncher).use { li ->
                    // drawable to be normalized
                    val nDr: Drawable = if (mDrawBitmap) {
                        dr
                    } else {
                        // Since we just want the scale, avoid heavy drawing operations
                        AdaptiveIconDrawable(ColorDrawable(Color.BLACK), null)
                    }
                    Utilities.scaleRectAboutCenter(bounds,
                        li.getNormalizer().getScale(nDr, null, null, null))
                }

                // Shrink very tiny bit so that the clip path is smaller than the original
                // bitmap that has anti aliased edges and shadows.
                val shrunkBounds = Rect(bounds)
                Utilities.scaleRectAboutCenter(shrunkBounds, 0.98f)
                dr.bounds = shrunkBounds
                val mask = dr.iconMask

                mTranslateX = SpringFloatValue(this@DragView,
                    w * AdaptiveIconDrawable.getExtraInsetFraction())
                mTranslateY = SpringFloatValue(this@DragView,
                    h * AdaptiveIconDrawable.getExtraInsetFraction())

                bounds.inset(
                    (-bounds.width() * AdaptiveIconDrawable.getExtraInsetFraction()).toInt(),
                    (-bounds.height() * AdaptiveIconDrawable.getExtraInsetFraction()).toInt()
                )
                val bgSpringDrawable: Drawable = dr.background ?: ColorDrawable(Color.TRANSPARENT)
                bgSpringDrawable.bounds = bounds
                mBgSpringDrawable = bgSpringDrawable
                val fgSpringDrawable: Drawable = dr.foreground ?: ColorDrawable(Color.TRANSPARENT)
                fgSpringDrawable.bounds = bounds
                mFgSpringDrawable = fgSpringDrawable

                Handler(Looper.getMainLooper()).post {
                    // Assign the variable on the UI thread to avoid race conditions.
                    mScaledMaskPath = mask

                    if (info.isDisabled) {
                        val d = FastBitmapDrawable(null as Bitmap?)
                        d.setIsDisabled(true)
                        mBaseFilter = d.colorFilter as ColorMatrixColorFilter?
                    }
                    updateColorFilter()
                }
            }
        })
    }

    private fun updateColorFilter() {
        val currentFilterArray = mCurrentFilter
        if (currentFilterArray == null) {
            mPaint.colorFilter = null

            if (mScaledMaskPath != null) {
                mBgSpringDrawable!!.colorFilter = mBaseFilter
                mFgSpringDrawable!!.colorFilter = mBaseFilter
                mBadge!!.colorFilter = mBaseFilter
            }
        } else {
            var currentFilter = ColorMatrixColorFilter(currentFilterArray)
            mPaint.colorFilter = currentFilter

            if (mScaledMaskPath != null) {
                val baseFilter = mBaseFilter
                if (baseFilter != null) {
                    baseFilter.getColorMatrix(sTempMatrix1)
                    sTempMatrix2.set(currentFilterArray)
                    sTempMatrix1.postConcat(sTempMatrix2)

                    currentFilter = ColorMatrixColorFilter(sTempMatrix1)
                }

                mBgSpringDrawable!!.colorFilter = currentFilter
                mFgSpringDrawable!!.colorFilter = currentFilter
                mBadge!!.colorFilter = currentFilter
            }
        }

        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(mBitmap.width, mBitmap.height)
    }

    val dragRegionLeft: Int
        get() = dragRegion!!.left

    val dragRegionTop: Int
        get() = dragRegion!!.top

    val dragRegionWidth: Int
        get() = dragRegion!!.width()

    val dragRegionHeight: Int
        get() = dragRegion!!.height()

    val previewBitmap: Bitmap
        get() = mBitmap

    override fun onDraw(canvas: Canvas) {
        mHasDrawn = true

        if (mDrawBitmap) {
            // Always draw the bitmap to mask anti aliasing due to clipPath
            val crossFadeBitmap = mCrossFadeBitmap
            val crossFade = mCrossFadeProgress > 0 && crossFadeBitmap != null
            if (crossFade) {
                val alpha = (255 * (1 - mCrossFadeProgress)).toInt()
                mPaint.alpha = alpha
            }
            canvas.drawBitmap(mBitmap, 0.0f, 0.0f, mPaint)
            if (crossFade) {
                mPaint.alpha = (255 * mCrossFadeProgress).toInt()
                val saveCount = canvas.save()
                val sX = (mBitmap.width * 1.0f) / crossFadeBitmap!!.width
                val sY = (mBitmap.height * 1.0f) / crossFadeBitmap.height
                canvas.scale(sX, sY)
                canvas.drawBitmap(crossFadeBitmap, 0.0f, 0.0f, mPaint)
                canvas.restoreToCount(saveCount)
            }
        }

        val scaledMaskPath = mScaledMaskPath
        if (scaledMaskPath != null) {
            val cnt = canvas.save()
            canvas.clipPath(scaledMaskPath)
            mBgSpringDrawable!!.draw(canvas)
            canvas.translate(mTranslateX!!.mValue, mTranslateY!!.mValue)
            mFgSpringDrawable!!.draw(canvas)
            canvas.restoreToCount(cnt)
            mBadge!!.draw(canvas)
        }
    }

    fun setCrossFadeBitmap(crossFadeBitmap: Bitmap?) {
        mCrossFadeBitmap = crossFadeBitmap
    }

    fun crossFade(duration: Int) {
        val va = ValueAnimator.ofFloat(0f, 1f)
        va.duration = duration.toLong()
        va.interpolator = Interpolators.DEACCEL_1_5
        va.addUpdateListener { a ->
            mCrossFadeProgress = a.animatedFraction
            invalidate()
        }
        va.start()
    }

    fun setColor(color: Int) {
        if (color != 0) {
            val m1 = ColorMatrix()
            m1.setSaturation(0f)

            val m2 = ColorMatrix()
            Themes.setColorScaleOnMatrix(color, m2)
            m1.postConcat(m2)

            animateFilterTo(m1.array)
        } else {
            if (mCurrentFilter == null) {
                updateColorFilter()
            } else {
                animateFilterTo(ColorMatrix().array)
            }
        }
    }

    private fun animateFilterTo(targetFilter: FloatArray) {
        val oldFilter = mCurrentFilter ?: ColorMatrix().array
        val currentFilter = oldFilter.copyOf(oldFilter.size)
        mCurrentFilter = currentFilter

        mFilterAnimator?.cancel()
        val filterAnimator = ValueAnimator.ofObject(FloatArrayEvaluator(currentFilter),
            oldFilter, targetFilter)
        filterAnimator.duration = COLOR_CHANGE_DURATION.toLong()
        filterAnimator.addUpdateListener { updateColorFilter() }
        filterAnimator.start()
        mFilterAnimator = filterAnimator
    }

    fun hasDrawn(): Boolean = mHasDrawn

    override fun setAlpha(alpha: Float) {
        super.setAlpha(alpha)
        // setAlpha() can be called from the View constructor before mPaint is initialized.
        @Suppress("SENSELESS_COMPARISON")
        if (mPaint != null) {
            mPaint.alpha = (255 * alpha).toInt()
        }
        invalidate()
    }

    /**
     * Create a window containing this view and show it.
     *
     * @param touchX the x coordinate the user touched in DragLayer coordinates
     * @param touchY the y coordinate the user touched in DragLayer coordinates
     */
    fun show(touchX: Int, touchY: Int) {
        mDragLayer.addView(this)

        // Start the pick-up animation
        val lp = BaseDragLayer.LayoutParams(0, 0)
        lp.width = mBitmap.width
        lp.height = mBitmap.height
        lp.customPosition = true
        layoutParams = lp
        move(touchX, touchY)
        // Post the animation to skip other expensive work happening on the first frame
        post { mAnim.start() }
    }

    fun cancelAnimation() {
        mAnimationCancelled = true
        if (mAnim.isRunning) {
            mAnim.cancel()
        }
    }

    /**
     * Move the window containing this view.
     *
     * @param touchX the x coordinate the user touched in DragLayer coordinates
     * @param touchY the y coordinate the user touched in DragLayer coordinates
     */
    fun move(touchX: Int, touchY: Int) {
        if (touchX > 0 && touchY > 0 && mLastTouchX > 0 && mLastTouchY > 0 &&
            mScaledMaskPath != null) {
            mTranslateX!!.animateToPos((mLastTouchX - touchX).toFloat())
            mTranslateY!!.animateToPos((mLastTouchY - touchY).toFloat())
        }
        mLastTouchX = touchX
        mLastTouchY = touchY
        applyTranslation()
    }

    fun animateTo(toTouchX: Int, toTouchY: Int, onCompleteRunnable: Runnable?, duration: Int) {
        mTempLoc[0] = toTouchX - mRegistrationX
        mTempLoc[1] = toTouchY - mRegistrationY
        mDragLayer.animateViewIntoPosition(this, mTempLoc, 1f, mScaleOnDrop, mScaleOnDrop,
            DragLayer.ANIMATION_END_DISAPPEAR, onCompleteRunnable, duration)
    }

    fun animateShift(shiftX: Int, shiftY: Int) {
        if (mAnim.isStarted) {
            return
        }
        mAnimatedShiftX = shiftX
        mAnimatedShiftY = shiftY
        applyTranslation()
        mAnim.addUpdateListener { animation ->
            val fraction = 1 - animation.animatedFraction
            mAnimatedShiftX = (fraction * shiftX).toInt()
            mAnimatedShiftY = (fraction * shiftY).toInt()
            applyTranslation()
        }
    }

    private fun applyTranslation() {
        translationX = (mLastTouchX - mRegistrationX + mAnimatedShiftX).toFloat()
        translationY = (mLastTouchY - mRegistrationY + mAnimatedShiftY).toFloat()
    }

    fun remove() {
        if (parent != null) {
            mDragLayer.removeView(this@DragView)
        }
    }

    private class SpringFloatValue(private val mView: View, range: Float) {

        private val mSpring: SpringAnimation = SpringAnimation(this, VALUE, 0f)
            .setMinValue(-range).setMaxValue(range)
            .setSpring(SpringForce(0f)
                .setDampingRatio(DAMPENING_RATIO)
                .setStiffness(STIFFNESS.toFloat()))
        private val mDelta: Float =
            mView.resources.displayMetrics.density * PARALLAX_MAX_IN_DP

        var mValue = 0f

        fun animateToPos(value: Float) {
            mSpring.animateToFinalPosition(Utilities.boundToRange(value, -mDelta, mDelta))
        }

        companion object {
            private val VALUE: FloatPropertyCompat<SpringFloatValue> =
                object : FloatPropertyCompat<SpringFloatValue>("value") {
                    override fun getValue(`object`: SpringFloatValue): Float = `object`.mValue

                    override fun setValue(`object`: SpringFloatValue, value: Float) {
                        `object`.mValue = value
                        `object`.mView.invalidate()
                    }
                }

            // Following three values are fine tuned with motion ux designer
            private const val STIFFNESS = 4000
            private const val DAMPENING_RATIO = 1f
            private const val PARALLAX_MAX_IN_DP = 8
        }
    }

    companion object {
        private val sTempMatrix1 = ColorMatrix()
        private val sTempMatrix2 = ColorMatrix()

        const val COLOR_CHANGE_DURATION = 120
        const val VIEW_ZOOM_DURATION = 150
    }
}
