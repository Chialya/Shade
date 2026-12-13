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

import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.android.launcher3.FolderInfo
import com.android.launcher3.ItemInfo
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherAppWidgetHost
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.LauncherModel
import com.android.launcher3.LauncherProvider
import com.android.launcher3.LauncherSettings
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.LauncherSettings.Settings
import com.android.launcher3.Utilities
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.logging.FileLog
import com.android.launcher3.util.ContentWriter
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.ItemInfoMatcher
import java.util.function.Supplier
import java.util.stream.Collectors

/**
 * Class for handling model updates.
 */
class ModelWriter(
    private val mContext: Context,
    private val mModel: LauncherModel,
    private val mBgDataModel: BgDataModel,
    private val mHasVerticalHotseat: Boolean,
    private val mVerifyChanges: Boolean
) {
    private val mUiHandler: Handler = Handler(Looper.getMainLooper())

    // Keep track of delete operations that occur when an Undo option is present; we may not commit.
    private val mDeleteRunnables: MutableList<Runnable> = ArrayList()
    private var mPreparingToUndo = false

    private fun updateItemInfoProps(
        item: ItemInfo, container: Int, screenId: Int, cellX: Int, cellY: Int
    ) {
        item.container = container
        item.cellX = cellX
        item.cellY = cellY
        // We store hotseat items in canonical form which is this orientation invariant position
        // in the hotseat
        if (container == Favorites.CONTAINER_HOTSEAT) {
            item.screenId = if (mHasVerticalHotseat)
                LauncherAppState.getIDP(mContext).numHotseatIcons - cellY - 1 else cellX
        } else {
            item.screenId = screenId
        }
    }

    /**
     * Adds an item to the DB if it was not created previously, or move it to a new
     * <container, screen, cellX, cellY>
     */
    fun addOrMoveItemInDatabase(
        item: ItemInfo,
        container: Int, screenId: Int, cellX: Int, cellY: Int
    ) {
        if (item.id == ItemInfo.NO_ID) {
            // From all apps
            addItemToDatabase(item, container, screenId, cellX, cellY)
        } else {
            // From somewhere else
            moveItemInDatabase(item, container, screenId, cellX, cellY)
        }
    }

    private fun checkItemInfoLocked(
        itemId: Int, item: ItemInfo?, stackTrace: Array<StackTraceElement>?
    ) {
        val modelItem = mBgDataModel.itemsIdMap.get(itemId)
        if (modelItem != null && item !== modelItem) {
            // check all the data is consistent
            if (!Utilities.IS_DEBUG_DEVICE && !BaseFlags.IS_DOGFOOD_BUILD &&
                modelItem is WorkspaceItemInfo && item is WorkspaceItemInfo
            ) {
                if (modelItem.title.toString() == item.title.toString() &&
                    modelItem.intent!!.filterEquals(item.intent) &&
                    modelItem.id == item.id &&
                    modelItem.itemType == item.itemType &&
                    modelItem.container == item.container &&
                    modelItem.screenId == item.screenId &&
                    modelItem.cellX == item.cellX &&
                    modelItem.cellY == item.cellY &&
                    modelItem.spanX == item.spanX &&
                    modelItem.spanY == item.spanY
                ) {
                    // For all intents and purposes, this is the same object
                    return
                }
            }

            // the modelItem needs to match up perfectly with item if our model is
            // to be consistent with the database-- for now, just require
            // modelItem == item or the equality check above
            val msg = "item: " + (item?.toString() ?: "null") +
                    "modelItem: " +
                    modelItem.toString() +
                    "Error: ItemInfo passed to checkItemInfo doesn't match original"
            val e = RuntimeException(msg)
            if (stackTrace != null) {
                e.stackTrace = stackTrace
            }
            throw e
        }
    }

    /**
     * Move an item in the DB to a new <container, screen, cellX, cellY>
     */
    fun moveItemInDatabase(
        item: ItemInfo,
        container: Int, screenId: Int, cellX: Int, cellY: Int
    ) {
        updateItemInfoProps(item, container, screenId, cellX, cellY)
        enqueueDeleteRunnable(UpdateItemRunnable(item) {
            ContentWriter(mContext)
                .put(Favorites.CONTAINER, item.container)
                .put(Favorites.CELLX, item.cellX)
                .put(Favorites.CELLY, item.cellY)
                .put(Favorites.RANK, item.rank)
                .put(Favorites.SCREEN, item.screenId)
        })
    }

    /**
     * Move items in the DB to a new <container, screen, cellX, cellY>. We assume that the
     * cellX, cellY have already been updated on the ItemInfos.
     */
    fun moveItemsInDatabase(items: ArrayList<ItemInfo>, container: Int, screen: Int) {
        val contentValues = ArrayList<ContentValues>()
        val count = items.size

        for (i in 0 until count) {
            val item = items[i]
            updateItemInfoProps(item, container, screen, item.cellX, item.cellY)

            val values = ContentValues()
            values.put(Favorites.CONTAINER, item.container)
            values.put(Favorites.CELLX, item.cellX)
            values.put(Favorites.CELLY, item.cellY)
            values.put(Favorites.RANK, item.rank)
            values.put(Favorites.SCREEN, item.screenId)

            contentValues.add(values)
        }
        enqueueDeleteRunnable(UpdateItemsRunnable(items, contentValues))
    }

    /**
     * Move and/or resize item in the DB to a new <container, screen, cellX, cellY, spanX, spanY>
     */
    fun modifyItemInDatabase(
        item: ItemInfo,
        container: Int, screenId: Int, cellX: Int, cellY: Int, spanX: Int, spanY: Int
    ) {
        updateItemInfoProps(item, container, screenId, cellX, cellY)
        item.spanX = spanX
        item.spanY = spanY

        MODEL_EXECUTOR.execute(UpdateItemRunnable(item) {
            ContentWriter(mContext)
                .put(Favorites.CONTAINER, item.container)
                .put(Favorites.CELLX, item.cellX)
                .put(Favorites.CELLY, item.cellY)
                .put(Favorites.RANK, item.rank)
                .put(Favorites.SPANX, item.spanX)
                .put(Favorites.SPANY, item.spanY)
                .put(Favorites.SCREEN, item.screenId)
        })
    }

    /**
     * Update an item to the database in a specified container.
     */
    fun updateItemInDatabase(item: ItemInfo) {
        MODEL_EXECUTOR.execute(UpdateItemRunnable(item) {
            val writer = ContentWriter(mContext)
            item.onAddToDatabase(writer)
            writer
        })
    }

    /**
     * Add an item to the database in a specified container. Sets the container, screen, cellX and
     * cellY fields of the item. Also assigns an ID to the item.
     */
    fun addItemToDatabase(
        item: ItemInfo,
        container: Int, screenId: Int, cellX: Int, cellY: Int
    ) {
        updateItemInfoProps(item, container, screenId, cellX, cellY)

        val cr = mContext.contentResolver
        item.id = Settings.call(cr, Settings.METHOD_NEW_ITEM_ID)!!.getInt(Settings.EXTRA_VALUE)

        val verifier = ModelVerifier()
        val stackTrace = Throwable().stackTrace
        MODEL_EXECUTOR.execute {
            // Write the item on background thread, as some properties might have been updated in
            // the background.
            val writer = ContentWriter(mContext)
            item.onAddToDatabase(writer)
            writer.put(Favorites._ID, item.id)

            cr.insert(Favorites.CONTENT_URI, writer.getValues(mContext))

            synchronized(mBgDataModel) {
                checkItemInfoLocked(item.id, item, stackTrace)
                mBgDataModel.addItem(mContext, item, true)
                verifier.verifyModel()
            }
        }
    }

    /**
     * Removes the specified item from the database
     */
    fun deleteItemFromDatabase(item: ItemInfo) {
        deleteItemsFromDatabase(listOf(item))
    }

    /**
     * Removes all the items from the database matching {@param matcher}.
     */
    fun deleteItemsFromDatabase(matcher: ItemInfoMatcher) {
        deleteItemsFromDatabase(matcher.filterItemInfos(mBgDataModel.itemsIdMap))
    }

    /**
     * Removes the specified items from the database
     */
    fun deleteItemsFromDatabase(items: Collection<ItemInfo>) {
        val verifier = ModelVerifier()
        FileLog.d(
            TAG, "removing items from db " + items.stream().map { item ->
                if (item.targetComponent == null) ""
                else item.targetComponent!!.packageName
            }.collect(Collectors.joining(",")), Exception()
        )
        enqueueDeleteRunnable {
            for (item in items) {
                val uri = Favorites.getContentUri(item.id)
                mContext.contentResolver.delete(uri, null, null)

                mBgDataModel.removeItem(mContext, item)
                verifier.verifyModel()
            }
        }
    }

    /**
     * Remove the specified folder and all its contents from the database.
     */
    fun deleteFolderAndContentsFromDatabase(info: FolderInfo) {
        val verifier = ModelVerifier()

        enqueueDeleteRunnable {
            val cr = mContext.contentResolver
            cr.delete(
                LauncherSettings.Favorites.CONTENT_URI,
                LauncherSettings.Favorites.CONTAINER + "=" + info.id, null
            )
            mBgDataModel.removeItem(mContext, info.contents)
            info.contents.clear()

            cr.delete(LauncherSettings.Favorites.getContentUri(info.id), null, null)
            mBgDataModel.removeItem(mContext, info)
            verifier.verifyModel()
        }
    }

    /**
     * Deletes the widget info and the widget id.
     */
    fun deleteWidgetInfo(info: LauncherAppWidgetInfo, host: LauncherAppWidgetHost?) {
        if (host != null && !info.isCustomWidget && info.isWidgetIdAllocated) {
            // Deleting an app widget ID is a void call but writes to disk before returning
            // to the caller...
            enqueueDeleteRunnable { host.deleteAppWidgetId(info.appWidgetId) }
        }
        deleteItemFromDatabase(info)
    }

    /**
     * Delete operations tracked using [enqueueDeleteRunnable] will only be called
     * if [commitDelete] is called. Note that one of [commitDelete] or
     * [abortDelete] MUST be called after this method, or else all delete
     * operations will remain uncommitted indefinitely.
     */
    fun prepareToUndoDelete() {
        if (!mPreparingToUndo) {
            if (mDeleteRunnables.isNotEmpty() && BaseFlags.IS_DOGFOOD_BUILD) {
                throw IllegalStateException("There are still uncommitted delete operations!")
            }
            mDeleteRunnables.clear()
            mPreparingToUndo = true
        }
    }

    /**
     * If [prepareToUndoDelete] has been called, we store the Runnable to be run when
     * [commitDelete] is called (or abandoned if [abortDelete] is called).
     * Otherwise, we run the Runnable immediately.
     */
    private fun enqueueDeleteRunnable(r: Runnable) {
        if (mPreparingToUndo) {
            mDeleteRunnables.add(r)
        } else {
            MODEL_EXECUTOR.execute(r)
        }
    }

    fun commitDelete() {
        mPreparingToUndo = false
        for (runnable in mDeleteRunnables) {
            MODEL_EXECUTOR.execute(runnable)
        }
        mDeleteRunnables.clear()
    }

    fun abortDelete(pageToBindFirst: Int) {
        mPreparingToUndo = false
        mDeleteRunnables.clear()
        // We do a full reload here instead of just a rebind because Folders change their internal
        // state when dragging an item out, which clobbers the rebind unless we load from the DB.
        mModel.forceReload(pageToBindFirst)
    }

    private inner class UpdateItemRunnable(
        private val mItem: ItemInfo,
        private val mWriter: Supplier<ContentWriter>
    ) : UpdateItemBaseRunnable() {
        private val mItemId: Int = mItem.id

        override fun run() {
            val uri = Favorites.getContentUri(mItemId)
            mContext.contentResolver.update(
                uri, mWriter.get().getValues(mContext),
                null, null
            )
            updateItemArrays(mItem, mItemId)
        }
    }

    private inner class UpdateItemsRunnable(
        private val mItems: ArrayList<ItemInfo>,
        private val mValues: ArrayList<ContentValues>
    ) : UpdateItemBaseRunnable() {

        override fun run() {
            val ops = ArrayList<ContentProviderOperation>()
            val count = mItems.size
            for (i in 0 until count) {
                val item = mItems[i]
                val itemId = item.id
                val uri = Favorites.getContentUri(itemId)
                val values = mValues[i]

                ops.add(ContentProviderOperation.newUpdate(uri).withValues(values).build())
                updateItemArrays(item, itemId)
            }
            try {
                mContext.contentResolver.applyBatch(LauncherProvider.AUTHORITY, ops)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private abstract inner class UpdateItemBaseRunnable : Runnable {
        private val mStackTrace: Array<StackTraceElement> = Throwable().stackTrace
        private val mVerifier = ModelVerifier()

        protected fun updateItemArrays(item: ItemInfo, itemId: Int) {
            // Lock on mBgLock *after* the db operation
            synchronized(mBgDataModel) {
                checkItemInfoLocked(itemId, item, mStackTrace)

                if (item.container != Favorites.CONTAINER_DESKTOP &&
                    item.container != Favorites.CONTAINER_HOTSEAT
                ) {
                    // Item is in a folder, make sure this folder exists
                    if (!mBgDataModel.folders.containsKey(item.container)) {
                        // An items container is being set to a that of an item which is not in
                        // the list of Folders.
                        val msg = "item: " + item + " container being set to: " +
                                item.container + ", not in the list of folders"
                        Log.e(TAG, msg)
                    }
                }

                // Items are added/removed from the corresponding FolderInfo elsewhere, such
                // as in Workspace.onDrop. Here, we just add/remove them from the list of items
                // that are on the desktop, as appropriate
                val modelItem = mBgDataModel.itemsIdMap.get(itemId)
                if (modelItem != null &&
                    (modelItem.container == Favorites.CONTAINER_DESKTOP ||
                            modelItem.container == Favorites.CONTAINER_HOTSEAT)
                ) {
                    when (modelItem.itemType) {
                        Favorites.ITEM_TYPE_APPLICATION,
                        Favorites.ITEM_TYPE_SHORTCUT,
                        Favorites.ITEM_TYPE_DEEP_SHORTCUT,
                        Favorites.ITEM_TYPE_FOLDER ->
                            if (!mBgDataModel.workspaceItems.contains(modelItem)) {
                                mBgDataModel.workspaceItems.add(modelItem)
                            }
                        else -> {}
                    }
                } else {
                    mBgDataModel.workspaceItems.remove(modelItem)
                }
                mVerifier.verifyModel()
            }
        }
    }

    /**
     * Utility class to verify model updates are propagated properly to the callback.
     */
    inner class ModelVerifier internal constructor() {

        @JvmField
        internal val startId: Int = mBgDataModel.lastBindId

        internal fun verifyModel() {
            if (!mVerifyChanges || mModel.callback == null) {
                return
            }

            val executeId = mBgDataModel.lastBindId

            mUiHandler.post(Runnable {
                val currentId = mBgDataModel.lastBindId
                if (currentId > executeId) {
                    // Model was already bound after job was executed.
                    return@Runnable
                }
                if (executeId == startId) {
                    // Bound model has not changed during the job
                    return@Runnable
                }
                // Bound model was changed between submitting the job and executing the job
                val callbacks = mModel.callback
                callbacks?.rebindModel()
            })
        }
    }

    companion object {
        private const val TAG = "ModelWriter"
    }
}
