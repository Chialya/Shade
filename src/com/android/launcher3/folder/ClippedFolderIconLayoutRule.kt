package com.android.launcher3.folder

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

class ClippedFolderIconLayoutRule {

    private val mTmpPoint = FloatArray(2)

    private var mAvailableSpace = 0f
    private var mRadius = 0f
    var iconSize = 0f
        private set
    private var mIsRtl = false
    private var mBaselineIconScale = 0f

    fun init(availableSpace: Int, intrinsicIconSize: Float, rtl: Boolean) {
        mAvailableSpace = availableSpace.toFloat()
        mRadius = ITEM_RADIUS_SCALE_FACTOR * availableSpace / 2f
        iconSize = intrinsicIconSize
        mIsRtl = rtl
        mBaselineIconScale = availableSpace / (intrinsicIconSize * 1f)
    }

    fun computePreviewItemDrawingParams(index: Int, curNumItems: Int,
            params: PreviewItemDrawingParams?): PreviewItemDrawingParams {
        val totalScale = scaleForItem(curNumItems)
        val overlayAlpha = 0f

        if (index == EXIT_INDEX) {
            // 0 1 * <-- Exit position (row 0, col 2)
            // 2 3
            getGridPosition(0, 2, mTmpPoint)
        } else if (index == ENTER_INDEX) {
            // 0 1
            // 2 3 * <-- Enter position (row 1, col 2)
            getGridPosition(1, 2, mTmpPoint)
        } else if (index >= MAX_NUM_ITEMS_IN_PREVIEW) {
            // Items beyond those displayed in the preview are animated to the center
            mTmpPoint[0] = mAvailableSpace / 2 - (iconSize * totalScale) / 2
            mTmpPoint[1] = mTmpPoint[0]
        } else {
            getPosition(index, curNumItems, mTmpPoint)
        }

        val transX = mTmpPoint[0]
        val transY = mTmpPoint[1]

        return if (params == null) {
            PreviewItemDrawingParams(transX, transY, totalScale, overlayAlpha)
        } else {
            params.update(transX, transY, totalScale)
            params.overlayAlpha = overlayAlpha
            params
        }
    }

    /**
     * Builds a grid based on the positioning of the items when there are
     * [MAX_NUM_ITEMS_IN_PREVIEW] in the preview.
     *
     * Positions in the grid: 0 1  // 0 is row 0, col 1
     *                        2 3  // 3 is row 1, col 1
     */
    private fun getGridPosition(row: Int, col: Int, result: FloatArray) {
        // We use position 0 and 3 to calculate the x and y distances between items.
        getPosition(0, 4, result)
        val left = result[0]
        val top = result[1]

        getPosition(3, 4, result)
        val dx = result[0] - left
        val dy = result[1] - top

        result[0] = left + (col * dx)
        result[1] = top + (row * dy)
    }

    private fun getPosition(index: Int, curNumItems: Int, result: FloatArray) {
        var idx = index
        // The case of two items is homomorphic to the case of one.
        val numItems = max(curNumItems, 2)

        // We model the preview as a circle of items starting in the appropriate piece of the
        // upper left quadrant (to achieve horizontal and vertical symmetry).
        var theta0 = if (mIsRtl) 0.0 else Math.PI

        // In RTL we go counterclockwise
        val direction = if (mIsRtl) 1 else -1

        var thetaShift = 0.0
        if (numItems == 3) {
            thetaShift = Math.PI / 6
        } else if (numItems == 4) {
            thetaShift = Math.PI / 4
        }
        theta0 += direction * thetaShift

        // We want the items to appear in reading order. For the case of 1, 2 and 3 items, this
        // is natural for the circular model. With 4 items, however, we need to swap the 3rd and
        // 4th indices to achieve reading order.
        if (numItems == 4 && idx == 3) {
            idx = 2
        } else if (numItems == 4 && idx == 2) {
            idx = 3
        }

        // We bump the radius up between 0 and MAX_RADIUS_DILATION % as the number of items
        // increase
        val radius = mRadius * (1 + MAX_RADIUS_DILATION * (numItems -
                MIN_NUM_ITEMS_IN_PREVIEW) / (MAX_NUM_ITEMS_IN_PREVIEW - MIN_NUM_ITEMS_IN_PREVIEW))
        val theta = theta0 + idx * (2 * Math.PI / numItems) * direction

        val halfIconSize = (iconSize * scaleForItem(numItems)) / 2

        // Map the location along the circle, and offset the coordinates to represent the center
        // of the icon, and to be based from the top / left of the preview area. The y component
        // is inverted to match the coordinate system.
        result[0] = mAvailableSpace / 2 + (radius * cos(theta) / 2).toFloat() - halfIconSize
        result[1] = mAvailableSpace / 2 + (-radius * sin(theta) / 2).toFloat() - halfIconSize
    }

    fun scaleForItem(numItems: Int): Float {
        // Scale is determined by the number of items in the preview.
        val scale = if (numItems <= 2) {
            MAX_SCALE
        } else if (numItems == 3) {
            (MAX_SCALE + MIN_SCALE) / 2
        } else {
            MIN_SCALE
        }
        return scale * mBaselineIconScale
    }

    companion object {
        const val MAX_NUM_ITEMS_IN_PREVIEW = 4
        private const val MIN_NUM_ITEMS_IN_PREVIEW = 2

        private const val MIN_SCALE = 0.48f
        private const val MAX_SCALE = 0.58f
        private const val MAX_RADIUS_DILATION = 0.15f
        private const val ITEM_RADIUS_SCALE_FACTOR = 1.33f

        const val EXIT_INDEX = -2
        const val ENTER_INDEX = -3
    }
}
