/*
 * Copyright (C) 2019 The Android Open Source Project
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

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/**
 * A simple drawable which draws a bitmap at a fixed position irrespective of the bounds
 */
open class ShiftedBitmapDrawable(
    private val mBitmap: Bitmap,
    var shiftX: Float,
    var shiftY: Float
) : Drawable() {

    private val mPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val mConstantState: ConstantState = MyConstantState(mBitmap, shiftX, shiftY)

    override fun draw(canvas: Canvas) {
        canvas.drawBitmap(mBitmap, shiftX, shiftY, mPaint)
    }

    override fun setAlpha(i: Int) {}

    override fun setColorFilter(colorFilter: ColorFilter?) {
        mPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getConstantState(): ConstantState = mConstantState

    private class MyConstantState(
        private val mBitmap: Bitmap,
        private val mShiftX: Float,
        private val mShiftY: Float
    ) : ConstantState() {

        override fun newDrawable(): Drawable = ShiftedBitmapDrawable(mBitmap, mShiftX, mShiftY)

        override fun getChangingConfigurations(): Int = 0
    }
}
