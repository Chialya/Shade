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
package com.android.launcher3.dragndrop

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.Point
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.util.Log
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.graphics.ShiftedBitmapDrawable
import com.android.launcher3.icons.BitmapRenderer
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Preconditions

/**
 * [AdaptiveIconDrawable] representation of a [FolderIcon]
 */
class FolderAdaptiveIcon private constructor(
    bg: Drawable,
    fg: Drawable,
    val badge: Drawable,
    private val mMask: Path
) : AdaptiveIconDrawable(bg, fg) {

    private val mConstantState: ConstantState = MyConstantState(bg.constantState!!,
        fg.constantState!!, badge.constantState!!, mMask)

    override fun getIconMask(): Path = mMask

    override fun getConstantState(): ConstantState = mConstantState

    private class MyConstantState(
        private val mBg: ConstantState,
        private val mFg: ConstantState,
        private val mBadge: ConstantState,
        private val mMask: Path
    ) : ConstantState() {

        override fun newDrawable(): Drawable {
            return FolderAdaptiveIcon(mBg.newDrawable(), mFg.newDrawable(),
                mBadge.newDrawable(), mMask)
        }

        override fun getChangingConfigurations(): Int {
            return mBg.changingConfigurations and mFg.changingConfigurations and
                    mBadge.changingConfigurations
        }
    }

    companion object {
        private const val TAG = "FolderAdaptiveIcon"

        @JvmStatic
        fun createFolderAdaptiveIcon(
            launcher: Launcher, folderId: Int, dragViewSize: Point
        ): FolderAdaptiveIcon? {
            Preconditions.assertNonUiThread()
            val margin = launcher.resources
                .getDimensionPixelSize(R.dimen.blur_size_medium_outline)

            // Allocate various bitmaps on the background thread, because why not!
            val width = dragViewSize.x - margin
            val height = dragViewSize.y - margin
            if (width <= 0 || height <= 0) {
                return null
            }
            val badge = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

            // Create the actual drawable on the UI thread to avoid race conditions with
            // FolderIcon draw pass
            return try {
                MAIN_EXECUTOR.submit<FolderAdaptiveIcon?> {
                    val icon = launcher.findFolderIcon(folderId)
                    if (icon == null) null else createDrawableOnUiThread(icon, badge, dragViewSize)
                }.get()
            } catch (e: Exception) {
                Log.e(TAG, "Unable to create folder icon", e)
                null
            }
        }

        /**
         * Initializes various bitmaps on the UI thread and returns the final drawable.
         */
        private fun createDrawableOnUiThread(icon: FolderIcon,
                badgeBitmap: Bitmap, dragViewSize: Point): FolderAdaptiveIcon {
            Preconditions.assertUIThread()
            val margin = icon.resources.getDimension(R.dimen.blur_size_medium_outline) / 2

            val c = Canvas()
            val bg = icon.folderBackground

            // Initialize badge
            c.setBitmap(badgeBitmap)
            bg.drawShadow(c)
            bg.drawBackgroundStroke(c)
            icon.drawDot(c)

            // Initialize preview
            val sizeScaleFactor = 1 + 2 * getExtraInsetFraction()
            val previewWidth = (dragViewSize.x * sizeScaleFactor).toInt()
            val previewHeight = (dragViewSize.y * sizeScaleFactor).toInt()

            val shiftFactor = getExtraInsetFraction() / sizeScaleFactor
            val previewShiftX = shiftFactor * previewWidth
            val previewShiftY = shiftFactor * previewHeight

            val previewBitmap = BitmapRenderer.createHardwareBitmap(previewWidth, previewHeight
            ) { canvas ->
                val count = canvas.save()
                canvas.translate(previewShiftX, previewShiftY)
                icon.previewItemManager.draw(canvas)
                canvas.restoreToCount(count)
            }

            // Initialize mask
            val mask = Path()
            val m = Matrix()
            m.setTranslate(margin, margin)
            bg.clipPath.transform(m, mask)

            val badge = ShiftedBitmapDrawable(badgeBitmap, margin, margin)
            val foreground = ShiftedBitmapDrawable(previewBitmap,
                margin - previewShiftX, margin - previewShiftY)

            return FolderAdaptiveIcon(ColorDrawable(bg.bgColor), foreground, badge, mask)
        }
    }
}
