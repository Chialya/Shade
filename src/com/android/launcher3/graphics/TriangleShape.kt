/*
 * Copyright (C) 2016 The Android Open Source Project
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

import android.graphics.Outline
import android.graphics.Path
import android.graphics.drawable.shapes.PathShape

/**
 * Wrapper around [android.graphics.drawable.shapes.PathShape]
 * that creates a shape with a triangular path (pointing up or down).
 */
open class TriangleShape(path: Path, stdWidth: Float, stdHeight: Float) :
    PathShape(path, stdWidth, stdHeight) {

    private val mTriangularPath: Path = path

    override fun getOutline(outline: Outline) {
        outline.setPath(mTriangularPath)
    }

    companion object {
        @JvmStatic
        fun create(width: Float, height: Float, isPointingUp: Boolean): TriangleShape {
            val triangularPath = Path()
            if (isPointingUp) {
                triangularPath.moveTo(0f, height)
                triangularPath.lineTo(width, height)
                triangularPath.lineTo(width / 2, 0f)
                triangularPath.close()
            } else {
                triangularPath.moveTo(0f, 0f)
                triangularPath.lineTo(width / 2, height)
                triangularPath.lineTo(width, 0f)
                triangularPath.close()
            }
            return TriangleShape(triangularPath, width, height)
        }
    }
}
