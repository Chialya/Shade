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
package com.android.launcher3.folder

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.util.Property
import android.view.View
import com.android.launcher3.CellLayout
import com.android.launcher3.R
import com.android.launcher3.graphics.IconShape
import com.android.launcher3.icons.GraphicsUtils
import com.android.launcher3.views.ActivityContext

/**
 * This object represents a FolderIcon preview background. It stores drawing / measurement
 * information, handles drawing, and animation (accept state <--> rest state).
 */
open class PreviewBackground {

    private val mShadowPorterDuffXfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    private var mShadowShader: RadialGradient? = null

    private val mShaderMatrix = Matrix()
    private val mPath = Path()

    private val mPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    @JvmField
    var mScale = 1f
    private var mColorMultiplier = 1f
    private var mBgColor = 0
    private var mStrokeColor = 0
    var dotColor = 0
        private set
    var strokeWidth = 0f
        private set
    private var mStrokeAlpha = MAX_BG_OPACITY
    private var mShadowAlpha = 255
    private var mInvalidateDelegate: View? = null

    @JvmField
    var previewSize = 0
    @JvmField
    var basePreviewOffsetX = 0
    @JvmField
    var basePreviewOffsetY = 0

    private var mDrawingDelegate: CellLayout? = null
    @JvmField
    var delegateCellX = 0
    @JvmField
    var delegateCellY = 0

    // When the PreviewBackground is drawn under an icon (for creating a folder) the border
    // should not occlude the icon
    @JvmField
    var isClipping = true

    private var mScaleAnimator: ValueAnimator? = null
    private var mStrokeAlphaAnimator: ObjectAnimator? = null
    private var mShadowAnimator: ObjectAnimator? = null

    fun setup(
        context: Context, activity: ActivityContext, invalidateDelegate: View?,
        availableSpaceX: Int, topPadding: Int
    ) {
        mInvalidateDelegate = invalidateDelegate

        val ta = context.theme.obtainStyledAttributes(R.styleable.FolderIconPreview)
        dotColor = ta.getColor(R.styleable.FolderIconPreview_folderDotColor, 0)
        mStrokeColor = ta.getColor(R.styleable.FolderIconPreview_folderIconBorderColor, 0)
        mBgColor = ta.getColor(R.styleable.FolderIconPreview_folderFillColor, 0)
        ta.recycle()

        val grid = activity.wallpaperDeviceProfile
        previewSize = grid.folderIconSizePx

        basePreviewOffsetX = (availableSpaceX - previewSize) / 2
        basePreviewOffsetY = topPadding + grid.folderIconOffsetYPx

        // Stroke width is 1dp
        strokeWidth = context.resources.displayMetrics.density

        val radius = scaledRadius.toFloat()
        val shadowRadius = radius + strokeWidth
        val shadowColor = Color.argb(SHADOW_OPACITY, 0, 0, 0)
        mShadowShader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(shadowColor, Color.TRANSPARENT),
            floatArrayOf(radius / shadowRadius, 1f),
            Shader.TileMode.CLAMP
        )

