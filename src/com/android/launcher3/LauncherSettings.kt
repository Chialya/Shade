/*
 * Copyright (C) 2008 The Android Open Source Project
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

package com.android.launcher3

import android.content.ContentResolver
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Bundle
import android.provider.BaseColumns

object LauncherSettings {

    /**
     * Favorites.
     */
    object Favorites : BaseColumns {

        const val _ID = BaseColumns._ID
        /**
         * The time of the last update to this row.
         * <P>Type: INTEGER</P>
         */
        const val MODIFIED = "modified"

        /**
         * Descriptive name of the gesture that can be displayed to the user.
         * <P>Type: TEXT</P>
         */
        const val TITLE = "title"

        /**
         * The Intent URL of the gesture, describing what it points to. This
         * value is given to [android.content.Intent.parseUri] to create
         * an Intent that can be launched.
         * <P>Type: TEXT</P>
         */
        const val INTENT = "intent"

        /**
         * The type of the gesture
         *
         * <P>Type: INTEGER</P>
         */
        const val ITEM_TYPE = "itemType"

        /**
         * The gesture is a package
         */
        const val ITEM_TYPE_NON_ACTIONABLE = -1
        /**
         * The gesture is an application
         */
        const val ITEM_TYPE_APPLICATION = 0

        /**
         * The gesture is an application created shortcut
         */
        const val ITEM_TYPE_SHORTCUT = 1

        /**
         * The icon package name in Intent.ShortcutIconResource
         * <P>Type: TEXT</P>
         */
        const val ICON_PACKAGE = "iconPackage"

        /**
         * The icon resource name in Intent.ShortcutIconResource
         * <P>Type: TEXT</P>
         */
        const val ICON_RESOURCE = "iconResource"

        /**
         * The custom icon bitmap.
         * <P>Type: BLOB</P>
         */
        const val ICON = "icon"

        const val TABLE_NAME = "favorites"

        /**
         * Backup table created when when the favorites table is modified during grid migration
         */
        const val BACKUP_TABLE_NAME = "favorites_bakup"

        /**
         * The content:// style URL for this table
         */
        @JvmField
        val CONTENT_URI: Uri = Uri.parse(
            "content://" + LauncherProvider.AUTHORITY + "/" + TABLE_NAME
        )

        /**
         * The content:// style URL for a given row, identified by its id.
         *
         * @param id The row id.
         *
         * @return The unique content URL for the specified row.
         */
        @JvmStatic
        fun getContentUri(id: Int): Uri {
            return Uri.parse(
                "content://" + LauncherProvider.AUTHORITY +
                        "/" + TABLE_NAME + "/" + id
            )
        }

        /**
         * The container holding the favorite
         * <P>Type: INTEGER</P>
         */
        const val CONTAINER = "container"

        /**
         * The icon is a resource identified by a package name and an integer id.
         */
        const val CONTAINER_DESKTOP = -100
        const val CONTAINER_HOTSEAT = -101
        const val CONTAINER_PREDICTION = -102

        @JvmStatic
        fun containerToString(container: Int): String {
            return when (container) {
                CONTAINER_DESKTOP -> "desktop"
                CONTAINER_HOTSEAT -> "hotseat"
                CONTAINER_PREDICTION -> "prediction"
                else -> container.toString()
            }
        }

        @JvmStatic
        fun itemTypeToString(type: Int): String {
            return when (type) {
                ITEM_TYPE_APPLICATION -> "APP"
                ITEM_TYPE_SHORTCUT -> "SHORTCUT"
                ITEM_TYPE_FOLDER -> "FOLDER"
                ITEM_TYPE_APPWIDGET -> "WIDGET"
                ITEM_TYPE_CUSTOM_APPWIDGET -> "CUSTOMWIDGET"
                ITEM_TYPE_DEEP_SHORTCUT -> "DEEPSHORTCUT"
                else -> type.toString()
            }
        }

        /**
         * The screen holding the favorite (if container is CONTAINER_DESKTOP)
         * <P>Type: INTEGER</P>
         */
        const val SCREEN = "screen"

        /**
         * The X coordinate of the cell holding the favorite
         * (if container is CONTAINER_HOTSEAT or CONTAINER_HOTSEAT)
         * <P>Type: INTEGER</P>
         */
        const val CELLX = "cellX"

        /**
         * The Y coordinate of the cell holding the favorite
         * (if container is CONTAINER_DESKTOP)
         * <P>Type: INTEGER</P>
         */
        const val CELLY = "cellY"

        /**
         * The X span of the cell holding the favorite
         * <P>Type: INTEGER</P>
         */
        const val SPANX = "spanX"

        /**
         * The Y span of the cell holding the favorite
         * <P>Type: INTEGER</P>
         */
        const val SPANY = "spanY"

        /**
         * The profile id of the item in the cell.
         * <P>
         * Type: INTEGER
         * </P>
         */
        const val PROFILE_ID = "profileId"

        /**
         * The favorite is a user created folder
         */
        const val ITEM_TYPE_FOLDER = 2

        /**
         * The favorite is a widget
         */
        const val ITEM_TYPE_APPWIDGET = 4

        /**
         * The favorite is a custom widget provided by the launcher
         */
        const val ITEM_TYPE_CUSTOM_APPWIDGET = 5

        /**
         * The gesture is an application created deep shortcut
         */
        const val ITEM_TYPE_DEEP_SHORTCUT = 6

        /**
         * The appWidgetId of the widget
         *
         * <P>Type: INTEGER</P>
         */
        const val APPWIDGET_ID = "appWidgetId"

        /**
         * The ComponentName of the widget provider
         *
         * <P>Type: STRING</P>
         */
        const val APPWIDGET_PROVIDER = "appWidgetProvider"

        /**
         * Boolean indicating that his item was restored and not yet successfully bound.
         * <P>Type: INTEGER</P>
         */
        const val RESTORED = "restored"

        /**
         * Indicates the position of the item inside an auto-arranged view like folder or hotseat.
         * <p>Type: INTEGER</p>
         */
        const val RANK = "rank"

        /**
         * Stores general flag based options for [ItemInfo]s.
         * <p>Type: INTEGER</p>
         */
        const val OPTIONS = "options"

        @JvmStatic
        @JvmOverloads
        fun addTableToDb(
            db: SQLiteDatabase, myProfileId: Long, optional: Boolean,
            tableName: String = TABLE_NAME
        ) {
            val ifNotExists = if (optional) " IF NOT EXISTS " else ""
            db.execSQL("CREATE TABLE " + ifNotExists + tableName + " (" +
                    "_id INTEGER PRIMARY KEY," +
                    "title TEXT," +
                    "intent TEXT," +
                    "container INTEGER," +
                    "screen INTEGER," +
                    "cellX INTEGER," +
                    "cellY INTEGER," +
                    "spanX INTEGER," +
                    "spanY INTEGER," +
                    "itemType INTEGER," +
                    "appWidgetId INTEGER NOT NULL DEFAULT -1," +
                    "iconPackage TEXT," +
                    "iconResource TEXT," +
                    "icon BLOB," +
                    "appWidgetProvider TEXT," +
                    "modified INTEGER NOT NULL DEFAULT 0," +
                    "restored INTEGER NOT NULL DEFAULT 0," +
                    "profileId INTEGER DEFAULT " + myProfileId + "," +
                    "rank INTEGER NOT NULL DEFAULT 0," +
                    "options INTEGER NOT NULL DEFAULT 0" +
                    ");")
        }
    }

    /**
     * Launcher settings
     */
    object Settings {

        @JvmField
        val CONTENT_URI: Uri = Uri.parse(
            "content://" + LauncherProvider.AUTHORITY + "/settings"
        )

        const val METHOD_CLEAR_EMPTY_DB_FLAG = "clear_empty_db_flag"
        const val METHOD_WAS_EMPTY_DB_CREATED = "get_empty_db_flag"

        const val METHOD_DELETE_EMPTY_FOLDERS = "delete_empty_folders"

        const val METHOD_NEW_ITEM_ID = "generate_new_item_id"
        const val METHOD_NEW_SCREEN_ID = "generate_new_screen_id"

        const val METHOD_CREATE_EMPTY_DB = "create_empty_db"

        const val METHOD_LOAD_DEFAULT_FAVORITES = "load_default_favorites"

        const val METHOD_REMOVE_GHOST_WIDGETS = "remove_ghost_widgets"

        const val METHOD_NEW_TRANSACTION = "new_db_transaction"

        const val METHOD_REFRESH_BACKUP_TABLE = "refresh_backup_table"

        const val EXTRA_VALUE = "value"

        @JvmStatic
        fun call(cr: ContentResolver, method: String): Bundle {
            return cr.call(CONTENT_URI, method, null, null)!!
        }
    }
}
