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

package amirz.shade.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Path.Direction
import android.graphics.Path.Op
import android.util.AttributeSet
import android.view.animation.Interpolator
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.ColorUtils.compositeColors
import com.android.launcher3.LauncherState
import com.android.launcher3.LauncherState.Companion.ALL_APPS_HEADER_EXTRA
import com.android.launcher3.LauncherState.Companion.BACKGROUND_APP
import com.android.launcher3.LauncherState.Companion.OVERVIEW
import com.android.launcher3.LauncherStateManager
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.anim.AnimatorSetBuilder
import com.android.launcher3.anim.Interpolators.ACCEL
import com.android.launcher3.anim.Interpolators.DEACCEL_3
import com.android.launcher3.anim.Interpolators.LINEAR
import com.android.launcher3.anim.PropertySetter.Companion.NO_ANIM_PROPERTY_SETTER
import com.android.launcher3.icons.GraphicsUtils.setColorAlphaBound
import com.android.launcher3.uioverrides.WallpaperColorInfo
import com.android.launcher3.util.Themes
import com.android.launcher3.views.ScrimView
import kotlin.math.min

/**
 * Scrim used for all-apps and shelf in Overview
 * In transposed layout, it behaves as a simple color scrim.
 * In portrait layout, it draws a rounded rect such that
 *    From normal state to overview state, the shelf just fades in and does not move
 *    From overview state to all-apps state the shelf moves up and fades in to cover the screen
 */
