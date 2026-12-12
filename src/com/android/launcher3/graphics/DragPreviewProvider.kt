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

package com.android.launcher3.graphics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View
import com.android.launcher3.BubbleTextView
import com.android.launcher3.FastBitmapDrawable
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.icons.BitmapRenderer
import com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR
import com.android.launcher3.widget.LauncherAppWidgetHostView
import com.android.launcher3.widget.PendingAppWidgetHostView
import java.nio.ByteBuffer

/**
 * A utility class to generate preview bitmap for dragging.
 */
open class DragPreviewProvider @JvmOverloads constructor(
    view: View,
    context: Context = view.context
) {

    private val mTempRect = Rect()

    @JvmField
    protected val mView: View = view

    @JvmField
    protected val blurSizeOutline: Int =
        context.resources.getDimensionPixelSize(R.dimen.blur_size_medium_outline)

    // The padding added to the drag view during the preview generation.
    @JvmField
    val previewPadding: Int

    private var mOutlineGeneratorCallback: OutlineGeneratorCallback? = null
    @JvmField
    var generatedDragOutline: Bitmap? = null

    init {
        previewPadding = if (mView is BubbleTextView) {
            val d = mView.icon!!
            val bounds = getDrawableBounds(d)
            blurSizeOutline - bounds.left - bounds.top
        } else {
            blurSizeOutline
        }
    }

    /**
     * Draws the [mView] into the given `destCanvas`.
     */
    protected open fun drawDragView(destCanvas: Canvas, scale: Float) {
        destCanvas.save()
        destCanvas.scale(scale, scale)

        if (mView is BubbleTextView) {
            val d = mView.icon!!
            val bounds = getDrawableBounds(d)
            destCanvas.translate((blurSizeOutline / 2 - bounds.left).toFloat(),
                (blurSizeOutline / 2 - bounds.top).toFloat())
            if (d is FastBitmapDrawable) {
                d.setScale(1f)
            }
            d.draw(destCanvas)
        } else {
            val clipRect = mTempRect
            mView.getDrawingRect(clipRect)

            var textVisible = false
            if (mView is FolderIcon) {
                // For FolderIcons the text can bleed into the icon area, and so we need to
                // hide the text completely (which can't be achieved by clipping).
                if (mView.textVisible) {
                    mView.textVisible = false
                    textVisible = true
                }
            }
            destCanvas.translate((-mView.scrollX + blurSizeOutline / 2).toFloat(),
                (-mView.scrollY + blurSizeOutline / 2).toFloat())
            destCanvas.clipRect(clipRect)
            mView.draw(destCanvas)

            // Restore text visibility of FolderIcon if necessary
            if (textVisible) {
                (mView as FolderIcon).textVisible = true
            }
        }
        destCanvas.restore()
    }

    /**
     * Returns a new bitmap to show when the [mView] is being dragged around.
     * Responsibility for the bitmap is transferred to the caller.
     */
    open fun createDragBitmap(): Bitmap {
        var width = mView.width
        var height = mView.height

        if (mView is BubbleTextView) {
            val d = mView.icon!!
            val bounds = getDrawableBounds(d)
            width = bounds.width()
            height = bounds.height()
        } else if (mView is LauncherAppWidgetHostView) {
            val scale = mView.scaleToFit
            width = (mView.width * scale).toInt()
            height = (mView.height * scale).toInt()

            return if (mView is PendingAppWidgetHostView) {
                // Use hardware renderer as the icon for the pending app widget may be a hw bitmap
                BitmapRenderer.createHardwareBitmap(width + blurSizeOutline,
                    height + blurSizeOutline) { c -> drawDragView(c, scale) }
            } else {
                // Use software renderer for widgets as we know that they already work
                BitmapRenderer.createSoftwareBitmap(width + blurSizeOutline,
                    height + blurSizeOutline) { c -> drawDragView(c, scale) }
            }
        }

        return BitmapRenderer.createHardwareBitmap(width + blurSizeOutline,
            height + blurSizeOutline) { c -> drawDragView(c, 1f) }
    }

    fun generateDragOutline(preview: Bitmap) {
        if (BaseFlags.IS_DOGFOOD_BUILD && mOutlineGeneratorCallback != null) {
            throw RuntimeException("Drag outline generated twice")
        }

        val callback = OutlineGeneratorCallback(preview)
        mOutlineGeneratorCallback = callback
        UI_HELPER_EXECUTOR.post(callback)
    }

    open fun getScaleAndPosition(preview: Bitmap, outPos: IntArray): Float {
        var scale = Launcher.getLauncher(mView.context)
            .dragLayer.getLocationInDragLayer(mView, outPos)
        if (mView is LauncherAppWidgetHostView) {
            // App widgets are technically scaled, but are drawn at their expected size -- so the
            // app widget scale should not affect the scale of the preview.
            scale /= mView.scaleToFit
        }

        outPos[0] = Math.round(outPos[0] -
            (preview.width - scale * mView.width * mView.scaleX) / 2)
        outPos[1] = Math.round(outPos[1] - (1 - scale) * preview.height / 2 -
            previewPadding / 2)
        return scale
    }

    protected open fun convertPreviewToAlphaBitmap(preview: Bitmap): Bitmap =
        preview.copy(Bitmap.Config.ALPHA_8, true)

    private inner class OutlineGeneratorCallback(preview: Bitmap) : Runnable {

        private val mPreviewSnapshot: Bitmap = preview
        private val mContext: Context = mView.context
        private val mIsIcon: Boolean = mView is BubbleTextView

        override fun run() {
            var preview = convertPreviewToAlphaBitmap(mPreviewSnapshot)
            if (mIsIcon) {
                val size = Launcher.getLauncher(mContext).deviceProfile.iconSizePx
                preview = Bitmap.createScaledBitmap(preview, size, size, false)
            }
            //else case covers AppWidgetHost (doesn't drag/drop across different device profiles)

            // We start by removing most of the alpha channel so as to ignore shadows, and
            // other types of partial transparency when defining the shape of the object
            val pixels = ByteArray(preview.width * preview.height)
            val buffer = ByteBuffer.wrap(pixels)
            buffer.rewind()
            preview.copyPixelsToBuffer(buffer)

            for (i in pixels.indices) {
                if ((pixels[i].toInt() and 0xFF) < 188) {
                    pixels[i] = 0
                }
            }

            buffer.rewind()
            preview.copyPixelsFromBuffer(buffer)

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val canvas = Canvas()

            // calculate the outer blur first
            paint.maskFilter = BlurMaskFilter(blurSizeOutline.toFloat(), BlurMaskFilter.Blur.OUTER)
            val outerBlurOffset = IntArray(2)
            val thickOuterBlur = preview.extractAlpha(paint, outerBlurOffset)

            paint.maskFilter = BlurMaskFilter(
                mContext.resources.getDimension(R.dimen.blur_size_thin_outline),
                BlurMaskFilter.Blur.OUTER)
            val brightOutlineOffset = IntArray(2)
            val brightOutline = preview.extractAlpha(paint, brightOutlineOffset)

            // calculate the inner blur
            canvas.setBitmap(preview)
            canvas.drawColor(0xFF000000.toInt(), PorterDuff.Mode.SRC_OUT)
            paint.maskFilter = BlurMaskFilter(blurSizeOutline.toFloat(), BlurMaskFilter.Blur.NORMAL)
            val thickInnerBlurOffset = IntArray(2)
            val thickInnerBlur = preview.extractAlpha(paint, thickInnerBlurOffset)

            // mask out the inner blur
            paint.maskFilter = null
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            canvas.setBitmap(thickInnerBlur)
            canvas.drawBitmap(preview, (-thickInnerBlurOffset[0]).toFloat(),
                (-thickInnerBlurOffset[1]).toFloat(), paint)
            canvas.drawRect(0f, 0f, (-thickInnerBlurOffset[0]).toFloat(),
                thickInnerBlur.height.toFloat(), paint)
            canvas.drawRect(0f, 0f, thickInnerBlur.width.toFloat(),
                (-thickInnerBlurOffset[1]).toFloat(), paint)

            // draw the inner and outer blur
            paint.xfermode = null
            canvas.setBitmap(preview)
            canvas.drawColor(0, PorterDuff.Mode.CLEAR)
            canvas.drawBitmap(thickInnerBlur, thickInnerBlurOffset[0].toFloat(),
                thickInnerBlurOffset[1].toFloat(), paint)
            canvas.drawBitmap(thickOuterBlur, outerBlurOffset[0].toFloat(),
                outerBlurOffset[1].toFloat(), paint)

            // draw the bright outline
            canvas.drawBitmap(brightOutline, brightOutlineOffset[0].toFloat(),
                brightOutlineOffset[1].toFloat(), paint)

            // cleanup
            canvas.setBitmap(null)
            brightOutline.recycle()
            thickOuterBlur.recycle()
            thickInnerBlur.recycle()

            generatedDragOutline = preview
        }
    }

    companion object {
        @JvmStatic
        fun getDrawableBounds(d: Drawable): Rect {
            val bounds = Rect()
            d.copyBounds(bounds)
            if (bounds.width() == 0 || bounds.height() == 0) {
                bounds.set(0, 0, d.intrinsicWidth, d.intrinsicHeight)
            } else {
                bounds.offsetTo(0, 0)
            }
            return bounds
        }
    }
}
