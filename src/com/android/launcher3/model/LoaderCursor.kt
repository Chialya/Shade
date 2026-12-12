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

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.Intent.ShortcutIconResource
import android.content.pm.LauncherActivityInfo
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.CursorWrapper
import android.graphics.BitmapFactory
import android.os.UserHandle
import android.provider.BaseColumns
import android.text.TextUtils
import android.util.Log
import android.util.LongSparseArray
import com.android.launcher3.AppInfo
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.ItemInfo
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherSettings
import com.android.launcher3.Utilities
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.Workspace
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.config.FeatureFlags
import com.android.launcher3.icons.IconCache
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.logging.FileLog
import com.android.launcher3.util.ContentWriter
import com.android.launcher3.util.GridOccupancy
import com.android.launcher3.util.IntArray
import com.android.launcher3.util.IntSparseArrayMap
import java.net.URISyntaxException
import java.security.InvalidParameterException

/**
 * Extension of [Cursor] with utility methods for workspace loading.
 */
open class LoaderCursor(c: Cursor, app: LauncherAppState) : CursorWrapper(c) {

    @JvmField
    val allUsers = LongSparseArray<UserHandle>()

    private val mContext: Context = app.context
    private val mPM: PackageManager
    private val mIconCache: IconCache = app.iconCache
    private val mIDP: InvariantDeviceProfile = app.invariantDeviceProfile

    private val itemsToRemove = IntArray()
    private val restoredRows = IntArray()
    private val occupied = IntSparseArrayMap<GridOccupancy>()

    private val iconPackageIndex: Int
    private val iconResourceIndex: Int
    private val iconIndex: Int
    @JvmField
    val titleIndex: Int

    private val idIndex: Int
    private val containerIndex: Int
    private val itemTypeIndex: Int
    private val screenIndex: Int
    private val cellXIndex: Int
    private val cellYIndex: Int
    private val profileIdIndex: Int
    private val restoredIndex: Int
    private val intentIndex: Int

    // Properties loaded per iteration
    @JvmField
    var serialNumber: Long = 0
    @JvmField
    var user: UserHandle? = null
    @JvmField
    var id = 0
    @JvmField
    var container = 0
    @JvmField
    var itemType = 0
    @JvmField
    var restoreFlag = 0

    init {
        mPM = mContext.packageManager

        // Init column indices
        iconIndex = getColumnIndexOrThrow(LauncherSettings.Favorites.ICON)
        iconPackageIndex = getColumnIndexOrThrow(LauncherSettings.Favorites.ICON_PACKAGE)
        iconResourceIndex = getColumnIndexOrThrow(LauncherSettings.Favorites.ICON_RESOURCE)
        titleIndex = getColumnIndexOrThrow(LauncherSettings.Favorites.TITLE)

        idIndex = getColumnIndexOrThrow(LauncherSettings.Favorites._ID)
        containerIndex = getColumnIndexOrThrow(LauncherSettings.Favorites.CONTAINER)
        itemTypeIndex = getColumnIndexOrThrow(LauncherSettings.Favorites.ITEM_TYPE)
        screenIndex = getColumnIndexOrThrow(LauncherSettings.Favorites.SCREEN)
        cellXIndex = getColumnIndexOrThrow(LauncherSettings.Favorites.CELLX)
        cellYIndex = getColumnIndexOrThrow(LauncherSettings.Favorites.CELLY)
        profileIdIndex = getColumnIndexOrThrow(LauncherSettings.Favorites.PROFILE_ID)
        restoredIndex = getColumnIndexOrThrow(LauncherSettings.Favorites.RESTORED)
        intentIndex = getColumnIndexOrThrow(LauncherSettings.Favorites.INTENT)
    }

    override fun moveToNext(): Boolean {
        val result = super.moveToNext()
        if (result) {
            // Load common properties.
            itemType = getInt(itemTypeIndex)
            container = getInt(containerIndex)
            id = getInt(idIndex)
            serialNumber = getInt(profileIdIndex).toLong()
            user = allUsers.get(serialNumber)
            restoreFlag = getInt(restoredIndex)
        }
        return result
    }

    fun parseIntent(): Intent? {
        val intentDescription = getString(intentIndex)
        return try {
            if (TextUtils.isEmpty(intentDescription))
                null
            else
                Intent.parseUri(intentDescription, 0)
        } catch (e: URISyntaxException) {
            Log.e(TAG, "Error parsing Intent")
            null
        }
    }

    fun loadSimpleWorkspaceItem(): WorkspaceItemInfo {
        val info = WorkspaceItemInfo()
        // Non-app shortcuts are only supported for current user.
        info.user = user!!
        info.itemType = itemType
        info.title = title
        // the fallback icon
        if (!loadIcon(info)) {
            info.applyFrom(mIconCache.getDefaultIcon(info.user!!))
        }

        // TODO: If there's an explicit component and we can't install that, delete it.

        return info
    }

    /**
     * Loads the icon from the cursor and updates the {@param info} if the icon is an app resource.
     */
    protected open fun loadIcon(info: WorkspaceItemInfo): Boolean {
        LauncherIcons.obtain(mContext).use { li ->
            return loadIcon(info, li)
        }
    }

