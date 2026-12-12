/*
 * Copyright (C) 2018 The Android Open Source Project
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

import android.animation.ObjectAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.Intent.ACTION_SCREEN_OFF
import android.content.Intent.ACTION_USER_PRESENT
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.Property
import android.view.View
import androidx.core.graphics.ColorUtils
import com.android.launcher3.R
import com.android.launcher3.ResourceUtils
import com.android.launcher3.Workspace
import com.android.launcher3.icons.GraphicsUtils.setColorAlphaBound
import com.android.launcher3.uioverrides.WallpaperColorInfo
import com.android.launcher3.util.Themes

/**
 * View scrim which draws behind hotseat and workspace
 */
open class WorkspaceAndHotseatScrim(view: View) : Scrim(view) {

    private val mReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action
            if (ACTION_SCREEN_OFF == action) {
                mAnimateScrimOnNextDraw = true
            } else if (ACTION_USER_PRESENT == action) {
                // ACTION_USER_PRESENT is sent after onStart/onResume. This covers the case where
                // the user unlocked and the Launcher is not in the foreground.
                mAnimateScrimOnNextDraw = false
            }
        }
    }

    private val mHighlightRect = Rect()

    private var mWorkspace: Workspace? = null

    private var mDrawTopScrim = false
    private var mDrawBottomScrim = false

    private val mFinalMaskRect = RectF()
    private val mBottomMaskPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val mMaskHeight: Int = ResourceUtils.pxFromDp(ALPHA_MASK_BITMAP_DP.toFloat(),
        view.resources.displayMetrics)

    private val mTopScrim: Drawable? =
        Themes.getAttrDrawable(view.context, R.attr.workspaceStatusBarScrim)
    private val mBottomMask: Bitmap? = if (mTopScrim == null) null else createDitheredAlphaMask()

    private var mSysUiProgress = 1f
    private var mHideSysUiScrim: Boolean = mTopScrim == null

    private var mAnimateScrimOnNextDraw = false
    private var mSysUiAnimMultiplier = 1f

    init {
        onExtractedColorsChanged(mWallpaperColorInfo)
    }

    fun setWorkspace(workspace: Workspace) {
        mWorkspace = workspace
    }

    override fun draw(canvas: Canvas) {
        // Draw the background below children.
        if (mScrimAlpha > 0) {
            val workspace = mWorkspace!!
            // Update the scroll position first to ensure scrim cutout is in the right place.
            workspace.computeScrollWithoutInvalidation()
            val currCellLayout = workspace.currentDragOverlappingLayout
            canvas.save()
            if (currCellLayout != null && currCellLayout !== mLauncher.hotseat) {
                // Cut a hole in the darkening scrim on the page that should be highlighted, if any.
                mLauncher.dragLayer
                    .getDescendantRectRelativeToSelf(currCellLayout, mHighlightRect)
                canvas.clipOutRect(mHighlightRect)
            }

            super.draw(canvas)
            canvas.restore()
        }

        if (!mHideSysUiScrim) {
            if (mSysUiProgress <= 0) {
                mAnimateScrimOnNextDraw = false
                return
            }

            if (mAnimateScrimOnNextDraw) {
                mSysUiAnimMultiplier = 0f
                reapplySysUiAlphaNoInvalidate()

                animateToSysuiMultiplier(1f, 600,
                    mLauncher.window.transitionBackgroundFadeDuration)
                mAnimateScrimOnNextDraw = false
            }

            if (mDrawTopScrim) {
                mTopScrim!!.draw(canvas)
            }
            if (mDrawBottomScrim) {
                canvas.drawBitmap(mBottomMask!!, null, mFinalMaskRect, mBottomMaskPaint)
            }
        }
    }

    fun animateToSysuiMultiplier(toMultiplier: Float, duration: Long, startDelay: Long) {
        val anim = ObjectAnimator.ofFloat(this, SYSUI_ANIM_MULTIPLIER, toMultiplier)
        anim.setAutoCancel(true)
        anim.duration = duration
        anim.startDelay = startDelay
        anim.start()
    }

    fun onInsetsChanged(insets: Rect) {
        mDrawTopScrim = mTopScrim != null && insets.top > 0
        mDrawBottomScrim = mBottomMask != null &&
            !mLauncher.deviceProfile.isVerticalBarLayout
    }

    override fun onViewAttachedToWindow(view: View) {
        super.onViewAttachedToWindow(view)

        if (mTopScrim != null) {
            val filter = IntentFilter(ACTION_SCREEN_OFF)
            filter.addAction(ACTION_USER_PRESENT) // When the device wakes up + keyguard is gone
            mRoot.context.registerReceiver(mReceiver, filter)
        }
    }

    override fun onViewDetachedFromWindow(view: View) {
        super.onViewDetachedFromWindow(view)
        if (mTopScrim != null) {
            mRoot.context.unregisterReceiver(mReceiver)
        }
    }

    override fun onExtractedColorsChanged(wallpaperColorInfo: WallpaperColorInfo) {
        // for super light wallpaper it needs to be darken for contrast to workspace
        // for dark wallpapers the text is white so darkening works as well
        mBottomMaskPaint.color = ColorUtils.compositeColors(DARK_SCRIM_COLOR,
            wallpaperColorInfo.getMainColor())
        reapplySysUiAlpha()
        super.onExtractedColorsChanged(wallpaperColorInfo)
    }

    fun setSize(w: Int, h: Int) {
        if (mTopScrim != null) {
            mTopScrim.setBounds(0, 0, w, h)
            mFinalMaskRect.set(0f, (h - mMaskHeight).toFloat(), w.toFloat(), h.toFloat())
        }
    }

    fun hideSysUiScrim(hideSysUiScrim: Boolean) {
        mHideSysUiScrim = hideSysUiScrim || (mTopScrim == null)
        if (!hideSysUiScrim) {
            mAnimateScrimOnNextDraw = true
        }
        invalidate()
    }

    private fun setSysUiProgress(progress: Float) {
        if (progress != mSysUiProgress) {
            mSysUiProgress = progress
            reapplySysUiAlpha()
        }
    }

    private fun reapplySysUiAlpha() {
        reapplySysUiAlphaNoInvalidate()
        if (!mHideSysUiScrim) {
            invalidate()
        }
    }

    private fun reapplySysUiAlphaNoInvalidate() {
        val factor = mSysUiProgress * mSysUiAnimMultiplier
        mBottomMaskPaint.alpha = Math.round(MAX_HOTSEAT_SCRIM_ALPHA * factor)
        mTopScrim?.alpha = Math.round(255 * factor)
    }

    fun createDitheredAlphaMask(): Bitmap {
        val dm = mLauncher.resources.displayMetrics
        val width = ResourceUtils.pxFromDp(ALPHA_MASK_WIDTH_DP.toFloat(), dm)
        val gradientHeight = ResourceUtils.pxFromDp(ALPHA_MASK_HEIGHT_DP.toFloat(), dm)
        val dst = Bitmap.createBitmap(width, mMaskHeight, Bitmap.Config.ALPHA_8)
        val c = Canvas(dst)
        val paint = Paint(Paint.DITHER_FLAG)
        val lg = LinearGradient(0f, 0f, 0f, gradientHeight.toFloat(),
            intArrayOf(
                0x00FFFFFF,
                setColorAlphaBound(Color.WHITE, (0xFF * 0.95).toInt()),
                0xFFFFFFFF.toInt()),
            floatArrayOf(0f, 0.8f, 1f),
            Shader.TileMode.CLAMP)
        paint.shader = lg
        c.drawRect(0f, 0f, width.toFloat(), gradientHeight.toFloat(), paint)
        return dst
    }

    companion object {
        @JvmField
        var SYSUI_PROGRESS: Property<WorkspaceAndHotseatScrim, Float> =
            object : Property<WorkspaceAndHotseatScrim, Float>(
                java.lang.Float.TYPE, "sysUiProgress") {
                override fun get(scrim: WorkspaceAndHotseatScrim): Float = scrim.mSysUiProgress

                override fun set(scrim: WorkspaceAndHotseatScrim, value: Float) {
                    scrim.setSysUiProgress(value)
                }
            }

        private val SYSUI_ANIM_MULTIPLIER: Property<WorkspaceAndHotseatScrim, Float> =
            object : Property<WorkspaceAndHotseatScrim, Float>(
                java.lang.Float.TYPE, "sysUiAnimMultiplier") {
                override fun get(scrim: WorkspaceAndHotseatScrim): Float =
                    scrim.mSysUiAnimMultiplier

                override fun set(scrim: WorkspaceAndHotseatScrim, value: Float) {
                    scrim.mSysUiAnimMultiplier = value
                    scrim.reapplySysUiAlpha()
                }
            }

        private const val DARK_SCRIM_COLOR = 0x55000000
        private const val MAX_HOTSEAT_SCRIM_ALPHA = 100
        private const val ALPHA_MASK_HEIGHT_DP = 500
        private const val ALPHA_MASK_BITMAP_DP = 200
        private const val ALPHA_MASK_WIDTH_DP = 2
    }
}
