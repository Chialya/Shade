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

import android.app.backup.BackupManager
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.UserHandle
import android.util.LongSparseArray
import android.util.SparseLongArray
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.LauncherProvider.DatabaseHelper
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.Utilities
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.logging.FileLog
import com.android.launcher3.provider.LauncherDbUtils.SQLiteTransaction
import com.android.launcher3.provider.LauncherDbUtils.dropTable
import com.android.launcher3.util.LogConfig
import java.io.InvalidObjectException

/**
 * Utility class to update DB schema after it has been restored.
 *
 * This task is executed when Launcher starts for the first time and not immediately after restore.
 * This helps keep the model consistent if the launcher updates between restore and first startup.
 */
open class RestoreDbTask {

    /**
     * Makes the following changes in the provider DB.
     * 1. Removes all entries belonging to any profiles that were not restored.
     * 2. Marks all entries as restored. The flags are updated during first load or as
     * the restored apps get installed.
     * 3. If the user serial for any restored profile is different than that of the previous
     * device, update the entries to the new profile id.
     */
    @Throws(Exception::class)
    private fun sanitizeDB(helper: DatabaseHelper, db: SQLiteDatabase, backupManager: BackupManager) {
        // Primary user ids
        val myProfileId = helper.defaultUserSerial
        val oldProfileId = getDefaultProfileId(db)
        val oldManagedProfileIds = getManagedProfileIds(db, oldProfileId)
        val profileMapping = LongSparseArray<Long>(oldManagedProfileIds.size() + 1)

        // Build mapping of restored profile ids to their new profile ids.
        profileMapping.put(oldProfileId, myProfileId)
        for (i in oldManagedProfileIds.size() - 1 downTo 0) {
            val oldManagedProfileId = oldManagedProfileIds.keyAt(i)
            val user = getUserForAncestralSerialNumber(backupManager, oldManagedProfileId)
            if (user != null) {
                val newManagedProfileId = helper.getSerialNumberForUser(user)
                profileMapping.put(oldManagedProfileId, newManagedProfileId)
            }
        }

        // Delete all entries which do not belong to any restored profile(s).
        val numProfiles = profileMapping.size()
        val profileIds = arrayOfNulls<String>(numProfiles)
        profileIds[0] = oldProfileId.toString()
        val whereClause = StringBuilder("profileId != ?")
        for (i in profileMapping.size() - 1 downTo 1) {
            whereClause.append(" AND profileId != ?")
            profileIds[i] = profileMapping.keyAt(i).toString()
        }
        val itemsDeleted = db.delete(Favorites.TABLE_NAME, whereClause.toString(), profileIds)
        if (itemsDeleted > 0) {
            FileLog.d(TAG, "$itemsDeleted items from unrestored user(s) were deleted")
        }

        // Mark all items as restored.
        val keepAllIcons = Utilities.isPropertyEnabled(LogConfig.KEEP_ALL_ICONS)
        val values = ContentValues()
        values.put(
            Favorites.RESTORED, WorkspaceItemInfo.FLAG_RESTORED_ICON
                    or (if (keepAllIcons) WorkspaceItemInfo.FLAG_RESTORE_STARTED else 0)
        )
        db.update(Favorites.TABLE_NAME, values, null, null)

        // Mark widgets with appropriate restore flag.
        values.put(
            Favorites.RESTORED, LauncherAppWidgetInfo.FLAG_ID_NOT_VALID or
                    LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY or
                    LauncherAppWidgetInfo.FLAG_UI_NOT_READY or
                    (if (keepAllIcons) LauncherAppWidgetInfo.FLAG_RESTORE_STARTED else 0)
        )
        db.update(
            Favorites.TABLE_NAME, values, "itemType = ?",
            arrayOf(Favorites.ITEM_TYPE_APPWIDGET.toString())
        )

        // Migrate ids. To avoid any overlap, we initially move conflicting ids to a temp location.
        // Using Long.MIN_VALUE since profile ids can not be negative, so there will be no overlap.
        val tempLocationOffset = Long.MIN_VALUE
        val tempMigratedIds = SparseLongArray(profileMapping.size())
        var numTempMigrations = 0
        for (i in profileMapping.size() - 1 downTo 0) {
            val oldId = profileMapping.keyAt(i)
            var newId: Long = profileMapping.valueAt(i)

            if (oldId != newId) {
                if (profileMapping.indexOfKey(newId) >= 0) {
                    tempMigratedIds.put(numTempMigrations, newId)
                    numTempMigrations++
                    newId = tempLocationOffset + newId
                }
                migrateProfileId(db, oldId, newId)
            }
        }

        // Migrate ids from their temporary id to their actual final id.
        for (i in tempMigratedIds.size() - 1 downTo 0) {
            val newId = tempMigratedIds.valueAt(i)
            migrateProfileId(db, tempLocationOffset + newId, newId)
        }

        if (myProfileId != oldProfileId) {
            changeDefaultColumn(db, myProfileId)
        }
    }

