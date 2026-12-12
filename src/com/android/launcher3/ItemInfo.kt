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

import android.content.ComponentName
import android.content.ContentValues
import android.content.Intent
import android.os.Process
import android.os.UserHandle
import com.android.launcher3.util.ContentWriter

/**
 * Represents an item in the launcher.
 */
open class ItemInfo {

    /**
     * The id in the settings database for this item
     */
    @JvmField var id = NO_ID

    /**
     * One of [LauncherSettings.Favorites.ITEM_TYPE_APPLICATION],
     * [LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT],
     * [LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT]
     * [LauncherSettings.Favorites.ITEM_TYPE_FOLDER],
     * [LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET] or
     * [LauncherSettings.Favorites.ITEM_TYPE_CUSTOM_APPWIDGET].
     */
    @JvmField var itemType = 0

    /**
     * The id of the container that holds this item. For the desktop, this will be
     * [LauncherSettings.Favorites.CONTAINER_DESKTOP]. For the all applications folder it
     * will be [NO_ID] (since it is not stored in the settings DB). For user folders
     * it will be the id of the folder.
     */
    @JvmField var container = NO_ID

    /**
     * Indicates the screen in which the shortcut appears if the container types is
     * [LauncherSettings.Favorites.CONTAINER_DESKTOP]. (i.e., ignore if the container type is
     * [LauncherSettings.Favorites.CONTAINER_HOTSEAT])
     */
    @JvmField var screenId = -1

    /**
     * Indicates the X position of the associated cell.
     */
    @JvmField var cellX = -1

    /**
     * Indicates the Y position of the associated cell.
     */
    @JvmField var cellY = -1

    /**
     * Indicates the X cell span.
     */
    @JvmField var spanX = 1

    /**
     * Indicates the Y cell span.
     */
    @JvmField var spanY = 1

    /**
     * Indicates the minimum X cell span.
     */
    @JvmField var minSpanX = 1

    /**
     * Indicates the minimum Y cell span.
     */
    @JvmField var minSpanY = 1

    /**
     * Indicates the position in an ordered list.
     */
    @JvmField var rank = 0

    /**
     * Title of the item
     */
    @JvmField var title: CharSequence? = null

    /**
     * Content description of the item.
     */
    @JvmField var contentDescription: CharSequence? = null

    @JvmField var user: UserHandle = Process.myUserHandle()

    constructor()

    constructor(info: ItemInfo) {
        copyFrom(info)
    }

    open fun copyFrom(info: ItemInfo) {
        id = info.id
        cellX = info.cellX
        cellY = info.cellY
        spanX = info.spanX
        spanY = info.spanY
        rank = info.rank
        screenId = info.screenId
        itemType = info.itemType
        container = info.container
        user = info.user
        contentDescription = info.contentDescription
    }

    open fun getIntent(): Intent? {
        return null
    }

    open val targetComponent: ComponentName?
        get() = getIntent()?.component

    open fun writeToValues(writer: ContentWriter) {
        writer.put(LauncherSettings.Favorites.ITEM_TYPE, itemType)
            .put(LauncherSettings.Favorites.CONTAINER, container)
            .put(LauncherSettings.Favorites.SCREEN, screenId)
            .put(LauncherSettings.Favorites.CELLX, cellX)
            .put(LauncherSettings.Favorites.CELLY, cellY)
            .put(LauncherSettings.Favorites.SPANX, spanX)
            .put(LauncherSettings.Favorites.SPANY, spanY)
            .put(LauncherSettings.Favorites.RANK, rank)
    }

    open fun readFromValues(values: ContentValues) {
        itemType = values.getAsInteger(LauncherSettings.Favorites.ITEM_TYPE)
        container = values.getAsInteger(LauncherSettings.Favorites.CONTAINER)
        screenId = values.getAsInteger(LauncherSettings.Favorites.SCREEN)
        cellX = values.getAsInteger(LauncherSettings.Favorites.CELLX)
        cellY = values.getAsInteger(LauncherSettings.Favorites.CELLY)
        spanX = values.getAsInteger(LauncherSettings.Favorites.SPANX)
        spanY = values.getAsInteger(LauncherSettings.Favorites.SPANY)
        rank = values.getAsInteger(LauncherSettings.Favorites.RANK)
    }

    /**
     * Write the fields of this item to the DB
     */
    open fun onAddToDatabase(writer: ContentWriter) {
        if (screenId == Workspace.EXTRA_EMPTY_SCREEN_ID) {
            // We should never persist an item on the extra empty screen.
            throw RuntimeException("Screen id should not be EXTRA_EMPTY_SCREEN_ID")
        }

        writeToValues(writer)
        writer.put(LauncherSettings.Favorites.PROFILE_ID, user)
    }

    final override fun toString(): String {
        return javaClass.simpleName + "(" + dumpProperties() + ")"
    }

    protected open fun dumpProperties(): String {
        return ("id=" + id
                + " type=" + LauncherSettings.Favorites.itemTypeToString(itemType)
                + " container=" + LauncherSettings.Favorites.containerToString(container)
                + " screen=" + screenId
                + " cell(" + cellX + "," + cellY + ")"
                + " span(" + spanX + "," + spanY + ")"
                + " minSpan(" + minSpanX + "," + minSpanY + ")"
                + " rank=" + rank
                + " user=" + user
                + " title=" + title)
    }

    /**
     * Whether this item is disabled.
     */
    open val isDisabled: Boolean
        get() = false

    // aapt-generated IDs have the high byte nonzero; clamp to the range under that.
    // This cast is safe as long as the id < 0x00FFFFFF
    // Since we jail all the dynamically generated views, there should be no clashes
    // with any other views.
    open fun getViewId(): Int {
        return id
    }

    companion object {
        const val NO_ID = -1
    }
}
