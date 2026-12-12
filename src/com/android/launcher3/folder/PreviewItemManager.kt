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
import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.FloatProperty
import android.view.View
import android.widget.TextView
import com.android.launcher3.Launcher
import com.android.launcher3.Utilities
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.folder.ClippedFolderIconLayoutRule.Companion.ENTER_INDEX
import com.android.launcher3.folder.ClippedFolderIconLayoutRule.Companion.EXIT_INDEX
import com.android.launcher3.folder.ClippedFolderIconLayoutRule.Companion.MAX_NUM_ITEMS_IN_PREVIEW
import com.android.launcher3.folder.FolderIcon.Companion.DROP_IN_ANIMATION_DURATION
import com.android.launcher3.graphics.DrawableFactory
import java.util.function.Predicate

/**
 * Manages the drawing and animations of [PreviewItemDrawingParams] for a [FolderIcon].
 */
open class PreviewItemManager(icon: FolderIcon) {

    private val mContext: Context = icon.context
    private val mIcon: FolderIcon = icon
    private val mDrawableFactory: DrawableFactory = DrawableFactory.INSTANCE.get(mContext)
    private val mIconSize: Int =
        Launcher.getLauncher(mContext).deviceProfile.folderChildIconSizePx

    // These variables are all associated with the drawing of the preview; they are stored
    // as member variables for shared usage and to avoid computation on each frame
    var intrinsicIconSize = -1f
        private set
    private var mTotalWidth = -1
    private var mPrevTopPadding = -1
    private var mReferenceDrawable: Drawable? = null

    // These hold the first page preview items
    private val mFirstPageParams = ArrayList<PreviewItemDrawingParams>()
    // These hold the current page preview items. It is empty if the current page is the first page.
    private val mCurrentPageParams = ArrayList<PreviewItemDrawingParams>()

    private var mCurrentPageItemsTransX = 0f
    private var mShouldSlideInFirstPage = false

    /**
     * @param reverse If true, animates the final item in the preview to be full size. If false,
     *                animates the first item to its position in the preview.
     */
    fun createFirstItemAnimation(
        reverse: Boolean, onCompleteRunnable: Runnable?
    ): FolderPreviewItemAnim {
        return if (reverse)
            FolderPreviewItemAnim(
                this, mFirstPageParams[0], 0, 2, -1, -1,
                FINAL_ITEM_ANIMATION_DURATION, onCompleteRunnable
            )
        else
            FolderPreviewItemAnim(
                this, mFirstPageParams[0], -1, -1, 0, 2,
                INITIAL_ITEM_ANIMATION_DURATION, onCompleteRunnable
            )
    }

    fun prepareCreateAnimation(destView: View): Drawable {
        val animateDrawable = (destView as TextView).compoundDrawables[1]
        computePreviewDrawingParams(animateDrawable.intrinsicWidth, destView.measuredWidth)
        mReferenceDrawable = animateDrawable
        return animateDrawable
    }

    fun recomputePreviewDrawingParams() {
        val ref = mReferenceDrawable
        if (ref != null) {
            computePreviewDrawingParams(ref.intrinsicWidth, mIcon.measuredWidth)
        }
    }

    private fun computePreviewDrawingParams(drawableSize: Int, totalSize: Int) {
        if (intrinsicIconSize != drawableSize.toFloat() || mTotalWidth != totalSize ||
            mPrevTopPadding != mIcon.paddingTop) {
            intrinsicIconSize = drawableSize.toFloat()
            mTotalWidth = totalSize
            mPrevTopPadding = mIcon.paddingTop

            mIcon.mBackground.setup(
                mIcon.mLauncher, mIcon.mLauncher, mIcon, mTotalWidth,
                mIcon.paddingTop
            )
            mIcon.mPreviewLayoutRule.init(
                mIcon.mBackground.previewSize, intrinsicIconSize,
                Utilities.isRtl(mIcon.resources)
            )

            updatePreviewItems(false)
        }
    }

    fun computePreviewItemDrawingParams(
        index: Int, curNumItems: Int, params: PreviewItemDrawingParams?
    ): PreviewItemDrawingParams {
        // We use an index of -1 to represent an icon on the workspace for the destroy and
        // create animations
        if (index == -1) {
            return getFinalIconParams(params!!)
        }
        return mIcon.mPreviewLayoutRule.computePreviewItemDrawingParams(index, curNumItems, params)
    }

    private fun getFinalIconParams(params: PreviewItemDrawingParams): PreviewItemDrawingParams {
        val iconSize = mIcon.mLauncher.deviceProfile.iconSizePx.toFloat()

        val scale = iconSize / mReferenceDrawable!!.intrinsicWidth
        val trans = (mIcon.mBackground.previewSize - iconSize) / 2

        params.update(trans, trans, scale)
        return params
    }

