
package com.android.launcher3.util

/**
 * Base class which represents an area on the grid.
 */
open class CellAndSpan() {

    /**
     * Indicates the X position of the associated cell.
     */
    @JvmField
    var cellX = -1

    /**
     * Indicates the Y position of the associated cell.
     */
    @JvmField
    var cellY = -1

    /**
     * Indicates the X cell span.
     */
    @JvmField
    var spanX = 1

    /**
     * Indicates the Y cell span.
     */
    @JvmField
    var spanY = 1

    constructor(cellX: Int, cellY: Int, spanX: Int, spanY: Int) : this() {
        this.cellX = cellX
        this.cellY = cellY
        this.spanX = spanX
        this.spanY = spanY
    }

    open fun copyFrom(copy: CellAndSpan) {
        cellX = copy.cellX
        cellY = copy.cellY
        spanX = copy.spanX
        spanY = copy.spanY
    }

    override fun toString(): String {
        return "($cellX, $cellY: $spanX, $spanY)"
    }
}
