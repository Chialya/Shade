package com.android.launcher3.util

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import android.util.Log

/**
 * An extension of [android.database.sqlite.SQLiteOpenHelper] with utility methods for a single
 * table cache DB. Any exception during write operations are ignored, and any version change
 * causes a DB reset.
 */
abstract class SQLiteCacheHelper(
    context: Context, name: String?, version: Int,
    private val mTableName: String
) {
    private val mOpenHelper: MySQLiteOpenHelper

    private var mIgnoreWrites = false

    init {
        @Suppress("KotlinConstantConditions")
        mOpenHelper = MySQLiteOpenHelper(context, if (IN_MEMORY_CACHE) null else name, version)
    }

    /**
     * @see SQLiteDatabase.delete
     */
    fun delete(whereClause: String?, whereArgs: Array<String>?) {
        if (mIgnoreWrites) {
            return
        }
        try {
            mOpenHelper.writableDatabase.delete(mTableName, whereClause, whereArgs)
        } catch (e: SQLiteFullException) {
            onDiskFull(e)
        } catch (e: SQLiteException) {
            Log.d(TAG, "Ignoring sqlite exception", e)
        }
    }

    /**
     * @see SQLiteDatabase.insertWithOnConflict
     */
    fun insertOrReplace(values: ContentValues) {
        if (mIgnoreWrites) {
            return
        }
        try {
            mOpenHelper.writableDatabase.insertWithOnConflict(
                    mTableName, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        } catch (e: SQLiteFullException) {
            onDiskFull(e)
        } catch (e: SQLiteException) {
            Log.d(TAG, "Ignoring sqlite exception", e)
        }
    }

    private fun onDiskFull(e: SQLiteFullException) {
        Log.e(TAG, "Disk full, all write operations will be ignored", e)
        mIgnoreWrites = true
    }

    /**
     * @see SQLiteDatabase.query
     */
    fun query(columns: Array<String>?, selection: String?, selectionArgs: Array<String>?): Cursor {
        return mOpenHelper.readableDatabase.query(
                mTableName, columns, selection, selectionArgs, null, null, null)
    }

    fun clear() {
        mOpenHelper.clearDB(mOpenHelper.writableDatabase)
    }

    fun close() {
        mOpenHelper.close()
    }

    protected abstract fun onCreateTable(db: SQLiteDatabase)

    /**
     * A private inner class to prevent direct DB access.
     */
    private inner class MySQLiteOpenHelper(context: Context, name: String?, version: Int) :
        NoLocaleSQLiteHelper(context, name, version) {

        override fun onCreate(db: SQLiteDatabase) {
            onCreateTable(db)
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion != newVersion) {
                clearDB(db)
            }
        }

        override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion != newVersion) {
                clearDB(db)
            }
        }

        fun clearDB(db: SQLiteDatabase) {
            db.execSQL("DROP TABLE IF EXISTS $mTableName")
            onCreate(db)
        }
    }

    companion object {
        private const val TAG = "SQLiteCacheHelper"

        private const val IN_MEMORY_CACHE = false
    }
}
