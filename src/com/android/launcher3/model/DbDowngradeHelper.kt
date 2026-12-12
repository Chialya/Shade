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
package com.android.launcher3.model

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.util.Log
import android.util.SparseArray
import com.android.launcher3.R
import com.android.launcher3.provider.LauncherDbUtils.SQLiteTransaction
import com.android.launcher3.util.IOUtils
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Collections

/**
 * Utility class to handle DB downgrade
 */
class DbDowngradeHelper private constructor(@JvmField val version: Int) {

    private val mStatements = SparseArray<Array<String>>()

    fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        val allCommands = ArrayList<String>()

        for (i in oldVersion - 1 downTo newVersion) {
            val commands = mStatements.get(i)
                ?: throw SQLiteException("Downgrade path not supported to version $i")
            Collections.addAll(allCommands, *commands)
        }
        SQLiteTransaction(db).use { t ->
            for (sql in allCommands) {
                db.execSQL(sql)
            }
            t.commit()
        }
    }

    companion object {
        private const val TAG = "DbDowngradeHelper"

        private const val KEY_VERSION = "version"
        private const val KEY_DOWNGRADE_TO = "downgrade_to_"

        @JvmStatic
        @Throws(JSONException::class, IOException::class)
        fun parse(file: File): DbDowngradeHelper {
            val obj = JSONObject(String(IOUtils.toByteArray(file)))
            val helper = DbDowngradeHelper(obj.getInt(KEY_VERSION))
            for (version in helper.version - 1 downTo 1) {
                if (obj.has(KEY_DOWNGRADE_TO + version)) {
                    val statements = obj.getJSONArray(KEY_DOWNGRADE_TO + version)
                    val parsed = Array(statements.length()) { i -> statements.getString(i) }
                    helper.mStatements.put(version, parsed)
                }
            }
            return helper
        }

        @JvmStatic
        fun updateSchemaFile(schemaFile: File, expectedVersion: Int, context: Context) {
            try {
                if (parse(schemaFile).version >= expectedVersion) {
                    return
                }
            } catch (e: Exception) {
                // Schema error
            }

            // Write the updated schema
            try {
                FileOutputStream(schemaFile).use { fos ->
                    context.resources.openRawResource(R.raw.downgrade_schema).use { input ->
                        IOUtils.copy(input, fos)
                    }
                }
            } catch (e: IOException) {
                Log.e(TAG, "Error writing schema file", e)
            }
        }
    }
}