    /**
     * Loads the icon from the cursor and updates the {@param info} if the icon is an app resource.
     */
    open fun loadIcon(info: WorkspaceItemInfo, li: LauncherIcons): Boolean {
        if (itemType == LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT) {
            val packageName = getString(iconPackageIndex)
            val resourceName = getString(iconResourceIndex)
            if (!TextUtils.isEmpty(packageName) || !TextUtils.isEmpty(resourceName)) {
                val iconResource = ShortcutIconResource()
                info.iconResource = iconResource
                iconResource.packageName = packageName
                iconResource.resourceName = resourceName
                val iconInfo = li.createIconBitmap(iconResource)
                if (iconInfo != null) {
                    info.applyFrom(iconInfo)
                    return true
                }
            }
        }

        // Failed to load from resource, try loading from DB.
        val data = getBlob(iconIndex)
        return try {
            info.applyFrom(li.createIconBitmap(BitmapFactory.decodeByteArray(data, 0, data.size)))
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode byte array for info $info", e)
            false
        }
    }

    /**
     * Returns the title or empty string
     */
    private val title: String
        get() {
            val title = getString(titleIndex)
            return if (TextUtils.isEmpty(title)) "" else Utilities.trim(title).toString()
        }

    /**
     * Make an WorkspaceItemInfo object for a restored application or shortcut item that points
     * to a package that is not yet installed on the system.
     */
    fun getRestoredItemInfo(intent: Intent?): WorkspaceItemInfo {
        val info = WorkspaceItemInfo()
        info.user = user!!
        info.intent = intent

        // the fallback icon
        if (!loadIcon(info)) {
            mIconCache.getTitleAndIcon(info, false /* useLowResIcon */)
        }

        if (hasRestoreFlag(WorkspaceItemInfo.FLAG_RESTORED_ICON)) {
            val title = title
            if (!TextUtils.isEmpty(title)) {
                info.title = Utilities.trim(title)
            }
        } else if (hasRestoreFlag(WorkspaceItemInfo.FLAG_AUTOINSTALL_ICON)) {
            if (TextUtils.isEmpty(info.title)) {
                info.title = title
            }
        } else {
            throw InvalidParameterException("Invalid restoreType $restoreFlag")
        }

        info.contentDescription = info.title?.let { mPM.getUserBadgedLabel(it, info.user) }
        info.itemType = itemType
        info.status = restoreFlag
        return info
    }

    /**
     * Make an WorkspaceItemInfo object for a shortcut that is an application.
     */
    fun getAppShortcutInfo(
        intent: Intent, allowMissingTarget: Boolean, useLowResIcon: Boolean
    ): WorkspaceItemInfo? {
        val user = user
        if (user == null) {
            Log.d(TAG, "Null user found in getShortcutInfo")
            return null
        }

        val componentName = intent.component
        if (componentName == null) {
            Log.d(TAG, "Missing component found in getShortcutInfo")
            return null
        }

        val newIntent = Intent(Intent.ACTION_MAIN, null)
        newIntent.addCategory(Intent.CATEGORY_LAUNCHER)
        newIntent.component = componentName
        val lai: LauncherActivityInfo? = LauncherAppsCompat.getInstance(mContext)
            .resolveActivity(newIntent, user)
        if (lai == null && !allowMissingTarget) {
            Log.d(TAG, "Missing activity found in getShortcutInfo: $componentName")
            return null
        }

        val info = WorkspaceItemInfo()
        info.itemType = LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
        info.user = user
        info.intent = newIntent

        mIconCache.getTitleAndIcon(info, lai, useLowResIcon)
        if (mIconCache.isDefaultIcon(info.iconBitmap, user)) {
            loadIcon(info)
        }

        if (lai != null) {
            AppInfo.updateRuntimeFlagsForActivityTarget(info, lai)
        }

        // from the db
        if (TextUtils.isEmpty(info.title)) {
            info.title = title
        }

        // fall back to the class name of the activity
        if (info.title == null) {
            info.title = componentName.className
        }

        info.contentDescription = info.title?.let { mPM.getUserBadgedLabel(it, info.user) }
        return info
    }

    /**
     * Returns a [ContentWriter] which can be used to update the current item.
     */
    fun updater(): ContentWriter {
        return ContentWriter(
            mContext, ContentWriter.CommitParams(
                BaseColumns._ID + "= ?", arrayOf(id.toString())
            )
        )
    }

    /**
     * Marks the current item for removal
     */
    fun markDeleted(reason: String) {
        FileLog.e(TAG, reason)
        itemsToRemove.add(id)
    }

    /**
     * Removes any items marked for removal.
     * @return true is any item was removed.
     */
    fun commitDeleted(): Boolean {
        if (itemsToRemove.size() > 0) {
            // Remove dead items
            mContext.contentResolver.delete(
                LauncherSettings.Favorites.CONTENT_URI,
                Utilities.createDbSelectionQuery(
                    LauncherSettings.Favorites._ID, itemsToRemove
                ), null
            )
            return true
        }
        return false
    }

