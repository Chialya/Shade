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

package com.android.launcher3.icons

import android.graphics.Bitmap
import android.graphics.Color
import android.util.SparseArray
import kotlin.math.sqrt

/**
 * Utility class for extracting colors from a bitmap.
 */
open class ColorExtractor {

    private val NUM_SAMPLES = 20
    private val mTmpHsv = FloatArray(3)
    private val mTmpHueScoreHistogram = FloatArray(360)
    private val mTmpPixels = IntArray(NUM_SAMPLES)
    private val mTmpRgbScores = SparseArray<Float>()

    /**
     * This picks a dominant color, looking for high-saturation, high-value, repeated hues.
     * @param bitmap The bitmap to scan
     */
    fun findDominantColorByHue(bitmap: Bitmap): Int {
        return findDominantColorByHue(bitmap, NUM_SAMPLES)
    }

    /**
     * This picks a dominant color, looking for high-saturation, high-value, repeated hues.
     * @param bitmap The bitmap to scan
     */
    fun findDominantColorByHue(bitmap: Bitmap, samples: Int): Int {
        val height = bitmap.height
        val width = bitmap.width
        var sampleStride = sqrt(((height * width) / samples).toDouble()).toInt()
        if (sampleStride < 1) {
            sampleStride = 1
        }

        // This is an out-param, for getting the hsv values for an rgb
        val hsv = mTmpHsv
        hsv.fill(0f)

        // First get the best hue, by creating a histogram over 360 hue buckets,
        // where each pixel contributes a score weighted by saturation, value, and alpha.
        val hueScoreHistogram = mTmpHueScoreHistogram
        hueScoreHistogram.fill(0f)
        var highScore = -1f
        var bestHue = -1

        val pixels = if (mTmpPixels.size >= samples) mTmpPixels else IntArray(samples)
        pixels.fill(0)
        var pixelCount = 0

        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val argb = bitmap.getPixel(x, y)
                val alpha = 0xFF and (argb shr 24)
                if (alpha >= 0x80) {
                    // Remove the alpha channel.
                    val rgb = argb or 0xFF000000.toInt()
                    Color.colorToHSV(rgb, hsv)
                    // Bucket colors by the 360 integer hues.
                    val hue = hsv[0].toInt()
                    // Defensively avoid array bounds violations.
                    if (hue >= 0 && hue < hueScoreHistogram.size) {
                        if (pixelCount < samples) {
                            pixels[pixelCount++] = rgb
                        }
                        val score = hsv[1] * hsv[2]
                        hueScoreHistogram[hue] += score
                        if (hueScoreHistogram[hue] > highScore) {
                            highScore = hueScoreHistogram[hue]
                            bestHue = hue
                        }
                    }
                } // else: drop mostly-transparent pixels.
                x += sampleStride
            }
            y += sampleStride
        }

        val rgbScores = mTmpRgbScores
        rgbScores.clear()
        var bestColor = 0xff000000.toInt()
        highScore = -1f
        // Go back over the RGB colors that match the winning hue,
        // creating a histogram of weighted s*v scores, for up to 100*100 [s,v] buckets.
        // The highest-scoring RGB color wins.
        for (i in 0 until pixelCount) {
            val rgb = pixels[i]
            Color.colorToHSV(rgb, hsv)
            val hue = hsv[0].toInt()
            if (hue == bestHue) {
                val s = hsv[1]
                val v = hsv[2]
                val bucket = (s * 100).toInt() + (v * 10000).toInt()
                // Score by cumulative saturation * value.
                val score = s * v
                val oldTotal = rgbScores.get(bucket)
                val newTotal = if (oldTotal == null) score else oldTotal + score
                rgbScores.put(bucket, newTotal)
                if (newTotal > highScore) {
                    highScore = newTotal
                    // All the colors in the winning bucket are very similar. Last in wins.
                    bestColor = rgb
                }
            }
        }
        return bestColor
    }
}
