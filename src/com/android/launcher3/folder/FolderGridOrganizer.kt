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
package com.android.launcher3.folder

import android.graphics.Point
import com.android.launcher3.FolderInfo
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.ItemInfo
import com.android.launcher3.folder.ClippedFolderIconLayoutRule.Companion.MAX_NUM_ITEMS_IN_PREVIEW
import kotlin.math.max
import kotlin.math.min

/**
 * Utility class for managing item positions in a folder based on rank
 *
 * Note: must call [setFolderInfo] manually for verifier to work.
 */
class FolderGridOrganizer(profile: InvariantDeviceProfile) {

    private val mPoint = Point()
    private val mMaxCountX: Int = profile.numFolderColumns
    private val mMaxCountY: Int = profile.numFolderRows
    val maxItemsPerPage: Int = mMaxCountX * mMaxCountY

    private var mNumItemsInFolder = 0
    var countX = 0
        private set
    var countY = 0
        private set
    private var mDisplayingUpperLeftQuadrant = false

    /**
     * Updates the organizer with the provided folder info
     */
    fun setFolderInfo(info: FolderInfo): FolderGridOrganizer {
        return setContentSize(info.contents.size)
    }

    /**
     * Updates the organizer to reflect the content size
     */
    fun setContentSize(contentSize: Int): FolderGridOrganizer {
        if (contentSize != mNumItemsInFolder) {
            calculateGridSize(contentSize)

            mDisplayingUpperLeftQuadrant = contentSize > MAX_NUM_ITEMS_IN_PREVIEW
            mNumItemsInFolder = contentSize
        }
        return this
    }

    /**
     * Calculates the grid size such that {@param count} items can fit in the grid.
     * The grid size is calculated such that countY <= countX and countX = ceil(sqrt(count))
     * while maintaining the restrictions of [mMaxCountX] &amp; [mMaxCountY].
     */
    private fun calculateGridSize(count: Int) {
        var done: Boolean
        var gridCountX = countX
        var gridCountY = countY

        if (count >= maxItemsPerPage) {
            gridCountX = mMaxCountX
            gridCountY = mMaxCountY
            done = true
        } else {
            done = false
        }

        while (!done) {
            val oldCountX = gridCountX
            val oldCountY = gridCountY
            if (gridCountX * gridCountY < count) {
                // Current grid is too small, expand it
                if ((gridCountX <= gridCountY || gridCountY == mMaxCountY) &&
                    gridCountX < mMaxCountX) {
                    gridCountX++
                } else if (gridCountY < mMaxCountY) {
                    gridCountY++
                }
                if (gridCountY == 0) gridCountY++
            } else if ((gridCountY - 1) * gridCountX >= count && gridCountY >= gridCountX) {
                gridCountY = max(0, gridCountY - 1)
            } else if ((gridCountX - 1) * gridCountY >= count) {
                gridCountX = max(0, gridCountX - 1)
            }
            done = gridCountX == oldCountX && gridCountY == oldCountY
        }

        countX = gridCountX
        countY = gridCountY
    }

    /**
     * Updates the item's cellX, cellY and rank corresponding to the provided rank.
     * @return true if there was any change
     */
    fun updateRankAndPos(item: ItemInfo, rank: Int): Boolean {
        val pos = getPosForRank(rank)
        if (!pos.equals(item.cellX, item.cellY) || rank != item.rank) {
            item.rank = rank
            item.cellX = pos.x
            item.cellY = pos.y
            return true
        }
        return false
    }

    /**
     * Returns the position of the item in the grid
     */
    fun getPosForRank(rank: Int): Point {
        val pagePos = rank % maxItemsPerPage
        mPoint.x = pagePos % countX
        mPoint.y = pagePos / countX
        return mPoint
    }

    /**
     * Returns the preview items for the provided pageNo using the full list of contents
     */
    @Suppress("UNCHECKED_CAST")
    fun <T, R : T> previewItemsForPage(page: Int, contents: List<T>): ArrayList<R> {
        val result = ArrayList<R>()
        val itemsPerPage = countX * countY
        val start = itemsPerPage * page
        val end = min(start + itemsPerPage, contents.size)

        var rank = 0
        for (i in start until end) {
            if (isItemInPreview(page, rank)) {
                result.add(contents[i] as R)
            }

            if (result.size == MAX_NUM_ITEMS_IN_PREVIEW) {
                break
            }
            rank++
        }
        return result
    }

    /**
     * Returns whether the item with rank is in the default Folder icon preview.
     */
    fun isItemInPreview(rank: Int): Boolean = isItemInPreview(0, rank)

    /**
     * @param page The page the item is on.
     * @param rank The rank of the item.
     * @return True iff the icon is in the 2x2 upper left quadrant of the Folder.
     */
    fun isItemInPreview(page: Int, rank: Int): Boolean {
        // First page items are laid out such that the first 4 items are always in the upper
        // left quadrant. For all other pages, we need to check the row and col.
        if (page > 0 || mDisplayingUpperLeftQuadrant) {
            val col = rank % countX
            val row = rank / countX
            return col < 2 && row < 2
        }
        return rank < MAX_NUM_ITEMS_IN_PREVIEW
    }
}
