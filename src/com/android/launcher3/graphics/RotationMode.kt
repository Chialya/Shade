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

import android.content.Context
import android.graphics.Rect

abstract class RotationMode(@JvmField val surfaceRotation: Float) {

    @JvmField
    val isTransposed: Boolean = surfaceRotation != 0f

    fun mapRect(rect: Rect, out: Rect) {
        mapRect(rect.left, rect.top, rect.right, rect.bottom, out)
    }

    open fun mapRect(left: Int, top: Int, right: Int, bottom: Int, out: Rect) {
        out.set(left, top, right, bottom)
    }

    open fun mapInsets(context: Context, insets: Rect, out: Rect) {
        out.set(insets)
    }

    open fun toNaturalGravity(absoluteGravity: Int): Int = absoluteGravity

    companion object {
        @JvmField
        var NORMAL: RotationMode = object : RotationMode(0f) {}
    }
}
