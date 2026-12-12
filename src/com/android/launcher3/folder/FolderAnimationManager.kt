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
package com.android.launcher3.folder

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.TimeInterpolator
import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.util.Property
import android.view.View
import android.view.animation.AnimationUtils
import androidx.core.graphics.ColorUtils
import com.android.launcher3.BubbleTextView
import com.android.launcher3.CellLayout
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAnimUtils
import com.android.launcher3.R
import com.android.launcher3.ResourceUtils
import com.android.launcher3.Utilities
import com.android.launcher3.anim.PropertyResetListener
import com.android.launcher3.folder.ClippedFolderIconLayoutRule.Companion.MAX_NUM_ITEMS_IN_PREVIEW
import com.android.launcher3.graphics.IconShape
import com.android.launcher3.icons.GraphicsUtils
import com.android.launcher3.util.Themes
import com.android.launcher3.views.BaseDragLayer

/**
 * Manages the opening and closing animations for a [Folder].
 *
 * All of the animations are done in the Folder.
 * ie. When the user taps on the FolderIcon, we immediately hide the FolderIcon and show the Folder
 * in its place before starting the animation.
 */
class FolderAnimationManager(folder: Folder, private val mIsOpening: Boolean) {

    private val mFolder: Folder = folder
    private val mContent: FolderPagedView = folder.mContent
    private val mFolderBackground: GradientDrawable = mFolder.background as GradientDrawable

    private val mFolderIcon: FolderIcon = folder.mFolderIcon!!
    private val mPreviewBackground: PreviewBackground = mFolderIcon.mBackground

    private val mContext: Context = folder.context
    private val mLauncher: Launcher = folder.mLauncher

    private val mDuration: Int
    private val mDelay: Int

    private val mFolderInterpolator: TimeInterpolator
    private val mLargeFolderPreviewItemOpenInterpolator: TimeInterpolator
    private val mLargeFolderPreviewItemCloseInterpolator: TimeInterpolator

    private val mTmpParams = PreviewItemDrawingParams(0f, 0f, 0f, 0f)
    private val mPreviewVerifier: FolderGridOrganizer =
        FolderGridOrganizer(mLauncher.deviceProfile.inv)

    init {
        val res = mContent.resources
        mDuration = res.getInteger(R.integer.config_materialFolderExpandDuration)
        mDelay = res.getInteger(R.integer.config_folderDelay)

        mFolderInterpolator = AnimationUtils.loadInterpolator(
            mContext, R.interpolator.folder_interpolator
        )
        mLargeFolderPreviewItemOpenInterpolator = AnimationUtils.loadInterpolator(
            mContext, R.interpolator.large_folder_preview_item_open_interpolator
        )
        mLargeFolderPreviewItemCloseInterpolator = AnimationUtils.loadInterpolator(
            mContext, R.interpolator.large_folder_preview_item_close_interpolator
        )
    }

