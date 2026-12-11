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

package com.android.quickstep.util

import android.content.Context
import android.graphics.Rect
import androidx.annotation.AnyThread
import androidx.annotation.IntDef
import com.android.launcher3.DeviceProfile
import com.android.launcher3.R
import kotlin.math.max
import kotlin.math.min

object LayoutUtils {
    private const val MULTI_WINDOW_STRATEGY_HALF_SCREEN = 1
    private const val MULTI_WINDOW_STRATEGY_DEVICE_PROFILE = 2

    @Retention(AnnotationRetention.SOURCE)
    @IntDef(MULTI_WINDOW_STRATEGY_HALF_SCREEN, MULTI_WINDOW_STRATEGY_DEVICE_PROFILE)
    private annotation class MultiWindowStrategy

    /**
     * The height for the swipe up motion
     */
    @JvmStatic
    @Suppress("UNUSED_PARAMETER")
    fun getDefaultSwipeHeight(context: Context?, dp: DeviceProfile): Float {
        var swipeHeight = dp.allAppsCellHeightPx - dp.allAppsIconTextSizePx
        // Assume the phone is using gesture mode, as it does not matter much.
        swipeHeight -= dp.insets.bottom
        return swipeHeight
    }

    @JvmStatic
    fun calculateLauncherTaskSize(context: Context, dp: DeviceProfile, outRect: Rect) {
        val extraSpace = if (dp.isVerticalBarLayout) {
            0f
        } else {
            val res = context.resources
            getDefaultSwipeHeight(context, dp) + dp.verticalDragHandleSizePx +
                    res.getDimensionPixelSize(R.dimen.dynamic_grid_hotseat_extra_vertical_size) +
                    res.getDimensionPixelSize(R.dimen.dynamic_grid_hotseat_bottom_padding)
        }
        calculateTaskSize(context, dp, extraSpace, MULTI_WINDOW_STRATEGY_HALF_SCREEN, outRect)
    }

    @JvmStatic
    fun calculateFallbackTaskSize(context: Context, dp: DeviceProfile, outRect: Rect) {
        calculateTaskSize(context, dp, 0f, MULTI_WINDOW_STRATEGY_DEVICE_PROFILE, outRect)
    }

    @AnyThread
    @JvmStatic
    fun calculateTaskSize(
        context: Context,
        dp: DeviceProfile,
        extraVerticalSpace: Float,
        @MultiWindowStrategy multiWindowStrategy: Int,
        outRect: Rect
    ) {
        var taskWidth: Float
        var taskHeight: Float
        val paddingHorz: Float
        val res = context.resources
        val insets = dp.insets

        if (dp.isMultiWindowMode) {
            if (multiWindowStrategy == MULTI_WINDOW_STRATEGY_HALF_SCREEN) {
                val fullDp = dp.fullScreenProfile
                // Use availableWidthPx and availableHeightPx instead of widthPx and heightPx to
                // account for system insets
                taskWidth = fullDp.availableWidthPx.toFloat()
                taskHeight = fullDp.availableHeightPx.toFloat()
                val halfDividerSize = res.getDimension(R.dimen.multi_window_task_divider_size) / 2

                if (fullDp.isLandscape) {
                    taskWidth = taskWidth / 2 - halfDividerSize
                } else {
                    taskHeight = taskHeight / 2 - halfDividerSize
                }
            } else {
                // multiWindowStrategy == MULTI_WINDOW_STRATEGY_DEVICE_PROFILE
                taskWidth = dp.widthPx.toFloat()
                taskHeight = dp.heightPx.toFloat()
            }
            paddingHorz = res.getDimension(R.dimen.multi_window_task_card_horz_space)
        } else {
            taskWidth = dp.availableWidthPx.toFloat()
            taskHeight = dp.availableHeightPx.toFloat()
            paddingHorz = res.getDimension(if (dp.isVerticalBarLayout)
                R.dimen.landscape_task_card_horz_space
            else
                R.dimen.portrait_task_card_horz_space)
        }

        val topIconMargin = res.getDimension(R.dimen.task_thumbnail_top_margin)
        val paddingVert = res.getDimension(R.dimen.task_card_vert_space)

        // Note this should be same as dp.availableWidthPx and dp.availableHeightPx unless
        // we override the insets ourselves.
        val launcherVisibleWidth = dp.widthPx - insets.left - insets.right
        val launcherVisibleHeight = dp.heightPx - insets.top - insets.bottom

        val availableHeight = launcherVisibleHeight - topIconMargin - extraVerticalSpace - paddingVert
        val availableWidth = launcherVisibleWidth - paddingHorz

        val scale = min(availableWidth / taskWidth, availableHeight / taskHeight)
        val outWidth = scale * taskWidth
        val outHeight = scale * taskHeight

        // Center in the visible space
        val x = insets.left + (launcherVisibleWidth - outWidth) / 2
        val y = insets.top + max(topIconMargin,
            (launcherVisibleHeight - extraVerticalSpace - outHeight) / 2)
        outRect.set(Math.round(x), Math.round(y),
            Math.round(x) + Math.round(outWidth), Math.round(y) + Math.round(outHeight))
    }

    @JvmStatic
    fun getShelfTrackingDistance(context: Context, dp: DeviceProfile): Int {
        // Track the bottom of the window.
        val shelfHeight = dp.hotseatBarSizePx + dp.insets.bottom
        val spaceBetweenShelfAndRecents =
            context.resources.getDimension(R.dimen.task_card_vert_space).toInt()
        return shelfHeight + spaceBetweenShelfAndRecents
    }
}
