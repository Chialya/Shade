/*
 * Copyright (C) 2018 The Android Open Source Project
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
package com.android.launcher3.model

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Point
import android.os.Process
import android.util.Log
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.LauncherSettings.Favorites.BACKUP_TABLE_NAME
import com.android.launcher3.LauncherSettings.Settings
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.provider.LauncherDbUtils.dropTable
import com.android.launcher3.provider.LauncherDbUtils.tableExists

/**
 * Helper class to backup and restore Favorites table into a separate table
 * within the same data base.
 */
class GridBackupTable(
    private val mContext: Context,
    private val mDb: SQLiteDatabase,
    private val mOldHotseatSize: Int,
    private val mOldGridX: Int,
    private val mOldGridY: Int
) {

    private var mRestoredHotseatSize = 0
    private var mRestoredGridX = 0
    private var mRestoredGridY = 0

    fun backupOrRestoreAsNeeded(): Boolean {
        // Check if backup table exists
        if (!tableExists(mDb, BACKUP_TABLE_NAME)) {
            if (Settings.call(mContext.contentResolver, Settings.METHOD_WAS_EMPTY_DB_CREATED)
                    !!.getBoolean(Settings.EXTRA_VALUE, false)
            ) {
                // No need to copy if empty DB was created.
                return false
            }

            copyTable(Favorites.TABLE_NAME, BACKUP_TABLE_NAME)
            encodeDBProperties()
            return false
        }

        if (!loadDbProperties()) {
            return false
        }
        copyTable(BACKUP_TABLE_NAME, Favorites.TABLE_NAME)
        Log.d(TAG, "Backup table found")
        return true
    }

    fun getRestoreHotseatAndGridSize(outGridSize: Point): Int {
        outGridSize.set(mRestoredGridX, mRestoredGridY)
        return mRestoredHotseatSize
    }

    private fun copyTable(from: String, to: String) {
        val userSerial = UserManagerCompat.getInstance(mContext).getSerialNumberForUser(
            Process.myUserHandle()
        )
        dropTable(mDb, to)
        Favorites.addTableToDb(mDb, userSerial, false, to)
        mDb.execSQL("INSERT INTO $to SELECT * FROM $from where _id > $ID_PROPERTY")
    }

    private fun encodeDBProperties() {
        val values = ContentValues()
        values.put(Favorites._ID, ID_PROPERTY)
        values.put(KEY_DB_VERSION, mDb.version)
        values.put(KEY_GRID_X_SIZE, mOldGridX)
        values.put(KEY_GRID_Y_SIZE, mOldGridY)
        values.put(KEY_HOTSEAT_SIZE, mOldHotseatSize)
        mDb.insert(BACKUP_TABLE_NAME, null, values)
    }

    private fun loadDbProperties(): Boolean {
        mDb.query(
            BACKUP_TABLE_NAME, arrayOf(
                KEY_DB_VERSION,     // 0
                KEY_GRID_X_SIZE,    // 1
                KEY_GRID_Y_SIZE,    // 2
                KEY_HOTSEAT_SIZE    // 3
            ),
            "_id=$ID_PROPERTY", null, null, null, null
        ).use { c ->
            if (!c.moveToNext()) {
                Log.e(TAG, "Meta data not found in backup table")
                return false
            }
            if (mDb.version != c.getInt(0)) {
                return false
            }

            mRestoredGridX = c.getInt(1)
            mRestoredGridY = c.getInt(2)
            mRestoredHotseatSize = c.getInt(3)
            return true
        }
    }

    companion object {
        private const val TAG = "GridBackupTable"

        private const val ID_PROPERTY = -1

        private const val KEY_HOTSEAT_SIZE = Favorites.SCREEN
        private const val KEY_GRID_X_SIZE = Favorites.SPANX
        private const val KEY_GRID_Y_SIZE = Favorites.SPANY
        private const val KEY_DB_VERSION = Favorites.RANK
    }
}