class ShadeScrimView(context: Context, attrs: AttributeSet?) : ScrimView(context, attrs),
    LauncherStateManager.StateHandler {

    // In transposed layout, we simply draw a flat color.
    private var mDrawingFlatColor = true

    // For shelf mode
    private val mEndAlpha: Int
    private val mRadius: Float
    private val mShelfMaxScrimAlpha: Int
    private val mPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Mid point where the alpha changes
    private var mMidAlpha = 0
    private var mMidProgress = 0f

    // The progress at which the drag handle starts moving up with the shelf.
    private var mDragHandleProgress = 0f

    private val mBeforeMidProgressColorInterpolator: Interpolator = ACCEL
    private val mAfterMidProgressColorInterpolator: Interpolator = ACCEL

    private var mShiftRange = 0f

    private val mShelfOffset: Float
    private var mTopOffset = 0f
    private var mShelfTop = 0f
    private var mShelfTopAtThreshold = 0f

    private var mShelfColor = 0
    private var mRemainingScreenColor = 0

    private val mTempPath = Path()
    private val mRemainingScreenPath = Path()
    private var mRemainingScreenPathValid = false

    private val mOverrideEndScrim: Int

    init {
        mShelfMaxScrimAlpha = Math.round(OVERVIEW.getOverviewScrimAlpha(mLauncher) * 255)

        mRadius = BOTTOM_CORNER_RADIUS_RATIO * Themes.getDialogCornerRadius(context)
        mShelfOffset = context.resources.getDimension(R.dimen.shelf_surface_offset)
        // Just assume the easiest UI for now, until we have the proper layout information.

        var overlayEndScrim = Themes.getAttrColor(context, R.attr.shadeColorAllAppsOverlay)
        if (ColorUtils.setAlphaComponent(overlayEndScrim, 0) != overlayEndScrim) {
            val isDark = Themes.getAttrBoolean(context, R.attr.isMainColorDark)
            // Alpha is not zero, so update it to the right value.
            overlayEndScrim = ColorUtils.setAlphaComponent(overlayEndScrim,
                context.resources.getInteger(if (isDark) R.integer.shade_all_apps_dark_alpha
                else R.integer.shade_all_apps_light_alpha))
        }

        mOverrideEndScrim = compositeColors(overlayEndScrim, mEndScrim)
        mEndAlpha = Color.alpha(mOverrideEndScrim)
    }

    override fun onExtractedColorsChanged(wallpaperColorInfo: WallpaperColorInfo) {
        mScrimColor = wallpaperColorInfo.getMainColor()
        mEndFlatColor = compositeColors(mOverrideEndScrim, setColorAlphaBound(
            mScrimColor, Math.round((mShelfMaxScrimAlpha * 255).toFloat())))
        mEndFlatColorAlpha = Color.alpha(mEndFlatColor)
        updateColors()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        mRemainingScreenPathValid = false
    }

    override fun reInitUi() {
        val dp = mLauncher.deviceProfile
        mDrawingFlatColor = dp.isVerticalBarLayout
        if (!mDrawingFlatColor) {
            mRemainingScreenPathValid = false
            mShiftRange = mLauncher.allAppsController.shiftRange

            if ((OVERVIEW.getVisibleElements(mLauncher) and ALL_APPS_HEADER_EXTRA) == 0) {
                mMidProgress = 1f
                mDragHandleProgress = 1f
                mMidAlpha = 0
            } else {
                mMidAlpha = Themes.getAttrInteger(context, R.attr.allAppsInterimScrimAlpha)
                mMidProgress = OVERVIEW.getVerticalProgress(mLauncher)
                val hotseatPadding = dp.hotseatLayoutPadding
                val hotseatSize = dp.hotseatBarSizePx + dp.insets.bottom +
                        hotseatPadding.bottom + hotseatPadding.top
                val dragHandleTop = min(hotseatSize.toFloat(),
                    dp.allAppsCellHeightPx - dp.allAppsIconTextSizePx)
                mDragHandleProgress = 1 - (dragHandleTop / mShiftRange)
            }
            mTopOffset = dp.insets.top - mShelfOffset
            mShelfTopAtThreshold = mShiftRange * SCRIM_CATCHUP_THRESHOLD + mTopOffset
        }
        updateColors()
        updateDragHandleAlpha()
        invalidate()
    }

    public override fun updateColors() {
        super.updateColors()
        if (mDrawingFlatColor) {
            mDragHandleOffset = 0f
            return
        }

        mDragHandleOffset = mShelfOffset - mDragHandleSize
        mShelfTop = if (mProgress >= SCRIM_CATCHUP_THRESHOLD) {
            mShiftRange * mProgress + mTopOffset
        } else {
            Utilities.mapRange(mProgress / SCRIM_CATCHUP_THRESHOLD, -mRadius, mShelfTopAtThreshold)
        }

        if (mProgress >= 1) {
            mRemainingScreenColor = 0
            mShelfColor = 0
            if (mLauncher.stateManager.state === BACKGROUND_APP) {
                // Show the shelf background when peeking during swipe up.
                mShelfColor = setColorAlphaBound(mOverrideEndScrim, mMidAlpha)
            }
        } else if (mProgress >= mMidProgress) {
            mRemainingScreenColor = 0

            val alpha = Math.round(Utilities.mapToRange(mProgress, mMidProgress, 1f,
                mMidAlpha.toFloat(), 0f, mBeforeMidProgressColorInterpolator))
            mShelfColor = setColorAlphaBound(mOverrideEndScrim, alpha)
        } else {
            // Note that these ranges and interpolators are inverted because progress goes 1 to 0.
            val alpha = Math.round(Utilities.mapToRange(mProgress, 0f, mMidProgress,
                mEndAlpha.toFloat(), mMidAlpha.toFloat(), mAfterMidProgressColorInterpolator))
            mShelfColor = setColorAlphaBound(mOverrideEndScrim, alpha)

            val remainingScrimAlpha = if (mShelfMaxScrimAlpha == 0) 0
            else Math.round(Utilities.mapToRange(mProgress, 0f, mMidProgress,
                mShelfMaxScrimAlpha.toFloat(), 0f, LINEAR))
            mRemainingScreenColor = setColorAlphaBound(mScrimColor, remainingScrimAlpha)
        }

        if (mProgress < mDragHandleProgress) {
            mDragHandleOffset += mShiftRange * (mDragHandleProgress - mProgress)
        }
    }

    override fun onDraw(canvas: Canvas) {
        drawBackground(canvas)
        drawDragHandle(canvas)
    }

    private fun drawBackground(canvas: Canvas) {
        if (mDrawingFlatColor) {
            if (mCurrentFlatColor != 0) {
                canvas.drawColor(mCurrentFlatColor)
            }
            return
        }

        if (Color.alpha(mShelfColor) == 0) {
            return
        } else if (mProgress <= 0) {
            canvas.drawColor(mShelfColor)
            return
        }

        val height = height
        val width = width
        // Draw the scrim over the remaining screen if needed.
        if (mRemainingScreenColor != 0) {
            if (!mRemainingScreenPathValid) {
                mTempPath.reset()
                // Using a arbitrary '+10' in the bottom to avoid any left-overs at the
                // corners due to rounding issues.
                mTempPath.addRoundRect(0f, height - mRadius, width.toFloat(),
                    height + mRadius + 10, mRadius, mRadius, Direction.CW)
                mRemainingScreenPath.reset()
                mRemainingScreenPath.addRect(0f, 0f, width.toFloat(), height.toFloat(),
                    Direction.CW)
                mRemainingScreenPath.op(mTempPath, Op.DIFFERENCE)
            }

            val offset = height - mRadius - mShelfTop
            canvas.translate(0f, -offset)
            mPaint.color = mRemainingScreenColor
            canvas.drawPath(mRemainingScreenPath, mPaint)
            canvas.translate(0f, offset)
        }

        mPaint.color = mShelfColor
        canvas.drawRoundRect(0f, mShelfTop, width.toFloat(), height + mRadius,
            mRadius, mRadius, mPaint)
    }

    override fun setState(state: LauncherState) {
        setAlphas(state, null, AnimatorSetBuilder())
    }

    override fun setStateWithAnimation(
        toState: LauncherState,
        builder: AnimatorSetBuilder,
        config: LauncherStateManager.AnimationConfig
    ) {
        setAlphas(toState, config, builder)
    }

    fun setAlphas(
        state: LauncherState,
        config: LauncherStateManager.AnimationConfig?,
        builder: AnimatorSetBuilder
    ) {
        val setter = config?.getPropertySetter(builder) ?: NO_ANIM_PROPERTY_SETTER
        setter.setViewAlpha(this, if (state === OVERVIEW) 0f else 1f, DEACCEL_3)
    }

    companion object {
        // If the progress is more than this, shelf follows the finger, otherwise it moves faster to
        // cover the whole screen
        private const val SCRIM_CATCHUP_THRESHOLD = 0.2f

        // Temporarily needed until android.R.attr.bottomDialogCornerRadius becomes public
        private const val BOTTOM_CORNER_RADIUS_RATIO = 2f
    }
}