    fun drawParams(canvas: Canvas, params: ArrayList<PreviewItemDrawingParams>, transX: Float) {
        canvas.translate(transX, 0f)
        // The first item should be drawn last (ie. on top of later items)
        for (i in params.size - 1 downTo 0) {
            val p = params[i]
            if (!p.hidden) {
                drawPreviewItem(canvas, p)
            }
        }
        canvas.translate(-transX, 0f)
    }

    fun draw(canvas: Canvas) {
        // The items are drawn in coordinates relative to the preview offset
        val bg = mIcon.folderBackground
        canvas.translate(bg.basePreviewOffsetX.toFloat(), bg.basePreviewOffsetY.toFloat())

        var firstPageItemsTransX = 0f
        if (mShouldSlideInFirstPage) {
            drawParams(canvas, mCurrentPageParams, mCurrentPageItemsTransX)

            firstPageItemsTransX = -ITEM_SLIDE_IN_OUT_DISTANCE_PX + mCurrentPageItemsTransX
        }

        drawParams(canvas, mFirstPageParams, firstPageItemsTransX)
        canvas.translate(-bg.basePreviewOffsetX.toFloat(), -bg.basePreviewOffsetY.toFloat())
    }

    fun onParamsChanged() {
        mIcon.invalidate()
    }

    private fun drawPreviewItem(canvas: Canvas, params: PreviewItemDrawingParams) {
        canvas.save()
        canvas.translate(params.transX, params.transY)
        canvas.scale(params.scale, params.scale)
        val d = params.drawable

        if (d != null) {
            val bounds = d.bounds
            canvas.save()
            canvas.translate(-bounds.left.toFloat(), -bounds.top.toFloat())
            canvas.scale(intrinsicIconSize / bounds.width(), intrinsicIconSize / bounds.height())
            d.draw(canvas)
            canvas.restore()
        }
        canvas.restore()
    }

    fun hidePreviewItem(index: Int, hidden: Boolean) {
        // If there are more params than visible in the preview, they are used for enter/exit
        // animation purposes and they were added to the front of the list.
        // To index the params properly, we need to skip these params.
        val i = index + Math.max(mFirstPageParams.size - MAX_NUM_ITEMS_IN_PREVIEW, 0)

        val params = if (i < mFirstPageParams.size) mFirstPageParams[i] else null
        if (params != null) {
            params.hidden = hidden
        }
    }

    fun buildParamsForPage(
        page: Int, params: ArrayList<PreviewItemDrawingParams>, animate: Boolean
    ) {
        val items = mIcon.getPreviewItemsOnPage(page)
        val prevNumItems = params.size

        // We adjust the size of the list to match the number of items in the preview.
        while (items.size < params.size) {
            params.removeAt(params.size - 1)
        }
        while (items.size > params.size) {
            params.add(PreviewItemDrawingParams(0f, 0f, 0f, 0f))
        }

        val numItemsInFirstPagePreview = if (page == 0) items.size else MAX_NUM_ITEMS_IN_PREVIEW
        for (i in params.indices) {
            val p = params[i]
            setDrawable(p, items[i])

            if (!animate) {
                computePreviewItemDrawingParams(i, numItemsInFirstPagePreview, p)
                if (mReferenceDrawable == null) {
                    mReferenceDrawable = p.drawable
                }
            } else {
                val anim = FolderPreviewItemAnim(
                    this, p, i, prevNumItems, i,
                    numItemsInFirstPagePreview, DROP_IN_ANIMATION_DURATION, null
                )

                val oldAnim = p.anim
                if (oldAnim != null) {
                    if (oldAnim.hasEqualFinalState(anim)) {
                        // do nothing, let the current animation finish
                        continue
                    }
                    oldAnim.cancel()
                }
                p.anim = anim
                anim.start()
            }
        }
    }

