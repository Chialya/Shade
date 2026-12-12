/*
 * Copyright (C) 2011 The Android Open Source Project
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

package com.android.launcher3.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import com.android.launcher3.R
import com.android.launcher3.Utilities

class WidgetImageView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val mPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val mDstRectF = RectF()
    private val mBadgeMargin: Int =
        context.resources.getDimensionPixelSize(R.dimen.profile_badge_margin)

    var bitmap: Bitmap? = null
        private set
    private var mBadge: Drawable? = null

    fun setBitmap(bitmap: Bitmap?, badge: Drawable?) {
        this.bitmap = bitmap
        mBadge = badge
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val bmp = bitmap
        if (bmp != null) {
            updateDstRectF()
            canvas.drawBitmap(bmp, null, mDstRectF, mPaint)

            // Only draw the badge if a preview was drawn.
            mBadge?.draw(canvas)
        }
    }

    /**
     * Prevents the inefficient alpha view rendering.
     */
    override fun hasOverlappingRendering(): Boolean = false

    private fun updateDstRectF() {
        val bmp = bitmap!!
        val myWidth = width.toFloat()
        val myHeight = height.toFloat()
        val bitmapWidth = bmp.width.toFloat()

        val scale = if (bitmapWidth > myWidth) myWidth / bitmapWidth else 1f
        val scaledWidth = bitmapWidth * scale
        val scaledHeight = bmp.height * scale

        mDstRectF.left = (myWidth - scaledWidth) / 2
        mDstRectF.right = (myWidth + scaledWidth) / 2

        if (scaledHeight > myHeight) {
            mDstRectF.top = 0f
            mDstRectF.bottom = scaledHeight
        } else {
            mDstRectF.top = (myHeight - scaledHeight) / 2
            mDstRectF.bottom = (myHeight + scaledHeight) / 2
        }

        val badge = mBadge
        if (badge != null) {
            val bounds = badge.bounds
            val left = Utilities.boundToRange(
                (mDstRectF.right + mBadgeMargin - bounds.width()).toInt(),
                mBadgeMargin, width - bounds.width())
            val top = Utilities.boundToRange(
                (mDstRectF.bottom + mBadgeMargin - bounds.height()).toInt(),
                mBadgeMargin, height - bounds.height())
            badge.setBounds(left, top, bounds.width() + left, bounds.height() + top)
        }
    }

    /**
     * @return the bounds where the image was drawn.
     */
    val bitmapBounds: Rect
        get() {
            updateDstRectF()
            val rect = Rect()
            mDstRectF.round(rect)
            return rect
        }
}
