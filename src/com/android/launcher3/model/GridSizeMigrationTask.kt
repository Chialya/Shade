package com.android.launcher3.model

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.graphics.Point
import android.util.Log
import android.util.SparseArray
import androidx.annotation.VisibleForTesting
import com.android.launcher3.ItemInfo
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherSettings
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.LauncherSettings.Settings
import com.android.launcher3.LauncherSettings.Settings.EXTRA_VALUE
import com.android.launcher3.Utilities
import com.android.launcher3.Utilities.getPointString
import com.android.launcher3.Utilities.parsePoint
import com.android.launcher3.Workspace
import com.android.launcher3.compat.AppWidgetManagerCompat
import com.android.launcher3.compat.PackageInstallerCompat
import com.android.launcher3.config.FeatureFlags
import com.android.launcher3.provider.LauncherDbUtils
import com.android.launcher3.provider.LauncherDbUtils.SQLiteTransaction
import com.android.launcher3.util.GridOccupancy
import com.android.launcher3.util.IntArray
import com.android.launcher3.util.IntSparseArrayMap
import java.util.Collections

/**
 * This class takes care of shrinking the workspace (by maximum of one row and one column), as a
 * result of restoring from a larger device or device density change.
 */
open class GridSizeMigrationTask private constructor(
    @JvmField protected val mContext: Context,
    @JvmField protected val mDb: SQLiteDatabase,
    private val mValidPackages: HashSet<String>,
    private val mSrcX: Int, private val mSrcY: Int,
    private val mTrgX: Int, private val mTrgY: Int,
    private val mShouldRemoveX: Boolean, private val mShouldRemoveY: Boolean,
    private val mSrcHotseatSize: Int,
    private val mDestHotseatSize: Int
) {

    @JvmField
    protected val mEntryToRemove = IntArray()
    @JvmField
    protected val mCarryOver = ArrayList<DbEntry>()

    private val mUpdateOperations = SparseArray<ContentValues>()

    protected constructor(
        context: Context, db: SQLiteDatabase,
        validPackages: HashSet<String>, sourceSize: Point, targetSize: Point
    ) : this(
        context, db, validPackages,
        sourceSize.x, sourceSize.y,
        targetSize.x, targetSize.y,
        targetSize.x < sourceSize.x, targetSize.y < sourceSize.y,
        // Non-used variables
        -1, -1
    )

    protected constructor(
        context: Context, db: SQLiteDatabase,
        validPackages: HashSet<String>, srcHotseatSize: Int, destHotseatSize: Int
    ) : this(
        context, db, validPackages,
        // Non-used variables
        -1, -1, -1, -1, false, false,
        srcHotseatSize, destHotseatSize
    )

    /**
     * Applied all the pending DB operations
     *
     * @return true if any DB operation was commited.
     */
    @Throws(Exception::class)
    private fun applyOperations(): Boolean {
        // Update items
        val updateCount = mUpdateOperations.size()
        for (i in 0 until updateCount) {
            mDb.update(
                Favorites.TABLE_NAME, mUpdateOperations.valueAt(i),
                "_id=" + mUpdateOperations.keyAt(i), null
            )
        }

        if (!mEntryToRemove.isEmpty()) {
            if (DEBUG) {
                Log.d(TAG, "Removing items: " + mEntryToRemove.toConcatString())
            }
            mDb.delete(
                Favorites.TABLE_NAME, Utilities.createDbSelectionQuery(
                    Favorites._ID, mEntryToRemove
                ), null
            )
        }

        return updateCount > 0 || !mEntryToRemove.isEmpty()
    }

    /**
     * To migrate hotseat, we load all the entries in order (LTR or RTL) and arrange them
     * in the order in the new hotseat while keeping an empty space for all-apps. If the number of
     * entries is more than what can fit in the new hotseat, we drop the entries with least weight.
     * For weight calculation {@see #WT_SHORTCUT}, {@see #WT_APPLICATION}
     * & {@see #WT_FOLDER_FACTOR}.
     *
     * @return true if any DB change was made
     */
    @Throws(Exception::class)
    protected fun migrateHotseat(): Boolean {
        val items = loadHotseatEntries()
        while (items.size > mDestHotseatSize) {
            // Pick the center item by default.
            var toRemove = items[items.size / 2]

            // Find the item with least weight.
            for (entry in items) {
                if (entry.weight < toRemove.weight) {
                    toRemove = entry
                }
            }

            mEntryToRemove.add(toRemove.id)
            items.remove(toRemove)
        }

        // Update screen IDS
        var newScreenId = 0
        for (entry in items) {
            if (entry.screenId != newScreenId) {
                entry.screenId = newScreenId

                // These values does not affect the item position, but we should set them
                // to something other than -1.
                entry.cellX = newScreenId
                entry.cellY = 0

                update(entry)
            }

            newScreenId++
        }

        return applyOperations()
    }

    /**
     * @return true if any DB change was made
     */
    @Throws(Exception::class)
    protected fun migrateWorkspace(): Boolean {
        val allScreens = getWorkspaceScreenIds(mDb)
        if (allScreens.isEmpty()) {
            throw Exception("Unable to get workspace screens")
        }

        for (i in 0 until allScreens.size()) {
            val screenId = allScreens.get(i)
            if (DEBUG) {
                Log.d(TAG, "Migrating $screenId")
            }
            migrateScreen(screenId)
        }

        if (mCarryOver.isNotEmpty()) {
            val itemMap = IntSparseArrayMap<DbEntry>()
            for (e in mCarryOver) {
                itemMap.put(e.id, e)
            }

            do {
                // Some items are still remaining. Try adding a few new screens.

                // At every iteration, make sure that at least one item is removed from
                // {@link #mCarryOver}, to prevent an infinite loop. If no item could be removed,
                // break the loop and abort migration by throwing an exception.
                val placement = OptimalPlacementSolution(
                    GridOccupancy(mTrgX, mTrgY), deepCopy(mCarryOver), 0, true
                )
                placement.find()
                if (placement.finalPlacedItems!!.size > 0) {
                    val newScreenId = LauncherSettings.Settings.call(
                        mContext.contentResolver,
                        LauncherSettings.Settings.METHOD_NEW_SCREEN_ID
                    )!!.getInt(EXTRA_VALUE)
                    for (item in placement.finalPlacedItems!!) {
                        if (!mCarryOver.remove(itemMap.get(item.id))) {
                            throw Exception("Unable to find matching items")
                        }
                        item.screenId = newScreenId
                        update(item)
                    }
                } else {
                    throw Exception("None of the items can be placed on an empty screen")
                }
            } while (mCarryOver.isNotEmpty())
        }
        return applyOperations()
    }

    /**
     * Migrate a particular screen id.
     * Strategy:
     * 1) For all possible combinations of row and column, pick the one which causes the least
     * data loss: {@link #tryRemove(int, int, int, ArrayList, float[])}
     * 2) Maintain a list of all lost items before this screen, and add any new item lost from
     * this screen to that list as well.
     * 3) If all those items from the above list can be placed on this screen, place them
     * (otherwise they are placed on a new screen).
     */
    protected fun migrateScreen(screenId: Int) {
        // If we are migrating the first screen, do not touch the first row.
        val startY = if (FeatureFlags.QSB_ON_FIRST_SCREEN && screenId == Workspace.FIRST_SCREEN_ID)
            1 else 0

        val items = loadWorkspaceEntries(screenId)

        var removedCol = Int.MAX_VALUE
        var removedRow = Int.MAX_VALUE

        // removeWt represents the cost function for loss of items during migration, and moveWt
        // represents the cost function for repositioning the items. moveWt is only considered if
        // removeWt is same for two different configurations.
        // Start with Float.MAX_VALUE (assuming full data) and pick the configuration with least
        // cost.
        var removeWt = Float.MAX_VALUE
        var moveWt = Float.MAX_VALUE
        val outLoss = FloatArray(2)
        var finalItems: ArrayList<DbEntry>? = null

        // Try removing all possible combinations
        for (x in 0 until mSrcX) {
            // Try removing the rows first from bottom. This keeps the workspace
            // nicely aligned with hotseat.
            for (y in mSrcY - 1 downTo startY) {
                // Use a deep copy when trying out a particular combination as it can change
                // the underlying object.
                val itemsOnScreen = tryRemove(x, y, startY, deepCopy(items), outLoss)

                if ((outLoss[0] < removeWt) || ((outLoss[0] == removeWt) && (outLoss[1] < moveWt))) {
                    removeWt = outLoss[0]
                    moveWt = outLoss[1]
                    removedCol = if (mShouldRemoveX) x else removedCol
                    removedRow = if (mShouldRemoveY) y else removedRow
                    finalItems = itemsOnScreen
                }

                // No need to loop over all rows, if a row removal is not needed.
                if (!mShouldRemoveY) {
                    break
                }
            }

            if (!mShouldRemoveX) {
                break
            }
        }

        if (DEBUG) {
            Log.d(
                TAG, String.format(
                    "Removing row %d, column %d on screen %d",
                    removedRow, removedCol, screenId
                )
            )
        }

        val itemMap = IntSparseArrayMap<DbEntry>()
        for (e in deepCopy(items)) {
            itemMap.put(e.id, e)
        }

        for (item in finalItems!!) {
            val org = itemMap.get(item.id)
            itemMap.remove(item.id)

            // Check if update is required
            if (!item.columnsSame(org)) {
                update(item)
            }
        }

        // The remaining items in {@link #itemMap} are those which didn't get placed.
        for (item in itemMap) {
            mCarryOver.add(item)
        }

        if (mCarryOver.isNotEmpty() && removeWt == 0f) {
            // No new items were removed in this step. Try placing all the items on this screen.
            val occupied = GridOccupancy(mTrgX, mTrgY)
            occupied.markCells(0, 0, mTrgX, startY, true)
            for (item in finalItems) {
                occupied.markCells(item, true)
            }

            val placement = OptimalPlacementSolution(
                occupied,
                deepCopy(mCarryOver), startY, true
            )
            placement.find()
            if (placement.lowestWeightLoss == 0f) {
                // All items got placed

                for (item in placement.finalPlacedItems!!) {
                    item.screenId = screenId
                    update(item)
                }

                mCarryOver.clear()
            }
        }
    }

    /**
     * Updates an item in the DB.
     */
    protected open fun update(item: DbEntry) {
        val values = ContentValues()
        item.addToContentValues(values)
        mUpdateOperations.put(item.id, values)
    }

    /**
     * Tries the remove the provided row and column.
     *
     * @param items all the items on the screen under operation
     * @param outLoss array of size 2. The first entry is filled with weight loss, and the second
     * with the overall item movement.
     */
    private fun tryRemove(
        col: Int, row: Int, startY: Int,
        items: ArrayList<DbEntry>, outLoss: FloatArray
    ): ArrayList<DbEntry> {
        val occupied = GridOccupancy(mTrgX, mTrgY)
        occupied.markCells(0, 0, mTrgX, startY, true)

        val col = if (mShouldRemoveX) col else Int.MAX_VALUE
        val row = if (mShouldRemoveY) row else Int.MAX_VALUE

        val finalItems = ArrayList<DbEntry>()
        val removedItems = ArrayList<DbEntry>()

        for (item in items) {
            if ((item.cellX <= col && (item.spanX + item.cellX) > col)
                || (item.cellY <= row && (item.spanY + item.cellY) > row)
            ) {
                removedItems.add(item)
                if (item.cellX >= col) item.cellX--
                if (item.cellY >= row) item.cellY--
            } else {
                if (item.cellX > col) item.cellX--
                if (item.cellY > row) item.cellY--
                finalItems.add(item)
                occupied.markCells(item, true)
            }
        }

        val placement = OptimalPlacementSolution(occupied, removedItems, startY)
        placement.find()
        finalItems.addAll(placement.finalPlacedItems!!)
        outLoss[0] = placement.lowestWeightLoss
        outLoss[1] = placement.lowestMoveCost
        return finalItems
    }

    private inner class OptimalPlacementSolution @JvmOverloads constructor(
        private val occupied: GridOccupancy,
        private val itemsToPlace: ArrayList<DbEntry>,
        // The first row in the grid from where the placement should start.
        private val startY: Int,
        // If set to true, item movement are not considered in move cost, leading to a more
        // linear placement.
        private val ignoreMove: Boolean = false
    ) {
        var lowestWeightLoss = Float.MAX_VALUE
        var lowestMoveCost = Float.MAX_VALUE
        var finalPlacedItems: ArrayList<DbEntry>? = null

        init {
            // Sort the items such that larger widgets appear first followed by 1x1 items
            Collections.sort(this.itemsToPlace)
        }

        fun find() {
            find(0, 0f, 0f, ArrayList())
        }

        /**
         * Recursively finds a placement for the provided items.
         *
         * @param index the position in {@link #itemsToPlace} to start looking at.
         * @param weightLoss total weight loss upto this point
         * @param moveCost total move cost upto this point
         * @param itemsPlaced all the items already placed upto this point
         */
        fun find(
            index: Int, weightLoss: Float, moveCost: Float,
            itemsPlaced: ArrayList<DbEntry>
        ) {
            var weightLoss = weightLoss
            if ((weightLoss >= lowestWeightLoss) ||
                ((weightLoss == lowestWeightLoss) && (moveCost >= lowestMoveCost))
            ) {
                // Abort, as we already have a better solution.
                return
            } else if (index >= itemsToPlace.size) {
                // End loop.
                lowestWeightLoss = weightLoss
                lowestMoveCost = moveCost

                // Keep a deep copy of current configuration as it can change during recursion.
                finalPlacedItems = deepCopy(itemsPlaced)
                return
            }

            val me = itemsToPlace[index]
            val myX = me.cellX
            val myY = me.cellY

            // List of items to pass over if this item was placed.
            val itemsIncludingMe = ArrayList<DbEntry>(itemsPlaced.size + 1)
            itemsIncludingMe.addAll(itemsPlaced)
            itemsIncludingMe.add(me)

            if (me.spanX > 1 || me.spanY > 1) {
                // If the current item is a widget (and it greater than 1x1), try to place it at
                // all possible positions. This is because a widget placed at one position can
                // affect the placement of a different widget.
                val myW = me.spanX
                val myH = me.spanY

                for (y in startY until mTrgY) {
                    for (x in 0 until mTrgX) {
                        var newMoveCost = moveCost
                        if (x != myX) {
                            me.cellX = x
                            newMoveCost++
                        }
                        if (y != myY) {
                            me.cellY = y
                            newMoveCost++
                        }
                        if (ignoreMove) {
                            newMoveCost = moveCost
                        }

                        if (occupied.isRegionVacant(x, y, myW, myH)) {
                            // place at this position and continue search.
                            occupied.markCells(me, true)
                            find(index + 1, weightLoss, newMoveCost, itemsIncludingMe)
                            occupied.markCells(me, false)
                        }

                        // Try resizing horizontally
                        if (myW > me.minSpanX && occupied.isRegionVacant(x, y, myW - 1, myH)) {
                            me.spanX--
                            occupied.markCells(me, true)
                            // 1 extra move cost
                            find(index + 1, weightLoss, newMoveCost + 1, itemsIncludingMe)
                            occupied.markCells(me, false)
                            me.spanX++
                        }

                        // Try resizing vertically
                        if (myH > me.minSpanY && occupied.isRegionVacant(x, y, myW, myH - 1)) {
                            me.spanY--
                            occupied.markCells(me, true)
                            // 1 extra move cost
                            find(index + 1, weightLoss, newMoveCost + 1, itemsIncludingMe)
                            occupied.markCells(me, false)
                            me.spanY++
                        }

                        // Try resizing horizontally & vertically
                        if (myH > me.minSpanY && myW > me.minSpanX &&
                            occupied.isRegionVacant(x, y, myW - 1, myH - 1)
                        ) {
                            me.spanX--
                            me.spanY--
                            occupied.markCells(me, true)
                            // 2 extra move cost
                            find(index + 1, weightLoss, newMoveCost + 2, itemsIncludingMe)
                            occupied.markCells(me, false)
                            me.spanX++
                            me.spanY++
                        }
                        me.cellX = myX
                        me.cellY = myY
                    }
                }

                // Finally also try a solution when this item is not included. Trying it in the end
                // causes it to get skipped in most cases due to higher weight loss, and prevents
                // unnecessary deep copies of various configurations.
                find(index + 1, weightLoss + me.weight, moveCost, itemsPlaced)
            } else {
                // Since this is a 1x1 item and all the following items are also 1x1, just place
                // it at 'the most appropriate position' and hope for the best.
                // The most appropriate position: one with lease straight line distance
                var newDistance = Int.MAX_VALUE
                var newX = Int.MAX_VALUE
                var newY = Int.MAX_VALUE

                for (y in startY until mTrgY) {
                    for (x in 0 until mTrgX) {
                        if (!occupied.cells[x][y]) {
                            val dist = if (ignoreMove) 0 else
                                ((me.cellX - x) * (me.cellX - x) + (me.cellY - y) * (me.cellY - y))
                            if (dist < newDistance) {
                                newX = x
                                newY = y
                                newDistance = dist
                            }
                        }
                    }
                }

                if (newX < mTrgX && newY < mTrgY) {
                    var newMoveCost = moveCost
                    if (newX != myX) {
                        me.cellX = newX
                        newMoveCost++
                    }
                    if (newY != myY) {
                        me.cellY = newY
                        newMoveCost++
                    }
                    if (ignoreMove) {
                        newMoveCost = moveCost
                    }
                    occupied.markCells(me, true)
                    find(index + 1, weightLoss, newMoveCost, itemsIncludingMe)
                    occupied.markCells(me, false)
                    me.cellX = myX
                    me.cellY = myY

                    // Try to find a solution without this item, only if
                    //  1) there was at least one space, i.e., we were able to place this item
                    //  2) if the next item has the same weight (all items are already sorted), as
                    //     if it has lower weight, that solution will automatically get discarded.
                    //  3) ignoreMove false otherwise, move cost is ignored and the weight will
                    //      anyway be same.
                    if (index + 1 < itemsToPlace.size
                        && itemsToPlace[index + 1].weight >= me.weight && !ignoreMove
                    ) {
                        find(index + 1, weightLoss + me.weight, moveCost, itemsPlaced)
                    }
                } else {
                    // No more space. Jump to the end.
                    for (i in index + 1 until itemsToPlace.size) {
                        weightLoss += itemsToPlace[i].weight
                    }
                    find(itemsToPlace.size, weightLoss + me.weight, moveCost, itemsPlaced)
                }
            }
        }
    }

    private fun loadHotseatEntries(): ArrayList<DbEntry> {
        val c = queryWorkspace(
            arrayOf(
                Favorites._ID,                  // 0
                Favorites.ITEM_TYPE,            // 1
                Favorites.INTENT,               // 2
                Favorites.SCREEN                // 3
            ),
            Favorites.CONTAINER + " = " + Favorites.CONTAINER_HOTSEAT
        )

        val indexId = c.getColumnIndexOrThrow(Favorites._ID)
        val indexItemType = c.getColumnIndexOrThrow(Favorites.ITEM_TYPE)
        val indexIntent = c.getColumnIndexOrThrow(Favorites.INTENT)
        val indexScreen = c.getColumnIndexOrThrow(Favorites.SCREEN)

        val entries = ArrayList<DbEntry>()
        while (c.moveToNext()) {
            val entry = DbEntry()
            entry.id = c.getInt(indexId)
            entry.itemType = c.getInt(indexItemType)
            entry.screenId = c.getInt(indexScreen)

            if (entry.screenId >= mSrcHotseatSize) {
                mEntryToRemove.add(entry.id)
                continue
            }

            try {
                // calculate weight
                when (entry.itemType) {
                    Favorites.ITEM_TYPE_SHORTCUT,
                    Favorites.ITEM_TYPE_DEEP_SHORTCUT,
                    Favorites.ITEM_TYPE_APPLICATION -> {
                        verifyIntent(c.getString(indexIntent))
                        entry.weight = if (entry.itemType == Favorites.ITEM_TYPE_APPLICATION)
                            WT_APPLICATION else WT_SHORTCUT
                    }
                    Favorites.ITEM_TYPE_FOLDER -> {
                        val total = getFolderItemsCount(entry.id)
                        if (total == 0) {
                            throw Exception("Folder is empty")
                        }
                        entry.weight = WT_FOLDER_FACTOR * total
                    }
                    else -> throw Exception("Invalid item type")
                }
            } catch (e: Exception) {
                if (DEBUG) {
                    Log.d(TAG, "Removing item " + entry.id, e)
                }
                mEntryToRemove.add(entry.id)
                continue
            }
            entries.add(entry)
        }
        c.close()
        return entries
    }

    /**
     * Loads entries for a particular screen id.
     */
    protected open fun loadWorkspaceEntries(screen: Int): ArrayList<DbEntry> {
        val c = queryWorkspace(
            arrayOf(
                Favorites._ID,                  // 0
                Favorites.ITEM_TYPE,            // 1
                Favorites.CELLX,                // 2
                Favorites.CELLY,                // 3
                Favorites.SPANX,                // 4
                Favorites.SPANY,                // 5
                Favorites.INTENT,               // 6
                Favorites.APPWIDGET_PROVIDER,   // 7
                Favorites.APPWIDGET_ID          // 8
            ),
            Favorites.CONTAINER + " = " + Favorites.CONTAINER_DESKTOP +
                    " AND " + Favorites.SCREEN + " = " + screen
        )

        val indexId = c.getColumnIndexOrThrow(Favorites._ID)
        val indexItemType = c.getColumnIndexOrThrow(Favorites.ITEM_TYPE)
        val indexCellX = c.getColumnIndexOrThrow(Favorites.CELLX)
        val indexCellY = c.getColumnIndexOrThrow(Favorites.CELLY)
        val indexSpanX = c.getColumnIndexOrThrow(Favorites.SPANX)
        val indexSpanY = c.getColumnIndexOrThrow(Favorites.SPANY)
        val indexIntent = c.getColumnIndexOrThrow(Favorites.INTENT)
        val indexAppWidgetProvider = c.getColumnIndexOrThrow(Favorites.APPWIDGET_PROVIDER)
        val indexAppWidgetId = c.getColumnIndexOrThrow(Favorites.APPWIDGET_ID)

        val entries = ArrayList<DbEntry>()
        while (c.moveToNext()) {
            val entry = DbEntry()
            entry.id = c.getInt(indexId)
            entry.itemType = c.getInt(indexItemType)
            entry.cellX = c.getInt(indexCellX)
            entry.cellY = c.getInt(indexCellY)
            entry.spanX = c.getInt(indexSpanX)
            entry.spanY = c.getInt(indexSpanY)
            entry.screenId = screen

            try {
                // calculate weight
                when (entry.itemType) {
                    Favorites.ITEM_TYPE_SHORTCUT,
                    Favorites.ITEM_TYPE_DEEP_SHORTCUT,
                    Favorites.ITEM_TYPE_APPLICATION -> {
                        verifyIntent(c.getString(indexIntent))
                        entry.weight = if (entry.itemType == Favorites.ITEM_TYPE_APPLICATION)
                            WT_APPLICATION else WT_SHORTCUT
                    }
                    Favorites.ITEM_TYPE_APPWIDGET -> {
                        val provider = c.getString(indexAppWidgetProvider)
                        val cn = ComponentName.unflattenFromString(provider)
                        verifyPackage(cn!!.packageName)
                        entry.weight = Math.max(
                            WT_WIDGET_MIN, WT_WIDGET_FACTOR * entry.spanX * entry.spanY
                        )

                        val widgetId = c.getInt(indexAppWidgetId)
                        val pInfo = AppWidgetManagerCompat.getInstance(mContext)
                            .getLauncherAppWidgetInfo(widgetId)
                        var spans: Point? = null
                        if (pInfo != null) {
                            spans = pInfo.minSpans
                        }
                        if (spans != null) {
                            entry.minSpanX = if (spans.x > 0) spans.x else entry.spanX
                            entry.minSpanY = if (spans.y > 0) spans.y else entry.spanY
                        } else {
                            // Assume that the widget be resized down to 2x2
                            entry.minSpanX = 2
                            entry.minSpanY = 2
                        }

                        if (entry.minSpanX > mTrgX || entry.minSpanY > mTrgY) {
                            throw Exception("Widget can't be resized down to fit the grid")
                        }
                    }
                    Favorites.ITEM_TYPE_FOLDER -> {
                        val total = getFolderItemsCount(entry.id)
                        if (total == 0) {
                            throw Exception("Folder is empty")
                        }
                        entry.weight = WT_FOLDER_FACTOR * total
                    }
                    else -> throw Exception("Invalid item type")
                }
            } catch (e: Exception) {
                if (DEBUG) {
                    Log.d(TAG, "Removing item " + entry.id, e)
                }
                mEntryToRemove.add(entry.id)
                continue
            }
            entries.add(entry)
        }
        c.close()
        return entries
    }

    /**
     * @return the number of valid items in the folder.
     */
    private fun getFolderItemsCount(folderId: Int): Int {
        val c = queryWorkspace(
            arrayOf(Favorites._ID, Favorites.INTENT),
            Favorites.CONTAINER + " = " + folderId
        )

        var total = 0
        while (c.moveToNext()) {
            try {
                verifyIntent(c.getString(1))
                total++
            } catch (e: Exception) {
                mEntryToRemove.add(c.getInt(0))
            }
        }
        c.close()
        return total
    }

    protected open fun queryWorkspace(columns: Array<String>, where: String): Cursor {
        return mDb.query(Favorites.TABLE_NAME, columns, where, null, null, null, null)
    }

    /**
     * Verifies if the intent should be restored.
     */
    @Throws(Exception::class)
    private fun verifyIntent(intentStr: String?) {
        val intent = Intent.parseUri(intentStr, 0)
        if (intent.component != null) {
            verifyPackage(intent.component!!.packageName)
        } else if (intent.getPackage() != null) {
            // Only verify package if the component was null.
            verifyPackage(intent.getPackage()!!)
        }
    }

    /**
     * Verifies if the package should be restored
     */
    @Throws(Exception::class)
    private fun verifyPackage(packageName: String) {
        if (!mValidPackages.contains(packageName)) {
            throw Exception("Package not available")
        }
    }

    class DbEntry : ItemInfo(), Comparable<DbEntry> {

        @JvmField
        var weight = 0f

        fun copy(): DbEntry {
            val entry = DbEntry()
            entry.copyFrom(this)
            entry.weight = weight
            entry.minSpanX = minSpanX
            entry.minSpanY = minSpanY
            return entry
        }

        /**
         * Comparator such that larger widgets come first,  followed by all 1x1 items
         * based on their weights.
         */
        override fun compareTo(other: DbEntry): Int {
            return if (itemType == Favorites.ITEM_TYPE_APPWIDGET) {
                if (other.itemType == Favorites.ITEM_TYPE_APPWIDGET) {
                    other.spanY * other.spanX - spanX * spanY
                } else {
                    -1
                }
            } else if (other.itemType == Favorites.ITEM_TYPE_APPWIDGET) {
                1
            } else {
                // Place higher weight before lower weight.
                java.lang.Float.compare(other.weight, weight)
            }
        }

        fun columnsSame(org: DbEntry): Boolean {
            return org.cellX == cellX && org.cellY == cellY && org.spanX == spanX &&
                    org.spanY == spanY && org.screenId == screenId
        }

        fun addToContentValues(values: ContentValues) {
            values.put(Favorites.SCREEN, screenId)
            values.put(Favorites.CELLX, cellX)
            values.put(Favorites.CELLY, cellY)
            values.put(Favorites.SPANX, spanX)
            values.put(Favorites.SPANY, spanY)
        }
    }

    /**
     * Task to run grid migration in multiple steps when the size difference is more than 1.
     */
    open class MultiStepMigrationTask(
        private val mValidPackages: HashSet<String>,
        private val mContext: Context,
        private val mDb: SQLiteDatabase
    ) {

        @Throws(Exception::class)
        fun migrate(sourceSize: Point, targetSize: Point): Boolean {
            var dbChanged = false
            if (targetSize != sourceSize) {
                if (sourceSize.x < targetSize.x) {
                    // Source is smaller that target, just expand the grid without actual migration.
                    sourceSize.x = targetSize.x
                }
                if (sourceSize.y < targetSize.y) {
                    // Source is smaller that target, just expand the grid without actual migration.
                    sourceSize.y = targetSize.y
                }

                // Migrate the workspace grid, such that the points differ by max 1 in x and y
                // each on every step.
                while (targetSize != sourceSize) {
                    // Get the next size, such that the points differ by max 1 in x and y each
                    val nextSize = Point(sourceSize)
                    if (targetSize.x < nextSize.x) {
                        nextSize.x--
                    }
                    if (targetSize.y < nextSize.y) {
                        nextSize.y--
                    }
                    if (runStepTask(sourceSize, nextSize)) {
                        dbChanged = true
                    }
                    sourceSize.set(nextSize.x, nextSize.y)
                }
            }
            return dbChanged
        }

        @Throws(Exception::class)
        protected open fun runStepTask(sourceSize: Point, nextSize: Point): Boolean {
            return GridSizeMigrationTask(
                mContext, mDb,
                mValidPackages, sourceSize, nextSize
            ).migrateWorkspace()
        }
    }

    companion object {
        private const val TAG = "GridSizeMigrationTask"
        private const val DEBUG = true

        private const val KEY_MIGRATION_SRC_WORKSPACE_SIZE = "migration_src_workspace_size"
        private const val KEY_MIGRATION_SRC_HOTSEAT_COUNT = "migration_src_hotseat_count"

        // These are carefully selected weights for various item types (Math.random?), to allow for
        // the least absurd migration experience.
        private const val WT_SHORTCUT = 1f
        private const val WT_APPLICATION = 0.8f
        private const val WT_WIDGET_MIN = 2f
        private const val WT_WIDGET_FACTOR = 0.6f
        private const val WT_FOLDER_FACTOR = 0.5f

        @VisibleForTesting
        @JvmStatic
        fun getWorkspaceScreenIds(db: SQLiteDatabase): IntArray {
            return LauncherDbUtils.queryIntArray(
                db, Favorites.TABLE_NAME, Favorites.SCREEN,
                Favorites.CONTAINER + " = " + Favorites.CONTAINER_DESKTOP,
                Favorites.SCREEN, Favorites.SCREEN
            )
        }

        private fun deepCopy(src: ArrayList<DbEntry>): ArrayList<DbEntry> {
            val dup = ArrayList<DbEntry>(src.size)
            for (e in src) {
                dup.add(e.copy())
            }
            return dup
        }

        @JvmStatic
        fun markForMigration(context: Context, gridX: Int, gridY: Int, hotseatSize: Int) {
            Utilities.getPrefs(context).edit()
                .putString(KEY_MIGRATION_SRC_WORKSPACE_SIZE, getPointString(gridX, gridY))
                .putInt(KEY_MIGRATION_SRC_HOTSEAT_COUNT, hotseatSize)
                .apply()
        }

        /**
         * Migrates the workspace and hotseat in case their sizes changed.
         *
         * @return false if the migration failed.
         */
        @JvmStatic
        fun migrateGridIfNeeded(context: Context): Boolean {
            val prefs = Utilities.getPrefs(context)
            val idp = LauncherAppState.getIDP(context)

            val gridSizeString = getPointString(idp.numColumns, idp.numRows)

            if (gridSizeString == prefs.getString(KEY_MIGRATION_SRC_WORKSPACE_SIZE, "") &&
                idp.numHotseatIcons == prefs.getInt(
                    KEY_MIGRATION_SRC_HOTSEAT_COUNT, idp.numHotseatIcons
                )
            ) {
                // Skip if workspace and hotseat sizes have not changed.
                return true
            }

            val migrationStartTime = System.currentTimeMillis()
            try {
                (Settings.call(
                    context.contentResolver, Settings.METHOD_NEW_TRANSACTION
                )!!.getBinder(Settings.EXTRA_VALUE) as SQLiteTransaction).use { transaction ->

                    var srcHotseatCount = prefs.getInt(
                        KEY_MIGRATION_SRC_HOTSEAT_COUNT, idp.numHotseatIcons
                    )
                    val sourceSize = parsePoint(
                        prefs.getString(KEY_MIGRATION_SRC_WORKSPACE_SIZE, gridSizeString)!!
                    )

                    var dbChanged = false

                    val backupTable = GridBackupTable(
                        context, transaction.db,
                        srcHotseatCount, sourceSize.x, sourceSize.y
                    )
                    if (backupTable.backupOrRestoreAsNeeded()) {
                        dbChanged = true
                        srcHotseatCount = backupTable.getRestoreHotseatAndGridSize(sourceSize)
                    }

                    val validPackages = getValidPackages(context)
                    // Hotseat
                    if (srcHotseatCount != idp.numHotseatIcons) {
                        // Migrate hotseat.
                        dbChanged = GridSizeMigrationTask(
                            context, transaction.db,
                            validPackages, srcHotseatCount, idp.numHotseatIcons
                        ).migrateHotseat()
                    }

                    // Grid size
                    val targetSize = Point(idp.numColumns, idp.numRows)
                    if (MultiStepMigrationTask(validPackages, context, transaction.db)
                            .migrate(sourceSize, targetSize)
                    ) {
                        dbChanged = true
                    }

                    if (dbChanged) {
                        // Make sure we haven't removed everything.
                        val c = context.contentResolver.query(
                            Favorites.CONTENT_URI, null, null, null, null
                        )
                        val hasData = c!!.moveToNext()
                        c.close()
                        if (!hasData) {
                            throw Exception("Removed every thing during grid resize")
                        }
                    }

                    transaction.commit()
                    Settings.call(context.contentResolver, Settings.METHOD_REFRESH_BACKUP_TABLE)
                    return true
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error during grid migration", e)

                return false
            } finally {
                Log.v(
                    TAG, "Workspace migration completed in " +
                            (System.currentTimeMillis() - migrationStartTime)
                )

                // Save current configuration, so that the migration does not run again.
                prefs.edit()
                    .putString(KEY_MIGRATION_SRC_WORKSPACE_SIZE, gridSizeString)
                    .putInt(KEY_MIGRATION_SRC_HOTSEAT_COUNT, idp.numHotseatIcons)
                    .apply()
            }
        }

        @JvmStatic
        fun getValidPackages(context: Context): HashSet<String> {
            // Initialize list of valid packages. This contain all the packages which are already on
            // the device and packages which are being installed. Any item which doesn't belong to
            // this set is removed.
            // Since the loader removes such items anyway, removing these items here doesn't cause
            // any extra data loss and gives us more free space on the grid for better migration.
            val validPackages = HashSet<String>()
            for (info in context.packageManager
                .getInstalledPackages(PackageManager.MATCH_UNINSTALLED_PACKAGES)) {
                validPackages.add(info.packageName)
            }
            PackageInstallerCompat.getInstance(context)
                .updateAndGetActiveSessionCache().keys
                .forEach { packageUserKey -> packageUserKey.mPackageName?.let { validPackages.add(it) } }
            return validPackages
        }

        /**
         * Removes any broken item from the hotseat.
         *
         * @return a map with occupied hotseat position set to non-null value.
         */
        @JvmStatic
        @Throws(Exception::class)
        fun removeBrokenHotseatItems(context: Context): IntSparseArrayMap<Any> {
            (Settings.call(
                context.contentResolver, Settings.METHOD_NEW_TRANSACTION
            )!!.getBinder(Settings.EXTRA_VALUE) as SQLiteTransaction).use { transaction ->
                val task = GridSizeMigrationTask(
                    context, transaction.db, getValidPackages(context),
                    Int.MAX_VALUE, Int.MAX_VALUE
                )

                // Load all the valid entries
                val items = task.loadHotseatEntries()
                // Delete any entry marked for deletion by above load.
                task.applyOperations()
                val positions = IntSparseArrayMap<Any>()
                for (item in items) {
                    positions.put(item.screenId, item)
                }
                transaction.commit()
                return positions
            }
        }
    }
}
