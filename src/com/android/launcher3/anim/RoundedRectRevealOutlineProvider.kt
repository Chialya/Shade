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

package com.android.launcher3.anim

import android.graphics.Rect

/**
 * A [RevealOutlineAnimation] that provides an outline that interpolates between two radii
 * and two [Rect]s.
 *
 * An example usage of this provider is an outline that starts out as a circle and ends
 * as a rounded rectangle.
 */
open class RoundedRectRevealOutlineProvider(
    private val mStartRadius: Float, private val mEndRadius: Float,
    private val mStartRect: Rect, private val mEndRect: Rect
) : RevealOutlineAnimation() {

    override fun shouldRemoveElevationDuringAnimation(): Boolean = false

    override fun setProgress(progress: Float) {
        mOutlineRadius = (1 - progress) * mStartRadius + progress * mEndRadius

        mOutline.left = ((1 - progress) * mStartRect.left + progress * mEndRect.left).toInt()
        mOutline.top = ((1 - progress) * mStartRect.top + progress * mEndRect.top).toInt()
        mOutline.right = ((1 - progress) * mStartRect.right + progress * mEndRect.right).toInt()
        mOutline.bottom = ((1 - progress) * mStartRect.bottom + progress * mEndRect.bottom).toInt()
    }
}
