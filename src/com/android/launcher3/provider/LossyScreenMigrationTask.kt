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

package com.android.launcher3.provider

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Point
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.Utilities
import com.android.launcher3.Workspace
import com.android.launcher3.model.GridSizeMigrationTask
import com.android.launcher3.util.IntSparseArrayMap

/**
 * An extension of [GridSizeMigrationTask] which migrates only one screen and
 * deletes all carry-forward items.
 */
class LossyScreenMigrationTask(
    context: Context, idp: InvariantDeviceProfile, db: SQLiteDatabase
) : GridSizeMigrationTask(
    // Decrease the rows count by 1
    context, db, getValidPackages(context),
    Point(idp.numColumns, idp.numRows + 1),
    Point(idp.numColumns, idp.numRows)
) {

    private val mOriginalItems = IntSparseArrayMap<DbEntry>()
    private val mUpdates = IntSparseArrayMap<DbEntry>()

    override fun update(item: DbEntry) {
        mUpdates.put(item.id, item.copy())
    }

    override fun loadWorkspaceEntries(screen: Int): ArrayList<DbEntry> {
        val result = super.loadWorkspaceEntries(screen)
        for (entry in result) {
            mOriginalItems.put(entry.id, entry.copy())

            // Shift all items by 1 in y direction and mark them for update.
            entry.cellY++
            mUpdates.put(entry.id, entry.copy())
        }

        return result
    }

    fun migrateScreen0() {
        migrateScreen(Workspace.FIRST_SCREEN_ID)

        val tempValues = ContentValues()
        for (update in mUpdates) {
            val org = mOriginalItems.get(update.id)

            if (org.cellX != update.cellX || org.cellY != update.cellY
                || org.spanX != update.spanX || org.spanY != update.spanY
            ) {
                tempValues.clear()
                update.addToContentValues(tempValues)
                mDb.update(
                    Favorites.TABLE_NAME, tempValues, "_id = ?",
                    arrayOf(update.id.toString())
                )
            }
        }

        // Delete any carry over items as we are only migration a single screen.
        for (entry in mCarryOver) {
            mEntryToRemove.add(entry.id)
        }

        if (!mEntryToRemove.isEmpty()) {
            mDb.delete(
                Favorites.TABLE_NAME,
                Utilities.createDbSelectionQuery(Favorites._ID, mEntryToRemove), null
            )
        }
    }
}
