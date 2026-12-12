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

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import com.android.launcher3.R
import com.android.launcher3.icons.BitmapRenderer
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

/**
 * A drawable which adds shadow around a child drawable.
 */
open class ShadowDrawable private constructor(private val mState: ShadowDrawableState) :
    Drawable() {

    private val mPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    @Suppress("unused")
    constructor() : this(ShadowDrawableState())

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) {
            return
        }
        if (mState.mLastDrawnBitmap == null) {
            regenerateBitmapCache()
        }
        canvas.drawBitmap(mState.mLastDrawnBitmap!!, null, bounds, mPaint)
    }

    override fun setAlpha(alpha: Int) {
        mPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        mPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    override fun getConstantState(): ConstantState = mState

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getIntrinsicHeight(): Int = mState.mIntrinsicHeight

    override fun getIntrinsicWidth(): Int = mState.mIntrinsicWidth

    override fun canApplyTheme(): Boolean = mState.canApplyTheme()

    override fun applyTheme(t: Resources.Theme) {
        val ta = t.obtainStyledAttributes(intArrayOf(R.attr.isWorkspaceDarkText))
        val isDark = ta.getBoolean(0, false)
        ta.recycle()
        if (mState.mIsDark != isDark) {
            mState.mIsDark = isDark
            mState.mLastDrawnBitmap = null
            invalidateSelf()
        }
    }

    private fun regenerateBitmapCache() {
        var bitmap = Bitmap.createBitmap(mState.mIntrinsicWidth, mState.mIntrinsicHeight,
            Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Call mutate, so that the pixel allocation by the underlying vector drawable is cleared.
        val d = mState.mChildState!!.newDrawable().mutate()
        d.setBounds(mState.mShadowSize, mState.mShadowSize,
            mState.mIntrinsicWidth - mState.mShadowSize,
            mState.mIntrinsicHeight - mState.mShadowSize)
        d.setTint(if (mState.mIsDark) mState.mDarkTintColor else Color.WHITE)
        d.draw(canvas)

        // Do not draw shadow on dark theme
        if (!mState.mIsDark) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            paint.maskFilter = BlurMaskFilter(mState.mShadowSize.toFloat(),
                BlurMaskFilter.Blur.NORMAL)
            val offset = IntArray(2)
            val shadow = bitmap.extractAlpha(paint, offset)

            paint.maskFilter = null
            paint.color = mState.mShadowColor
            bitmap.eraseColor(Color.TRANSPARENT)
            canvas.drawBitmap(shadow, offset[0].toFloat(), offset[1].toFloat(), paint)
            d.draw(canvas)
        }

        if (BitmapRenderer.USE_HARDWARE_BITMAP) {
            bitmap = bitmap.copy(Bitmap.Config.HARDWARE, false)
        }
        mState.mLastDrawnBitmap = bitmap
    }

    @Throws(XmlPullParserException::class, java.io.IOException::class)
    override fun inflate(
        r: Resources, parser: XmlPullParser, attrs: AttributeSet,
        theme: Resources.Theme?
    ) {
        super.inflate(r, parser, attrs, theme)

        val a = theme?.obtainStyledAttributes(attrs, R.styleable.ShadowDrawable, 0, 0)
            ?: r.obtainAttributes(attrs, R.styleable.ShadowDrawable)
        try {
            val d = a.getDrawable(R.styleable.ShadowDrawable_android_src)
                ?: throw XmlPullParserException("missing src attribute")
            mState.mShadowColor = a.getColor(
                R.styleable.ShadowDrawable_android_shadowColor, Color.BLACK)
            mState.mShadowSize = a.getDimensionPixelSize(
                R.styleable.ShadowDrawable_android_elevation, 0)
            mState.mDarkTintColor = a.getColor(
                R.styleable.ShadowDrawable_darkTintColor, Color.BLACK)

            mState.mIntrinsicHeight = d.intrinsicHeight + 2 * mState.mShadowSize
            mState.mIntrinsicWidth = d.intrinsicWidth + 2 * mState.mShadowSize
            mState.mChangingConfigurations = d.changingConfigurations

            mState.mChildState = d.constantState
        } finally {
            a.recycle()
        }
    }

    private class ShadowDrawableState : ConstantState() {

        var mChangingConfigurations = 0
        var mIntrinsicWidth = 0
        var mIntrinsicHeight = 0
        var mShadowColor = 0
        var mShadowSize = 0
        var mDarkTintColor = 0

        var mIsDark = false
        var mLastDrawnBitmap: Bitmap? = null
        var mChildState: ConstantState? = null

        override fun newDrawable(): Drawable = ShadowDrawable(this)

        override fun getChangingConfigurations(): Int = mChangingConfigurations

        override fun canApplyTheme(): Boolean = true
    }
}
