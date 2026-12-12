/*
 * Copyright (C) 2015 The Android Open Source Project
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
package com.android.launcher3.allapps

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.ContextThemeWrapper
import android.view.Gravity
import com.android.launcher3.LauncherAnimUtils
import com.android.launcher3.R
import com.android.launcher3.util.Themes

/**
 * This is a custom composite drawable that has a fixed virtual size and dynamically lays out its
 * children images relatively within its bounds.  This way, we can reduce the memory usage of a
 * single, large sparsely populated image.
 */
open class AllAppsBackgroundDrawable(context: Context) : Drawable() {

    /**
     * A helper class to position and orient a drawable to be drawn.
     *
     * @param gravity If one of the Gravity center values, the x and y offset will take the width
     *                and height of the image into account to center the image to the offset.
     */
    protected class TransformedImageDrawable(
        context: Context, resourceId: Int,
        private val mXPercent: Float,
        private val mYPercent: Float,
        private val mGravity: Int
    ) {
        private val mImage: Drawable = context.getDrawable(resourceId)!!
        var alpha = 0
            set(alpha) {
                mImage.alpha = alpha
                field = alpha
            }

        fun updateBounds(bounds: Rect) {
            val width = mImage.intrinsicWidth
            val height = mImage.intrinsicHeight
            var left = bounds.left + (mXPercent * bounds.width()).toInt()
            var top = bounds.top + (mYPercent * bounds.height()).toInt()
            if ((mGravity and Gravity.CENTER_HORIZONTAL) == Gravity.CENTER_HORIZONTAL) {
                left -= (width / 2)
            }
            if ((mGravity and Gravity.CENTER_VERTICAL) == Gravity.CENTER_VERTICAL) {
                top -= (height / 2)
            }
            mImage.setBounds(left, top, left + width, top + height)
        }

        fun draw(canvas: Canvas) {
            mImage.draw(canvas)
        }

        val bounds: Rect
            get() = mImage.bounds
    }

    protected val mHand: TransformedImageDrawable
    protected val mIcons: Array<TransformedImageDrawable>
    private val mWidth: Int
    private val mHeight: Int

    private var mBackgroundAnim: ObjectAnimator? = null

    init {
        val res = context.resources
        mWidth = res.getDimensionPixelSize(R.dimen.all_apps_background_canvas_width)
        mHeight = res.getDimensionPixelSize(R.dimen.all_apps_background_canvas_height)

        val themed = ContextThemeWrapper(context,
            if (Themes.getAttrBoolean(context, R.attr.isMainColorDark))
                R.style.AllAppsEmptySearchBackground_Dark
            else R.style.AllAppsEmptySearchBackground)
        mHand = TransformedImageDrawable(themed, R.drawable.ic_all_apps_bg_hand,
            0.575f, 0f, Gravity.CENTER_HORIZONTAL)
        mIcons = arrayOf(
            TransformedImageDrawable(themed, R.drawable.ic_all_apps_bg_icon_1,
                0.375f, 0f, Gravity.CENTER_HORIZONTAL),
            TransformedImageDrawable(themed, R.drawable.ic_all_apps_bg_icon_2,
                0.3125f, 0.2f, Gravity.CENTER_HORIZONTAL),
            TransformedImageDrawable(themed, R.drawable.ic_all_apps_bg_icon_3,
                0.475f, 0.26f, Gravity.CENTER_HORIZONTAL),
            TransformedImageDrawable(themed, R.drawable.ic_all_apps_bg_icon_4,
                0.7f, 0.125f, Gravity.CENTER_HORIZONTAL))
    }

    /**
     * Animates the background alpha.
     */
    fun animateBgAlpha(finalAlpha: Float, duration: Int) {
        val finalAlphaI = (finalAlpha * 255f).toInt()
        if (getAlpha() != finalAlphaI) {
            mBackgroundAnim = cancelAnimator(mBackgroundAnim)
            val anim = ObjectAnimator.ofInt(this as Drawable, LauncherAnimUtils.DRAWABLE_ALPHA,
                finalAlphaI)
            anim.duration = duration.toLong()
            anim.start()
            mBackgroundAnim = anim
        }
    }

    /**
     * Sets the background alpha immediately.
     */
    fun setBgAlpha(finalAlpha: Float) {
        val finalAlphaI = (finalAlpha * 255f).toInt()
        if (getAlpha() != finalAlphaI) {
            mBackgroundAnim = cancelAnimator(mBackgroundAnim)
            setAlpha(finalAlphaI)
        }
    }

    override fun getIntrinsicWidth(): Int = mWidth

    override fun getIntrinsicHeight(): Int = mHeight

    override fun draw(canvas: Canvas) {
        mHand.draw(canvas)
        for (icon in mIcons) {
            icon.draw(canvas)
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        mHand.updateBounds(bounds)
        for (icon in mIcons) {
            icon.updateBounds(bounds)
        }
        invalidateSelf()
    }

    override fun setAlpha(alpha: Int) {
        mHand.alpha = alpha
        for (icon in mIcons) {
            icon.alpha = alpha
        }
        invalidateSelf()
    }

    override fun getAlpha(): Int = mHand.alpha

    override fun setColorFilter(colorFilter: ColorFilter?) {
        // Do nothing
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private fun cancelAnimator(animator: ObjectAnimator?): ObjectAnimator? {
        animator?.cancel()
        return null
    }
}
