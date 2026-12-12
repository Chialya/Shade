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

import android.os.Process
import com.android.launcher3.model.ModelWriter
import com.android.launcher3.util.ContentWriter

/**
 * Represents a folder containing shortcuts or apps.
 */
open class FolderInfo : ItemInfo() {

    @JvmField var options = 0

    /**
     * The apps and shortcuts
     */
    @JvmField var contents = ArrayList<WorkspaceItemInfo>()

    private val mListeners = ArrayList<FolderListener>()

    init {
        itemType = LauncherSettings.Favorites.ITEM_TYPE_FOLDER
        user = Process.myUserHandle()
    }

    /**
     * Add an app or shortcut
     */
    fun add(item: WorkspaceItemInfo, animate: Boolean) {
        add(item, contents.size, animate)
    }

    /**
     * Add an app or shortcut for a specified rank.
     */
    fun add(item: WorkspaceItemInfo, rank: Int, animate: Boolean) {
        val boundedRank = Utilities.boundToRange(rank, 0, contents.size + 1)
        contents.add(boundedRank, item)
        for (i in mListeners.indices) {
            mListeners[i].onAdd(item, boundedRank)
        }
        itemsChanged(animate)
    }

    /**
     * Remove an app or shortcut. Does not change the DB.
     */
    fun remove(item: WorkspaceItemInfo, animate: Boolean) {
        contents.remove(item)
        for (i in mListeners.indices) {
            mListeners[i].onRemove(item)
        }
        itemsChanged(animate)
    }

    override fun onAddToDatabase(writer: ContentWriter) {
        super.onAddToDatabase(writer)
        writer.put(LauncherSettings.Favorites.TITLE, title)
            .put(LauncherSettings.Favorites.OPTIONS, options)
    }

    fun addListener(listener: FolderListener) {
        mListeners.add(listener)
    }

    fun removeListener(listener: FolderListener) {
        mListeners.remove(listener)
    }

    fun itemsChanged(animate: Boolean) {
        for (i in mListeners.indices) {
            mListeners[i].onItemsChanged(animate)
        }
    }

    interface FolderListener {
        fun onAdd(item: WorkspaceItemInfo, rank: Int)
        fun onRemove(item: WorkspaceItemInfo)
        fun onItemsChanged(animate: Boolean)
    }

    fun hasOption(optionFlag: Int): Boolean {
        return (options and optionFlag) != 0
    }

    /**
     * @param option flag to set or clear
     * @param isEnabled whether to set or clear the flag
     * @param writer if not null, save changes to the db.
     */
    fun setOption(option: Int, isEnabled: Boolean, writer: ModelWriter?) {
        val oldOptions = options
        options = if (isEnabled) {
            options or option
        } else {
            options and option.inv()
        }
        if (writer != null && oldOptions != options) {
            writer.updateItemInDatabase(this)
        }
    }

    companion object {
        const val NO_FLAGS = 0x00000000

        /**
         * The folder is locked in sorted mode
         */
        const val FLAG_ITEMS_SORTED = 0x00000001

        /**
         * It is a work folder
         */
        const val FLAG_WORK_FOLDER = 0x00000002

        /**
         * The multi-page animation has run for this folder
         */
        const val FLAG_MULTI_PAGE_ANIMATION = 0x00000004
    }
}
