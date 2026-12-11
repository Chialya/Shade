/*
 * Copyright (C) 2014 The Android Open Source Project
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
 * limitations under the License
 */

package com.android.launcher3.uioverrides.dynamicui

import android.graphics.Color
import android.util.Log
import androidx.annotation.ColorInt
import androidx.annotation.FloatRange
import androidx.annotation.IntRange
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Helper class to process legacy (Holo) notifications to make them look like material notifications.
 */
object ContrastColorUtil {
    private const val TAG = "ContrastColorUtil"

    @JvmStatic
    fun calculateContrast(foregroundColor: Int, backgroundColor: Int): Double {
        return ColorUtilsFromCompat.calculateContrast(foregroundColor, backgroundColor)
    }

    /**
     * Framework copy of functions needed from android.support.v4.graphics.ColorUtils.
     */
    private object ColorUtilsFromCompat {
        private val TEMP_ARRAY = ThreadLocal<DoubleArray>()

        /**
         * Composite two potentially translucent colors over each other and returns the result.
         */
        fun compositeColors(@ColorInt foreground: Int, @ColorInt background: Int): Int {
            val bgAlpha = Color.alpha(background)
            val fgAlpha = Color.alpha(foreground)
            val a = compositeAlpha(fgAlpha, bgAlpha)

            val r = compositeComponent(Color.red(foreground), fgAlpha,
                    Color.red(background), bgAlpha, a)
            val g = compositeComponent(Color.green(foreground), fgAlpha,
                    Color.green(background), bgAlpha, a)
            val b = compositeComponent(Color.blue(foreground), fgAlpha,
                    Color.blue(background), bgAlpha, a)

            return Color.argb(a, r, g, b)
        }

        private fun compositeAlpha(foregroundAlpha: Int, backgroundAlpha: Int): Int {
            return 0xFF - ((0xFF - backgroundAlpha) * (0xFF - foregroundAlpha)) / 0xFF
        }

        private fun compositeComponent(fgC: Int, fgA: Int, bgC: Int, bgA: Int, a: Int): Int {
            if (a == 0) return 0
            return ((0xFF * fgC * fgA) + (bgC * bgA * (0xFF - fgA))) / (a * 0xFF)
        }

        /**
         * Returns the luminance of a color as a float between `0.0` and `1.0`.
         *
         * Defined as the Y component in the XYZ representation of `color`.
         */
        @FloatRange(from = 0.0, to = 1.0)
        fun calculateLuminance(@ColorInt color: Int): Double {
            val result = getTempDouble3Array()
            colorToXYZ(color, result)
            // Luminance is the Y component
            return result[1] / 100
        }

        /**
         * Returns the contrast ratio between `foreground` and `background`.
         * `background` must be opaque.
         *
         * Formula defined
         * [here](http://www.w3.org/TR/2008/REC-WCAG20-20081211/#contrast-ratiodef).
         */
        fun calculateContrast(@ColorInt foreground: Int, @ColorInt background: Int): Double {
            var fg = foreground
            if (Color.alpha(background) != 255) {
                Log.wtf(TAG, "background can not be translucent: #" +
                        Integer.toHexString(background))
            }
            if (Color.alpha(fg) < 255) {
                // If the foreground is translucent, composite the foreground over the background
                fg = compositeColors(fg, background)
            }

            val luminance1 = calculateLuminance(fg) + 0.05
            val luminance2 = calculateLuminance(background) + 0.05

            // Now return the lighter luminance divided by the darker luminance
            return max(luminance1, luminance2) / min(luminance1, luminance2)
        }

        /**
         * Convert the ARGB color to it's CIE XYZ representative components.
         *
         * The resulting XYZ representation will use the D65 illuminant and the CIE
         * 2° Standard Observer (1931).
         *
         * - outXyz[0] is X [0 ...95.047)
         * - outXyz[1] is Y [0...100)
         * - outXyz[2] is Z [0...108.883)
         *
         * @param color  the ARGB color to convert. The alpha component is ignored
         * @param outXyz 3-element array which holds the resulting LAB components
         */
        fun colorToXYZ(@ColorInt color: Int, outXyz: DoubleArray) {
            RGBToXYZ(Color.red(color), Color.green(color), Color.blue(color), outXyz)
        }

        /**
         * Convert RGB components to it's CIE XYZ representative components.
         *
         * The resulting XYZ representation will use the D65 illuminant and the CIE
         * 2° Standard Observer (1931).
         *
         * - outXyz[0] is X [0 ...95.047)
         * - outXyz[1] is Y [0...100)
         * - outXyz[2] is Z [0...108.883)
         *
         * @param r      red component value [0..255]
         * @param g      green component value [0..255]
         * @param b      blue component value [0..255]
         * @param outXyz 3-element array which holds the resulting XYZ components
         */
        @Suppress("FunctionName")
        fun RGBToXYZ(
            @IntRange(from = 0x0, to = 0xFF) r: Int,
            @IntRange(from = 0x0, to = 0xFF) g: Int,
            @IntRange(from = 0x0, to = 0xFF) b: Int,
            outXyz: DoubleArray
        ) {
            require(outXyz.size == 3) { "outXyz must have a length of 3." }

            var sr = r / 255.0
            sr = if (sr < 0.04045) sr / 12.92 else ((sr + 0.055) / 1.055).pow(2.4)
            var sg = g / 255.0
            sg = if (sg < 0.04045) sg / 12.92 else ((sg + 0.055) / 1.055).pow(2.4)
            var sb = b / 255.0
            sb = if (sb < 0.04045) sb / 12.92 else ((sb + 0.055) / 1.055).pow(2.4)

            outXyz[0] = 100 * (sr * 0.4124 + sg * 0.3576 + sb * 0.1805)
            outXyz[1] = 100 * (sr * 0.2126 + sg * 0.7152 + sb * 0.0722)
            outXyz[2] = 100 * (sr * 0.0193 + sg * 0.1192 + sb * 0.9505)
        }

        fun getTempDouble3Array(): DoubleArray {
            var result = TEMP_ARRAY.get()
            if (result == null) {
                result = DoubleArray(3)
                TEMP_ARRAY.set(result)
            }
            return result
        }
    }
}