    /**
     * Marks the current item as restored
     */
    fun markRestored() {
        if (restoreFlag != 0) {
            restoredRows.add(id)
            restoreFlag = 0
        }
    }

    fun hasRestoreFlag(flagMask: Int): Boolean {
        return (restoreFlag and flagMask) != 0
    }

    fun commitRestoredItems() {
        if (restoredRows.size() > 0) {
            // Update restored items that no longer require special handling
            val values = ContentValues()
            values.put(LauncherSettings.Favorites.RESTORED, 0)
            mContext.contentResolver.update(
                LauncherSettings.Favorites.CONTENT_URI, values,
                Utilities.createDbSelectionQuery(
                    LauncherSettings.Favorites._ID, restoredRows
                ), null
            )
        }
    }

    /**
     * Returns true is the item is on workspace or hotseat
     */
    val isOnWorkspaceOrHotseat: Boolean
        get() = container == LauncherSettings.Favorites.CONTAINER_DESKTOP ||
                container == LauncherSettings.Favorites.CONTAINER_HOTSEAT

    /**
     * Applies the following properties:
     * [ItemInfo.id]
     * [ItemInfo.container]
     * [ItemInfo.screenId]
     * [ItemInfo.cellX]
     * [ItemInfo.cellY]
     */
    fun applyCommonProperties(info: ItemInfo) {
        info.id = id
        info.container = container
        info.screenId = getInt(screenIndex)
        info.cellX = getInt(cellXIndex)
        info.cellY = getInt(cellYIndex)
    }

    /**
     * Adds the {@param info} to {@param dataModel} if it does not overlap with any other item,
     * otherwise marks it for deletion.
     */
    fun checkAndAddItem(info: ItemInfo, dataModel: BgDataModel) {
        if (checkItemPlacement(info)) {
            dataModel.addItem(mContext, info, false)
        } else {
            markDeleted("Item position overlap")
        }
    }

    /**
     * check & update map of what's occupied; used to discard overlapping/invalid items
     */
    protected open fun checkItemPlacement(item: ItemInfo): Boolean {
        val containerIndex = item.screenId
        if (item.container == LauncherSettings.Favorites.CONTAINER_HOTSEAT) {
            val hotseatOccupancy: GridOccupancy? =
                occupied.get(LauncherSettings.Favorites.CONTAINER_HOTSEAT)

            if (item.screenId >= mIDP.numHotseatIcons) {
                Log.e(
                    TAG, "Error loading shortcut " + item +
                            " into hotseat position " + item.screenId +
                            ", position out of bounds: (0 to " + (mIDP.numHotseatIcons - 1) +
                            ")"
                )
                return false
            }

            return if (hotseatOccupancy != null) {
                if (hotseatOccupancy.cells[item.screenId][0]) {
                    Log.e(
                        TAG, "Error loading shortcut into hotseat " + item +
                                " into position (" + item.screenId + ":" + item.cellX + "," +
                                item.cellY + ") already occupied"
                    )
                    false
                } else {
                    hotseatOccupancy.cells[item.screenId][0] = true
                    true
                }
            } else {
                val occupancy = GridOccupancy(mIDP.numHotseatIcons, 1)
                occupancy.cells[item.screenId][0] = true
                occupied.put(LauncherSettings.Favorites.CONTAINER_HOTSEAT, occupancy)
                true
            }
        } else if (item.container != LauncherSettings.Favorites.CONTAINER_DESKTOP) {
            // Skip further checking if it is not the hotseat or workspace container
            return true
        }

        val countX = mIDP.numColumns
        val countY = mIDP.numRows
        if (item.container == LauncherSettings.Favorites.CONTAINER_DESKTOP &&
            item.cellX < 0 || item.cellY < 0 ||
            item.cellX + item.spanX > countX || item.cellY + item.spanY > countY
        ) {
            Log.e(
                TAG, "Error loading shortcut " + item +
                        " into cell (" + containerIndex + "-" + item.screenId + ":" +
                        item.cellX + "," + item.cellY +
                        ") out of screen bounds ( " + countX + "x" + countY + ")"
            )
            return false
        }

        if (!occupied.containsKey(item.screenId)) {
            val screen = GridOccupancy(countX + 1, countY + 1)
            if (item.screenId == Workspace.FIRST_SCREEN_ID) {
                // Mark the first row as occupied (if the feature is enabled)
                // in order to account for the QSB.
                screen.markCells(0, 0, countX + 1, 1, FeatureFlags.QSB_ON_FIRST_SCREEN)
            }
            occupied.put(item.screenId, screen)
        }
        val occupancy = occupied.get(item.screenId)

        // Check if any workspace icons overlap with each other
        return if (occupancy.isRegionVacant(item.cellX, item.cellY, item.spanX, item.spanY)) {
            occupancy.markCells(item, true)
            true
        } else {
            Log.e(
                TAG, "Error loading shortcut " + item +
                        " into cell (" + containerIndex + "-" + item.screenId + ":" +
                        item.cellX + "," + item.cellX + "," + item.spanX + "," + item.spanY +
                        ") already occupied"
            )
            false
        }
    }

    companion object {
        private const val TAG = "LoaderCursor"
    }
}