        invalidate()
    }

    fun getBounds(outBounds: Rect) {
        val top = basePreviewOffsetY
        val left = basePreviewOffsetX
        val right = left + previewSize
        val bottom = top + previewSize
        outBounds.set(left, top, right, bottom)
    }

    val radius: Int
        get() = previewSize / 2

    val scaledRadius: Int
        get() = (mScale * radius).toInt()

    val offsetX: Int
        get() = basePreviewOffsetX - (scaledRadius - radius)

    val offsetY: Int
        get() = basePreviewOffsetY - (scaledRadius - radius)

    /**
     * Returns the progress of the scale animation, where 0 means the scale is at 1f
     * and 1 means the scale is at ACCEPT_SCALE_FACTOR.
     */
    val scaleProgress: Float
        get() = (mScale - 1f) / (ACCEPT_SCALE_FACTOR - 1f)

    fun invalidate() {
        mInvalidateDelegate?.invalidate()
        mDrawingDelegate?.invalidate()
    }

    fun setInvalidateDelegate(invalidateDelegate: View?) {
        mInvalidateDelegate = invalidateDelegate
        invalidate()
    }

    val bgColor: Int
        get() {
            val alpha = Math.min(MAX_BG_OPACITY.toFloat(), BG_OPACITY * mColorMultiplier).toInt()
            return GraphicsUtils.setColorAlphaBound(mBgColor, alpha)
        }

    fun drawBackground(canvas: Canvas) {
        mPaint.style = Paint.Style.FILL
        mPaint.color = bgColor

        IconShape.getShape().drawShape(
            canvas, offsetX.toFloat(), offsetY.toFloat(), scaledRadius.toFloat(), mPaint
        )
        drawShadow(canvas)
    }

    fun drawShadow(canvas: Canvas) {
        val shader = mShadowShader ?: return

        val radius = scaledRadius.toFloat()
        val shadowRadius = radius + strokeWidth
        mPaint.style = Paint.Style.FILL
        mPaint.color = Color.BLACK
        val offsetX = offsetX
        val offsetY = offsetY
        val saveCount: Int
        if (canvas.isHardwareAccelerated) {
            saveCount = canvas.saveLayer(
                offsetX - strokeWidth, offsetY.toFloat(),
                offsetX + radius + shadowRadius, offsetY + shadowRadius + shadowRadius, null
            )
        } else {
            saveCount = canvas.save()
            canvas.clipOutPath(clipPath)
        }

        mShaderMatrix.setScale(shadowRadius, shadowRadius)
        mShaderMatrix.postTranslate(radius + offsetX, shadowRadius + offsetY)
        shader.setLocalMatrix(mShaderMatrix)
        mPaint.alpha = mShadowAlpha
        mPaint.shader = shader
        canvas.drawPaint(mPaint)
        mPaint.alpha = 255
        mPaint.shader = null
        if (canvas.isHardwareAccelerated) {
            mPaint.xfermode = mShadowPorterDuffXfermode
            IconShape.getShape().drawShape(
                canvas, offsetX.toFloat(), offsetY.toFloat(), radius, mPaint
            )
            mPaint.xfermode = null
        }

        canvas.restoreToCount(saveCount)
    }

    fun fadeInBackgroundShadow() {
        mShadowAnimator?.cancel()
        val anim = ObjectAnimator.ofInt(this, SHADOW_ALPHA, 0, 255).setDuration(100)
        mShadowAnimator = anim
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                mShadowAnimator = null
            }
        })
        anim.start()
    }

    fun animateBackgroundStroke() {
        mStrokeAlphaAnimator?.cancel()
        val anim = ObjectAnimator
            .ofInt(this, STROKE_ALPHA, MAX_BG_OPACITY / 2, MAX_BG_OPACITY)
            .setDuration(100)
        mStrokeAlphaAnimator = anim
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                mStrokeAlphaAnimator = null
            }
        })
        anim.start()
    }

    fun drawBackgroundStroke(canvas: Canvas) {
        mPaint.color = GraphicsUtils.setColorAlphaBound(mStrokeColor, mStrokeAlpha)
        mPaint.style = Paint.Style.STROKE
        mPaint.strokeWidth = strokeWidth

        val inset = 1f
        IconShape.getShape().drawShape(
            canvas,
            offsetX + inset, offsetY + inset, scaledRadius - inset, mPaint
        )
    }

    fun drawLeaveBehind(canvas: Canvas) {
        val originalScale = mScale
        mScale = 0.5f

        mPaint.style = Paint.Style.FILL
        mPaint.color = Color.argb(160, 245, 245, 245)
        IconShape.getShape().drawShape(
            canvas, offsetX.toFloat(), offsetY.toFloat(), scaledRadius.toFloat(), mPaint
        )

        mScale = originalScale
    }

    val clipPath: Path
        get() {
            mPath.reset()
            IconShape.getShape().addToPath(
                mPath, offsetX.toFloat(), offsetY.toFloat(), scaledRadius.toFloat()
            )
            return mPath
        }

    private fun delegateDrawing(delegate: CellLayout?, cellX: Int, cellY: Int) {
        if (mDrawingDelegate !== delegate) {
            delegate!!.addFolderBackground(this)
        }

        mDrawingDelegate = delegate
        delegateCellX = cellX
        delegateCellY = cellY

        invalidate()
    }

    private fun clearDrawingDelegate() {
        mDrawingDelegate?.removeFolderBackground(this)

        mDrawingDelegate = null
        isClipping = true
        invalidate()
    }

    fun drawingDelegated(): Boolean = mDrawingDelegate != null

    private fun animateScale(
        finalScale: Float, finalMultiplier: Float,
        onStart: Runnable?, onEnd: Runnable?
    ) {
        val scale0 = mScale
        val scale1 = finalScale

        val bgMultiplier0 = mColorMultiplier
        val bgMultiplier1 = finalMultiplier

        mScaleAnimator?.cancel()

        val anim = ValueAnimator.ofFloat(0f, 1.0f)
        mScaleAnimator = anim

        anim.addUpdateListener { animation ->
            val prog = animation.animatedFraction
            mScale = prog * scale1 + (1 - prog) * scale0
            mColorMultiplier = prog * bgMultiplier1 + (1 - prog) * bgMultiplier0
            invalidate()
        }
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationStart(animation: Animator) {
                onStart?.run()
            }

            override fun onAnimationEnd(animation: Animator) {
                onEnd?.run()
                mScaleAnimator = null
            }
        })

        anim.duration = CONSUMPTION_ANIMATION_DURATION.toLong()
        anim.start()
    }

    fun animateToAccept(cl: CellLayout, cellX: Int, cellY: Int) {
        animateScale(
            ACCEPT_SCALE_FACTOR, ACCEPT_COLOR_MULTIPLIER,
            { delegateDrawing(cl, cellX, cellY) }, null
        )
    }

    fun animateToRest() {
        // This can be called multiple times -- we need to make sure the drawing delegate
        // is saved and restored at the beginning of the animation, since cancelling the
        // existing animation can clear the delgate.
        val cl = mDrawingDelegate
        val cellX = delegateCellX
        val cellY = delegateCellY
        animateScale(
            1f, 1f, { delegateDrawing(cl, cellX, cellY) }, { clearDrawingDelegate() }
        )
    }

    val backgroundAlpha: Int
        get() = Math.min(MAX_BG_OPACITY.toFloat(), BG_OPACITY * mColorMultiplier).toInt()

    companion object {
        private const val CONSUMPTION_ANIMATION_DURATION = 100

        // Drawing / animation configurations
        private const val ACCEPT_SCALE_FACTOR = 1.20f
        private const val ACCEPT_COLOR_MULTIPLIER = 1.5f

        // Expressed on a scale from 0 to 255.
        private const val BG_OPACITY = 160
        private const val MAX_BG_OPACITY = 225
        private const val SHADOW_OPACITY = 40

        private val STROKE_ALPHA: Property<PreviewBackground, Int> =
            object : Property<PreviewBackground, Int>(Int::class.javaObjectType, "strokeAlpha") {
                override fun get(previewBackground: PreviewBackground): Int =
                    previewBackground.mStrokeAlpha

                override fun set(previewBackground: PreviewBackground, alpha: Int) {
                    previewBackground.mStrokeAlpha = alpha
                    previewBackground.invalidate()
                }
            }

        private val SHADOW_ALPHA: Property<PreviewBackground, Int> =
            object : Property<PreviewBackground, Int>(Int::class.javaObjectType, "shadowAlpha") {
                override fun get(previewBackground: PreviewBackground): Int =
                    previewBackground.mShadowAlpha

                override fun set(previewBackground: PreviewBackground, alpha: Int) {
                    previewBackground.mShadowAlpha = alpha
                    previewBackground.invalidate()
                }
            }
    }
}
