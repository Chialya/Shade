package com.android.launcher3.icons

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Region
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable

class AdaptiveIconCompat private constructor(drawable: AdaptiveIconDrawable) :
    AdaptiveIconDrawable(drawable.background, drawable.foreground) {

    /**
     * Scaled mask based on the view bounds.
     */
    private val mMask: Path = Path(sMask)
    private val mMaskScaleOnly: Path = Path(mMask)
    private val mMaskMatrix = Matrix()
    private val mTransparentRegion = Region()
    private var mLayersShader: Shader? = null
    private var mLayersBitmap: Bitmap? = null

    private val mTmpOutRect = Rect()
    private var mSuspendChildInvalidation = false
    private var mChildRequestedInvalidation = false
    private val mCanvas = Canvas()
    private val mPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or
            Paint.FILTER_BITMAP_FLAG)

    init {
        alpha = drawable.alpha
        bounds = drawable.bounds
        changingConfigurations = drawable.changingConfigurations
    }

    override fun setAlpha(alpha: Int) {
        super.setAlpha(255)
        mPaint.alpha = alpha
    }

    override fun getAlpha(): Int = mPaint.alpha

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getIconMask(): Path = mMask

    override fun onBoundsChange(bounds: Rect) {
        if (bounds.isEmpty) {
            return
        }
        updateLayerBounds(bounds)
    }

    private fun updateLayerBounds(bounds: Rect) {
        if (bounds.isEmpty) {
            return
        }
        try {
            suspendChildInvalidation()
            updateLayerBoundsInternal(bounds)
            updateMaskBoundsInternal(bounds)
        } finally {
            resumeChildInvalidation()
        }
    }

    /**
     * Set the child layer bounds bigger than the view port size by [DEFAULT_VIEW_PORT_SCALE]
     */
    private fun updateLayerBoundsInternal(bounds: Rect) {
        val cX = bounds.width() / 2
        val cY = bounds.height() / 2

        for (d in arrayOf<Drawable?>(background, foreground)) {
            if (d == null) {
                continue
            }
            val insetWidth = (bounds.width() / (DEFAULT_VIEW_PORT_SCALE * 2)).toInt()
            val insetHeight = (bounds.height() / (DEFAULT_VIEW_PORT_SCALE * 2)).toInt()
            val outRect = mTmpOutRect
            outRect.set(cX - insetWidth, cY - insetHeight, cX + insetWidth, cY + insetHeight)

            d.bounds = outRect
        }
    }

    private fun updateMaskBoundsInternal(b: Rect) {
        // reset everything that depends on the view bounds
        mMaskMatrix.setScale(b.width() / MASK_SIZE, b.height() / MASK_SIZE)
        sMask!!.transform(mMaskMatrix, mMaskScaleOnly)

        mMaskMatrix.postTranslate(b.left.toFloat(), b.top.toFloat())
        sMask!!.transform(mMaskMatrix, mMask)

        val layers = mLayersBitmap
        if (layers == null || layers.width != b.width() || layers.height != b.height()) {
            mLayersBitmap = Bitmap.createBitmap(b.width(), b.height(), Bitmap.Config.ARGB_8888)
        }

        mPaint.shader = null
        mTransparentRegion.setEmpty()
        mLayersShader = null
    }

    override fun draw(canvas: Canvas) {
        val layersBitmap = mLayersBitmap ?: return
        if (mLayersShader == null) {
            mCanvas.setBitmap(layersBitmap)
            mCanvas.drawColor(Color.BLACK)
            for (d in arrayOf<Drawable?>(background, foreground)) {
                d?.draw(mCanvas)
            }
            val shader = BitmapShader(layersBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            mLayersShader = shader
            mPaint.shader = shader
        }
        val bounds = bounds
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.drawPath(mMaskScaleOnly, mPaint)
        canvas.translate(-bounds.left.toFloat(), -bounds.top.toFloat())
    }

    override fun invalidateSelf() {
        mLayersShader = null
        super.invalidateSelf()
    }

    override fun getOutline(outline: Outline) {
        outline.setPath(mMask)
    }

    /**
     * Temporarily suspends child invalidation.
     *
     * @see resumeChildInvalidation
     */
    private fun suspendChildInvalidation() {
        mSuspendChildInvalidation = true
    }

    /**
     * Resumes child invalidation after suspension, immediately performing an
     * invalidation if one was requested by a child during suspension.
     *
     * @see suspendChildInvalidation
     */
    private fun resumeChildInvalidation() {
        mSuspendChildInvalidation = false
        if (mChildRequestedInvalidation) {
            mChildRequestedInvalidation = false
            invalidateSelf()
        }
    }

    override fun invalidateDrawable(who: Drawable) {
        if (mSuspendChildInvalidation) {
            mChildRequestedInvalidation = true
        } else {
            invalidateSelf()
        }
    }

    override fun getTransparentRegion(): Region {
        if (mTransparentRegion.isEmpty) {
            mMask.toggleInverseFillType()
            mTransparentRegion.set(bounds)
            mTransparentRegion.setPath(mMask, mTransparentRegion)
            mMask.toggleInverseFillType()
        }
        return mTransparentRegion
    }

    companion object {
        /**
         * Mask path is defined inside device configuration in following dimension: [100 x 100]
         */
        private const val MASK_SIZE = 100f

        /**
         * All four sides of the layers are padded with extra inset so as to provide
         * extra content to reveal within the clip path when performing affine transformations on the
         * layers.
         *
         * Each layers will reserve 25% of it's width and height.
         *
         * As a result, the view port of the layers is smaller than their intrinsic width and height.
         */
        private const val EXTRA_INSET_PERCENTAGE = 1 / 4f
        private const val DEFAULT_VIEW_PORT_SCALE = 1f / (1 + 2 * EXTRA_INSET_PERCENTAGE)

        /**
         * Clip path defined in R.string.config_icon_mask.
         */
        private var sMask: Path? = null

        @JvmStatic
        fun setMask(mask: Path?) {
            sMask = mask
        }

        @JvmStatic
        fun wrap(`in`: AdaptiveIconDrawable): AdaptiveIconDrawable {
            return if (sMask == null || `in` is AdaptiveIconCompat) `in` else AdaptiveIconCompat(`in`)
        }
    }
}
