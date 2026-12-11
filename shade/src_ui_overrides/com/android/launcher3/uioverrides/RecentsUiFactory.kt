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

package com.android.launcher3.uioverrides

import android.content.Context
import android.graphics.Rect
import android.view.Gravity
import com.android.launcher3.DeviceProfile
import com.android.launcher3.Launcher
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.graphics.RotationMode
import com.android.launcher3.uioverrides.touchcontrollers.FlingAndHoldTouchController
import com.android.launcher3.uioverrides.touchcontrollers.StatusBarTouchController
import com.android.launcher3.util.TouchController
import kotlin.math.max

/**
 * Provides recents-related [UiFactory] logic and classes.
 */
abstract class RecentsUiFactory {
    companion object {
        @JvmField
        val ROTATION_LANDSCAPE: RotationMode = object : RotationMode(-90f) {
            override fun mapRect(left: Int, top: Int, right: Int, bottom: Int, out: Rect) {
                out.left = top
                out.top = right
                out.right = bottom
                out.bottom = left
            }

            override fun mapInsets(context: Context, insets: Rect, out: Rect) {
                // If there is a display cutout, the top insets in portrait would also include the
                // cutout, which we will get as the left inset in landscape. Using the max of left and
                // top allows us to cover both cases (with or without cutout).
                out.top = max(insets.top, insets.left)
                out.bottom = max(insets.right, insets.bottom)
                out.left = 0
                out.right = 0
            }
        }

        @JvmField
        val ROTATION_SEASCAPE: RotationMode = object : RotationMode(90f) {
            override fun mapRect(left: Int, top: Int, right: Int, bottom: Int, out: Rect) {
                out.left = bottom
                out.top = left
                out.right = top
                out.bottom = right
            }

            override fun mapInsets(context: Context, insets: Rect, out: Rect) {
                out.top = max(insets.top, insets.right)
                out.bottom = max(insets.left, insets.bottom)
                out.left = 0
                out.right = 0
            }

            override fun toNaturalGravity(absoluteGravity: Int): Int {
                var horizontalGravity = absoluteGravity and Gravity.HORIZONTAL_GRAVITY_MASK
                var verticalGravity = absoluteGravity and Gravity.VERTICAL_GRAVITY_MASK

                if (horizontalGravity == Gravity.RIGHT) {
                    horizontalGravity = Gravity.LEFT
                } else if (horizontalGravity == Gravity.LEFT) {
                    horizontalGravity = Gravity.RIGHT
                }

                if (verticalGravity == Gravity.TOP) {
                    verticalGravity = Gravity.BOTTOM
                } else if (verticalGravity == Gravity.BOTTOM) {
                    verticalGravity = Gravity.TOP
                }

                return ((absoluteGravity and Gravity.HORIZONTAL_GRAVITY_MASK.inv()) and
                        Gravity.VERTICAL_GRAVITY_MASK.inv()) or horizontalGravity or verticalGravity
            }
        }

        @JvmStatic
        fun getRotationMode(dp: DeviceProfile): RotationMode =
            if (!dp.isVerticalBarLayout) RotationMode.NORMAL
            else if (dp.isSeascape) ROTATION_SEASCAPE else ROTATION_LANDSCAPE

        @JvmStatic
        fun createTouchControllers(launcher: Launcher): Array<TouchController> {
            val list = ArrayList<TouchController>()
            list.add(launcher.dragController)
            list.add(FlingAndHoldTouchController(launcher))
            if (BaseFlags.PULL_DOWN_STATUS_BAR) {
                list.add(StatusBarTouchController(launcher))
            }
            return list.toTypedArray()
        }
    }
}