    /**
     * Updates profile id of all entries from {@param oldProfileId} to {@param newProfileId}.
     */
    protected open fun migrateProfileId(db: SQLiteDatabase, oldProfileId: Long, newProfileId: Long) {
        FileLog.d(TAG, "Changing profile user id from $oldProfileId to $newProfileId")
        // Update existing entries.
        val values = ContentValues()
        values.put(Favorites.PROFILE_ID, newProfileId)
        db.update(
            Favorites.TABLE_NAME, values, "profileId = ?",
            arrayOf(oldProfileId.toString())
        )
    }

    /**
     * Changes the default value for the column.
     */
    protected open fun changeDefaultColumn(db: SQLiteDatabase, newProfileId: Long) {
        db.execSQL("ALTER TABLE favorites RENAME TO favorites_old;")
        Favorites.addTableToDb(db, newProfileId, false)
        db.execSQL("INSERT INTO favorites SELECT * FROM favorites_old;")
        dropTable(db, "favorites_old")
    }

    /**
     * Returns a list of the managed profile id(s) used in the favorites table of the provided db.
     */
    private fun getManagedProfileIds(db: SQLiteDatabase, defaultProfileId: Long): LongSparseArray<Long?> {
        val ids = LongSparseArray<Long?>()
        db.rawQuery(
            "SELECT profileId from favorites WHERE profileId != ? "
                    + "GROUP BY profileId", arrayOf(defaultProfileId.toString())
        ).use { c ->
            while (c.moveToNext()) {
                ids.put(c.getLong(c.getColumnIndex(Favorites.PROFILE_ID)), null)
            }
        }
        return ids
    }

    /**
     * Returns a UserHandle of a restored managed profile with the given serial number, or null
     * if none found.
     */
    private fun getUserForAncestralSerialNumber(
        backupManager: BackupManager,
        ancestralSerialNumber: Long
    ): UserHandle? {
        return backupManager.getUserForAncestralSerialNumber(ancestralSerialNumber)
    }

    /**
     * Returns the profile id used in the favorites table of the provided db.
     */
    @Throws(Exception::class)
    protected open fun getDefaultProfileId(db: SQLiteDatabase): Long {
        db.rawQuery("PRAGMA table_info (favorites)", null).use { c ->
            val nameIndex = c.getColumnIndex(INFO_COLUMN_NAME)
            while (c.moveToNext()) {
                if (Favorites.PROFILE_ID == c.getString(nameIndex)) {
                    return c.getLong(c.getColumnIndex(INFO_COLUMN_DEFAULT_VALUE))
                }
            }
            throw InvalidObjectException("Table does not have a profile id column")
        }
    }

    private fun restoreAppWidgetIdsIfExists(context: Context) {
        // Restoring widgets from a backup is not supported; drop any stored widget id mapping.
        val prefs = Utilities.getPrefs(context)
        prefs.edit().remove(APPWIDGET_OLD_IDS)
            .remove(APPWIDGET_IDS).apply()
    }

    companion object {
        private const val TAG = "RestoreDbTask"
        private const val RESTORE_TASK_PENDING = "restore_task_pending"

        private const val INFO_COLUMN_NAME = "name"
        private const val INFO_COLUMN_DEFAULT_VALUE = "dflt_value"

        private const val APPWIDGET_OLD_IDS = "appwidget_old_ids"
        private const val APPWIDGET_IDS = "appwidget_ids"

        @JvmStatic
        fun performRestore(
            context: Context, helper: DatabaseHelper,
            backupManager: BackupManager
        ): Boolean {
            val db = helper.writableDatabase
            try {
                SQLiteTransaction(db).use { t ->
                    val task = RestoreDbTask()
                    task.sanitizeDB(helper, db, backupManager)
                    task.restoreAppWidgetIdsIfExists(context)
                    t.commit()
                    return true
                }
            } catch (e: Exception) {
                FileLog.e(TAG, "Failed to verify db", e)
                return false
            }
        }

        @JvmStatic
        fun isPending(context: Context): Boolean {
            return Utilities.getPrefs(context).getBoolean(RESTORE_TASK_PENDING, false)
        }

        @JvmStatic
        fun setPending(context: Context, isPending: Boolean) {
            FileLog.d(TAG, "Restore data received through full backup $isPending")
            Utilities.getPrefs(context).edit().putBoolean(RESTORE_TASK_PENDING, isPending).commit()
        }
    }
}