    /**
     * Prepares the Folder for animating between open / closed states.
     */
    fun getAnimator(): AnimatorSet {
        val lp = mFolder.layoutParams as BaseDragLayer.LayoutParams
        val rule = mFolderIcon.layoutRule
        val itemsInPreview = getPreviewIconsOnPage(0)

        // Match position of the FolderIcon
        val folderIconPos = Rect()
        val scaleRelativeToDragLayer = mLauncher.dragLayer
            .getDescendantRectRelativeToSelf(mFolderIcon, folderIconPos)
        val scaledRadius = mPreviewBackground.scaledRadius
        val initialSize = (scaledRadius * 2) * scaleRelativeToDragLayer

        // Match size/scale of icons in the preview
        val previewScale = rule.scaleForItem(itemsInPreview.size)
        val previewSize = rule.iconSize * previewScale
        val initialScale = (previewSize / itemsInPreview[0].iconSize
                * scaleRelativeToDragLayer)
        val finalScale = 1f
        val scale = if (mIsOpening) initialScale else finalScale
        mFolder.pivotX = 0f
        mFolder.pivotY = 0f

        // Scale the contents of the folder.
        mFolder.mContent.scaleX = scale
        mFolder.mContent.scaleY = scale
        mFolder.mContent.pivotX = 0f
        mFolder.mContent.pivotY = 0f
        mFolder.mFooter.scaleX = scale
        mFolder.mFooter.scaleY = scale
        mFolder.mFooter.pivotX = 0f
        mFolder.mFooter.pivotY = 0f

        // We want to create a small X offset for the preview items, so that they follow their
        // expected path to their final locations. ie. an icon should not move right, if it's final
        // location is to its left. This value is arbitrarily defined.
        var previewItemOffsetX = (previewSize / 2).toInt()
        if (Utilities.isRtl(mContext.resources)) {
            previewItemOffsetX = (lp.width * initialScale - initialSize - previewItemOffsetX).toInt()
        }

        val paddingOffsetX = (mContent.paddingLeft * initialScale).toInt()
        val paddingOffsetY = (mContent.paddingTop * initialScale).toInt()

        val initialX = (folderIconPos.left + mFolder.paddingLeft
                + mPreviewBackground.offsetX - paddingOffsetX - previewItemOffsetX)
        val initialY = (folderIconPos.top + mFolder.paddingTop
                + mPreviewBackground.offsetY - paddingOffsetY)
        val xDistance = (initialX - lp.x).toFloat()
        val yDistance = (initialY - lp.y).toFloat()

        // Set up the Folder background.
        val finalColor = ColorUtils.setAlphaComponent(
            Themes.getAttrColor(mContext, R.attr.folderFillColor), 255
        )
        val initialColor = GraphicsUtils.setColorAlphaBound(
            finalColor, mPreviewBackground.backgroundAlpha
        )
        mFolderBackground.mutate()
        mFolderBackground.setColor(if (mIsOpening) initialColor else finalColor)

        // Set up the reveal animation that clips the Folder.
        val totalOffsetX = paddingOffsetX + previewItemOffsetX
        val startRect = Rect(
            totalOffsetX,
            paddingOffsetY,
            Math.round(totalOffsetX + initialSize),
            Math.round(paddingOffsetY + initialSize)
        )
        val endRect = Rect(0, 0, lp.width, lp.height)
        val finalRadius =
            ResourceUtils.pxFromDp(2f, mContext.resources.displayMetrics).toFloat()

        // Create the animators.
        val a = AnimatorSet()

        // Initialize the Folder items' text.
        val colorResetListener = PropertyResetListener(BubbleTextView.TEXT_ALPHA_PROPERTY, 1f)
        for (icon in mFolder.getItemsOnPage(mFolder.mContent.currentPage)) {
            if (mIsOpening) {
                icon.setTextVisibility(false)
            }
            val anim = icon.createTextAlphaAnimator(mIsOpening)
            anim.addListener(colorResetListener)
            play(a, anim)
        }

        play(a, getAnimator(mFolder, View.TRANSLATION_X, xDistance, 0f))
        play(a, getAnimator(mFolder, View.TRANSLATION_Y, yDistance, 0f))
        play(a, getAnimator(mFolder.mContent, LauncherAnimUtils.SCALE_PROPERTY, initialScale, finalScale))
        play(a, getAnimator(mFolder.mFooter, LauncherAnimUtils.SCALE_PROPERTY, initialScale, finalScale))
        play(a, getAnimator(mFolderBackground, "color", initialColor, finalColor))
        play(a, mFolderIcon.mFolderName.createTextAlphaAnimator(!mIsOpening))
        play(
            a, IconShape.getShape().createRevealAnimator(
                mFolder, startRect, endRect, finalRadius, !mIsOpening
            )
        )
        // Fade in the folder name, as the text can overlap the icons when grid size is small.
        mFolder.mFolderName.alpha = if (mIsOpening) 0f else 1f
        play(
            a, getAnimator(mFolder.mFolderName, View.ALPHA, 0f, 1f),
            (if (mIsOpening) FOLDER_NAME_ALPHA_DURATION else 0).toLong(),
            if (mIsOpening) mDuration - FOLDER_NAME_ALPHA_DURATION else FOLDER_NAME_ALPHA_DURATION
        )

        // Translate the footer so that it tracks the bottom of the content.
        val normalHeight = mFolder.contentAreaHeight.toFloat()
        val scaledHeight = normalHeight * initialScale
        val diff = normalHeight - scaledHeight
        play(a, getAnimator(mFolder.mFooter, View.TRANSLATION_Y, -diff, 0f))

        // Animate the elevation midway so that the shadow is not noticeable in the background.
        val midDuration = mDuration / 2
        val z = getAnimator(mFolder, View.TRANSLATION_Z, -mFolder.elevation, 0f)
        play(a, z, (if (mIsOpening) midDuration else 0).toLong(), midDuration)

        // Store clip variables
        val cellLayout: CellLayout = mContent.currentCellLayout!!
        val folderClipChildren = mFolder.clipChildren
        val folderClipToPadding = mFolder.clipToPadding
        val contentClipChildren = mContent.clipChildren
        val contentClipToPadding = mContent.clipToPadding
        val cellLayoutClipChildren = cellLayout.clipChildren
        val cellLayoutClipPadding = cellLayout.clipToPadding

        mFolder.clipChildren = false
        mFolder.clipToPadding = false
        mContent.clipChildren = false
        mContent.clipToPadding = false
        cellLayout.clipChildren = false
        cellLayout.clipToPadding = false

        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                super.onAnimationEnd(animation)
                mFolder.translationX = 0.0f
                mFolder.translationY = 0.0f
                mFolder.translationZ = 0.0f
                mFolder.mContent.scaleX = 1f
                mFolder.mContent.scaleY = 1f
                mFolder.mFooter.scaleX = 1f
                mFolder.mFooter.scaleY = 1f
                mFolder.mFooter.translationX = 0f
                mFolder.mFolderName.alpha = 1f

                mFolder.clipChildren = folderClipChildren
                mFolder.clipToPadding = folderClipToPadding
                mContent.clipChildren = contentClipChildren
                mContent.clipToPadding = contentClipToPadding
                cellLayout.clipChildren = cellLayoutClipChildren
                cellLayout.clipToPadding = cellLayoutClipPadding
            }
        })

        // We set the interpolator on all current child animators here, because the preview item
        // animators may use a different interpolator.
        for (animator in a.childAnimations) {
            animator.interpolator = mFolderInterpolator
        }

        val radiusDiff = scaledRadius - mPreviewBackground.radius
        addPreviewItemAnimators(
            a, initialScale / scaleRelativeToDragLayer,
            // Background can have a scaled radius in drag and drop mode, so we need to add the
            // difference to keep the preview items centered.
            previewItemOffsetX + radiusDiff, radiusDiff
        )
        return a
    }

    /**
     * Returns the list of "preview items" on {@param page}.
     */
    private fun getPreviewIconsOnPage(page: Int): List<BubbleTextView> {
        return mPreviewVerifier.setFolderInfo(mFolder.mInfo)
            .previewItemsForPage(page, mFolder.iconsInReadingOrder)
    }

    /**
     * Animate the items on the current page.
     */
    private fun addPreviewItemAnimators(
        animatorSet: AnimatorSet, folderScale: Float,
        previewItemOffsetX: Int, previewItemOffsetY: Int
    ) {
        val rule = mFolderIcon.layoutRule
        val isOnFirstPage = mFolder.mContent.currentPage == 0
        val itemsInPreview = getPreviewIconsOnPage(
            if (isOnFirstPage) 0 else mFolder.mContent.currentPage
        )
        val numItemsInPreview = itemsInPreview.size
        val numItemsInFirstPagePreview =
            if (isOnFirstPage) numItemsInPreview else MAX_NUM_ITEMS_IN_PREVIEW

        val previewItemInterpolator = getPreviewItemInterpolator()

        val cwc = mContent.getPageAt(0)!!.shortcutsAndWidgets
        for (i in 0 until numItemsInPreview) {
            val btv = itemsInPreview[i]
            val btvLp = btv.layoutParams as CellLayout.LayoutParams

            // Calculate the final values in the LayoutParams.
            btvLp.isLockedToGrid = true
            cwc.setupLp(btv)

            // Match scale of icons in the preview of the items on the first page.
            val previewScale = rule.scaleForItem(numItemsInFirstPagePreview)
            val previewSize = rule.iconSize * previewScale
            val iconScale = previewSize / itemsInPreview[i].iconSize

            val initialScale = iconScale / folderScale
            val finalScale = 1f
            val scale = if (mIsOpening) initialScale else finalScale
            btv.scaleX = scale
            btv.scaleY = scale

            // Match positions of the icons in the folder with their positions in the preview
            rule.computePreviewItemDrawingParams(i, numItemsInFirstPagePreview, mTmpParams)
            // The PreviewLayoutRule assumes that the icon size takes up the entire width so we
            // offset by the actual size.
            val iconOffsetX = ((btvLp.width - btv.iconSize) * iconScale).toInt() / 2

            val previewPosX =
                ((mTmpParams.transX - iconOffsetX + previewItemOffsetX) / folderScale).toInt()
            val previewPosY = ((mTmpParams.transY + previewItemOffsetY) / folderScale).toInt()

            val xDistance = (previewPosX - btvLp.x).toFloat()
            val yDistance = (previewPosY - btvLp.y).toFloat()

            val translationX = getAnimator(btv, View.TRANSLATION_X, xDistance, 0f)
            translationX.interpolator = previewItemInterpolator
            play(animatorSet, translationX)

            val translationY = getAnimator(btv, View.TRANSLATION_Y, yDistance, 0f)
            translationY.interpolator = previewItemInterpolator
            play(animatorSet, translationY)

            val scaleAnimator =
                getAnimator(btv, LauncherAnimUtils.SCALE_PROPERTY, initialScale, finalScale)
            scaleAnimator.interpolator = previewItemInterpolator
            play(animatorSet, scaleAnimator)

            if (mFolder.itemCount > MAX_NUM_ITEMS_IN_PREVIEW) {
                // These delays allows the preview items to move as part of the Folder's motion,
                // and its only necessary for large folders because of differing interpolators.
                val delay = if (mIsOpening) mDelay else mDelay * 2
                if (mIsOpening) {
                    translationX.startDelay = delay.toLong()
                    translationY.startDelay = delay.toLong()
                    scaleAnimator.startDelay = delay.toLong()
                }
                translationX.duration = translationX.duration - delay
                translationY.duration = translationY.duration - delay
                scaleAnimator.duration = scaleAnimator.duration - delay
            }

            animatorSet.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationStart(animation: Animator) {
                    super.onAnimationStart(animation)
                    // Necessary to initialize values here because of the start delay.
                    if (mIsOpening) {
                        btv.translationX = xDistance
                        btv.translationY = yDistance
                        btv.scaleX = initialScale
                        btv.scaleY = initialScale
                    }
                }

                override fun onAnimationEnd(animation: Animator) {
                    super.onAnimationEnd(animation)
                    btv.translationX = 0.0f
                    btv.translationY = 0.0f
                    btv.scaleX = 1f
                    btv.scaleY = 1f
                }
            })
        }
    }

    private fun play(set: AnimatorSet, a: Animator) {
        play(set, a, a.startDelay, mDuration)
    }

    private fun play(set: AnimatorSet, a: Animator, startDelay: Long, duration: Int) {
        a.startDelay = startDelay
        a.duration = duration.toLong()
        set.play(a)
    }

    private fun getPreviewItemInterpolator(): TimeInterpolator {
        if (mFolder.itemCount > MAX_NUM_ITEMS_IN_PREVIEW) {
            // With larger folders, we want the preview items to reach their final positions faster
            // (when opening) and later (when closing) so that they appear aligned with the rest of
            // the folder items when they are both visible.
            return if (mIsOpening)
                mLargeFolderPreviewItemOpenInterpolator
            else
                mLargeFolderPreviewItemCloseInterpolator
        }
        return mFolderInterpolator
    }

    private fun getAnimator(view: View, property: Property<View, Float>, v1: Float, v2: Float): Animator {
        return if (mIsOpening)
            ObjectAnimator.ofFloat(view, property, v1, v2)
        else
            ObjectAnimator.ofFloat(view, property, v2, v1)
    }

    private fun getAnimator(drawable: GradientDrawable, property: String, v1: Int, v2: Int): Animator {
        return if (mIsOpening)
            ObjectAnimator.ofArgb(drawable, property, v1, v2)
        else
            ObjectAnimator.ofArgb(drawable, property, v2, v1)
    }

    companion object {
        private const val FOLDER_NAME_ALPHA_DURATION = 32
    }
}