    fun onFolderClose(currentPage: Int) {
        // If we are not closing on the first page, we animate the current page preview items
        // out, and animate the first page preview items in.
        mShouldSlideInFirstPage = currentPage != 0
        if (mShouldSlideInFirstPage) {
            mCurrentPageItemsTransX = 0f
            buildParamsForPage(currentPage, mCurrentPageParams, false)
            onParamsChanged()

            val slideAnimator = ObjectAnimator.ofFloat(
                this, CURRENT_PAGE_ITEMS_TRANS_X, 0f, ITEM_SLIDE_IN_OUT_DISTANCE_PX.toFloat()
            )
            slideAnimator.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    mCurrentPageParams.clear()
                }
            })
            slideAnimator.startDelay = SLIDE_IN_FIRST_PAGE_ANIMATION_DURATION_DELAY.toLong()
            slideAnimator.duration = SLIDE_IN_FIRST_PAGE_ANIMATION_DURATION.toLong()
            slideAnimator.start()
        }
    }

    fun updatePreviewItems(animate: Boolean) {
        buildParamsForPage(0, mFirstPageParams, animate)
    }

    fun updatePreviewItems(itemCheck: Predicate<WorkspaceItemInfo>) {
        var modified = false
        for (param in mFirstPageParams) {
            val item = param.item
            if (itemCheck.test(item!!)) {
                setDrawable(param, item)
                modified = true
            }
        }
        for (param in mCurrentPageParams) {
            val item = param.item
            if (itemCheck.test(item!!)) {
                setDrawable(param, item)
                modified = true
            }
        }
        if (modified) {
            mIcon.invalidate()
        }
    }

    fun verifyDrawable(who: Drawable): Boolean {
        for (i in mFirstPageParams.indices) {
            if (mFirstPageParams[i].drawable === who) {
                return true
            }
        }
        return false
    }

    /**
     * Handles the case where items in the preview are either:
     *  - Moving into the preview
     *  - Moving into a new position
     *  - Moving out of the preview
     *
     * @param oldItems The list of items in the old preview.
     * @param newItems The list of items in the new preview.
     * @param dropped The item that was dropped onto the FolderIcon.
     */
    fun onDrop(
        oldItems: List<WorkspaceItemInfo>, newItems: List<WorkspaceItemInfo>,
        dropped: WorkspaceItemInfo?
    ) {
        val numItems = newItems.size
        val params = mFirstPageParams
        buildParamsForPage(0, params, false)

        // New preview items for items that are moving in (except for the dropped item).
        val moveIn: MutableList<WorkspaceItemInfo> = ArrayList()
        for (newItem in newItems) {
            if (!oldItems.contains(newItem) && newItem != dropped) {
                moveIn.add(newItem)
            }
        }
        for (i in moveIn.indices) {
            val prevIndex = newItems.indexOf(moveIn[i])
            val p = params[prevIndex]
            computePreviewItemDrawingParams(prevIndex, numItems, p)
            updateTransitionParam(
                p, moveIn[i], ENTER_INDEX, newItems.indexOf(moveIn[i]), numItems
            )
        }

        // Items that are moving into new positions within the preview.
        for (newIndex in newItems.indices) {
            val oldIndex = oldItems.indexOf(newItems[newIndex])
            if (oldIndex >= 0 && newIndex != oldIndex) {
                val p = params[newIndex]
                updateTransitionParam(p, newItems[newIndex], oldIndex, newIndex, numItems)
            }
        }

        // Old preview items that need to be moved out.
        val moveOut: MutableList<WorkspaceItemInfo> = ArrayList(oldItems)
        moveOut.removeAll(newItems)
        for (i in moveOut.indices) {
            val item = moveOut[i]
            val oldIndex = oldItems.indexOf(item)
            val p = computePreviewItemDrawingParams(oldIndex, numItems, null)
            updateTransitionParam(p, item, oldIndex, EXIT_INDEX, numItems)
            params.add(0, p) // We want these items first so that they are on drawn last.
        }

        for (i in params.indices) {
            params[i].anim?.start()
        }
    }

    private fun updateTransitionParam(
        p: PreviewItemDrawingParams, item: WorkspaceItemInfo,
        prevIndex: Int, newIndex: Int, numItems: Int
    ) {
        setDrawable(p, item)

        val anim = FolderPreviewItemAnim(
            this, p, prevIndex, numItems,
            newIndex, numItems, DROP_IN_ANIMATION_DURATION, null
        )
        val oldAnim = p.anim
        if (oldAnim != null && !oldAnim.hasEqualFinalState(anim)) {
            oldAnim.cancel()
        }
        p.anim = anim
    }

    private fun setDrawable(p: PreviewItemDrawingParams, item: WorkspaceItemInfo) {
        val d: Drawable
        if (item.hasPromiseIconUi()) {
            val drawable = mDrawableFactory.newPendingIcon(mContext, item)
            drawable.level = item.installProgress
            d = drawable
        } else {
            d = mDrawableFactory.newIcon(mContext, item)
        }
        p.drawable = d
        d.setBounds(0, 0, mIconSize, mIconSize)
        p.item = item

        // Set the callback to FolderIcon as it is responsible to drawing the icon. The
        // callback will be released when the folder is opened.
        d.callback = mIcon
    }

    companion object {
        private val CURRENT_PAGE_ITEMS_TRANS_X: FloatProperty<PreviewItemManager> =
            object : FloatProperty<PreviewItemManager>("currentPageItemsTransX") {
                override fun setValue(manager: PreviewItemManager, v: Float) {
                    manager.mCurrentPageItemsTransX = v
                    manager.onParamsChanged()
                }

                override fun get(manager: PreviewItemManager): Float =
                    manager.mCurrentPageItemsTransX
            }

        const val INITIAL_ITEM_ANIMATION_DURATION = 350
        private const val FINAL_ITEM_ANIMATION_DURATION = 200

        private const val SLIDE_IN_FIRST_PAGE_ANIMATION_DURATION_DELAY = 100
        private const val SLIDE_IN_FIRST_PAGE_ANIMATION_DURATION = 300
        private const val ITEM_SLIDE_IN_OUT_DISTANCE_PX = 200
    }
}
