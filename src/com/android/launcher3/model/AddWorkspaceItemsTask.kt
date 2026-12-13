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
package com.android.launcher3.model

import android.content.Intent
import android.os.UserHandle
import android.util.LongSparseArray
import android.util.Pair
import com.android.launcher3.AppInfo
import com.android.launcher3.FolderInfo
import com.android.launcher3.ItemInfo
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.LauncherModel.CallbackTask
import com.android.launcher3.LauncherSettings
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.compat.PackageInstallerCompat
import com.android.launcher3.model.BgDataModel.Callbacks
import com.android.launcher3.util.GridOccupancy
import com.android.launcher3.util.IntArray
import com.android.launcher3.util.PackageManagerHelper

/**
 * Task to add auto-created workspace items.
 */
open class AddWorkspaceItemsTask
/**
 * @param itemList items to add on the workspace
 */
    (private val mItemList: List<Pair<ItemInfo, Any?>>) : BaseModelUpdateTask() {

    override fun execute(app: LauncherAppState, dataModel: BgDataModel, apps: AllAppsList) {
        if (mItemList.isEmpty()) {
            return
        }

        val addedItemsFinal = ArrayList<ItemInfo>()
        val addedWorkspaceScreensFinal = IntArray()

        synchronized(dataModel) {
            val workspaceScreens = dataModel.collectWorkspaceScreens()

            val filteredItems: MutableList<ItemInfo> = ArrayList()
            for (entry in mItemList) {
                var item: ItemInfo? = entry.first
                if (item!!.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPLICATION ||
                    item.itemType == LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT
                ) {
                    // Short-circuit this logic if the icon exists somewhere on the workspace
                    if (shortcutExists(dataModel, item.getIntent()!!, item.user)) {
                        continue
                    }

                    // b/139663018 Short-circuit this logic if the icon is a system app
                    if (PackageManagerHelper.isSystemApp(app.context, item.getIntent()!!)) {
                        continue
                    }
                }

                if (item.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPLICATION) {
                    if (item is AppInfo) {
                        item = item.makeWorkspaceItem()
                    }
                }
                if (item != null) {
                    filteredItems.add(item)
                }
            }

            val packageInstaller = PackageInstallerCompat.getInstance(app.context)
            val launcherApps = LauncherAppsCompat.getInstance(app.context)

            for (item in filteredItems) {
                // Find appropriate space for the item.
                val coords = findSpaceForItem(
                    app, dataModel, workspaceScreens,
                    addedWorkspaceScreensFinal, item.spanX, item.spanY
                )
                val screenId = coords[0]

                var itemInfo: ItemInfo
                if (item is WorkspaceItemInfo || item is FolderInfo ||
                    item is LauncherAppWidgetInfo
                ) {
                    itemInfo = item
                } else if (item is AppInfo) {
                    itemInfo = item.makeWorkspaceItem()
                } else {
                    throw RuntimeException("Unexpected info type")
                }

                if (item is WorkspaceItemInfo && item.isPromise) {
                    val packageName = item.targetComponent?.packageName ?: continue

                    val sessionInfo = packageInstaller.getActiveSessionInfo(
                        item.user,
                        packageName
                    )
                    val activities = launcherApps
                        .getActivityList(packageName, item.user)
                    val hasActivity = activities != null && activities.isNotEmpty()

                    if (sessionInfo == null) {
                        if (!hasActivity) {
                            // Session was cancelled, do not add.
                            continue
                        }
                    } else {
                        item.setInstallProgress(sessionInfo.progress.toInt())
                    }

                    if (hasActivity) {
                        // App was installed while launcher was in the background,
                        // or app was already installed for another user.
                        itemInfo = AppInfo(app.context, activities!![0], item.user)
                            .makeWorkspaceItem()

                        if (shortcutExists(dataModel, itemInfo.intent, itemInfo.user)) {
                            // We need this additional check here since we treat all auto added
                            // workspace items as promise icons. At this point we now have the
                            // correct intent to compare against existing workspace icons.
                            // Icon already exists on the workspace and should not be auto-added.
                            continue
                        }

                        val wii = itemInfo as WorkspaceItemInfo
                        wii.title = ""
                        wii.applyFrom(app.iconCache.getDefaultIcon(item.user))
                        app.iconCache.getTitleAndIcon(wii, itemInfo.usingLowResIcon())
                    }
                }

                // Add the shortcut to the db
                modelWriter.addItemToDatabase(
                    itemInfo,
                    LauncherSettings.Favorites.CONTAINER_DESKTOP, screenId,
                    coords[1], coords[2]
                )

                // Save the WorkspaceItemInfo for binding in the workspace
                addedItemsFinal.add(itemInfo)
            }
        }

        if (addedItemsFinal.isNotEmpty()) {
            scheduleCallbackTask(object : CallbackTask {
                override fun execute(callbacks: Callbacks) {
                    val addAnimated = ArrayList<ItemInfo>()
                    val addNotAnimated = ArrayList<ItemInfo>()
                    if (addedItemsFinal.isNotEmpty()) {
                        val info = addedItemsFinal[addedItemsFinal.size - 1]
                        val lastScreenId = info.screenId
                        for (i in addedItemsFinal) {
                            if (i.screenId == lastScreenId) {
                                addAnimated.add(i)
                            } else {
                                addNotAnimated.add(i)
                            }
                        }
                    }
                    callbacks.bindAppsAdded(
                        addedWorkspaceScreensFinal,
                        addNotAnimated, addAnimated
                    )
                }
            })
        }
    }

    /**
     * Returns true if the shortcuts already exists on the workspace. This must be called after
     * the workspace has been loaded. We identify a shortcut by its intent.
     */
    protected open fun shortcutExists(
        dataModel: BgDataModel,
        intent: Intent?,
        user: UserHandle
    ): Boolean {
        val compPkgName: String?
        val intentWithPkg: String
        val intentWithoutPkg: String
        if (intent == null) {
            // Skip items with null intents
            return true
        }
        if (intent.component != null) {
            // If component is not null, an intent with null package will produce
            // the same result and should also be a match.
            compPkgName = intent.component!!.packageName
            if (intent.getPackage() != null) {
                intentWithPkg = intent.toUri(0)
                intentWithoutPkg = Intent(intent).setPackage(null).toUri(0)
            } else {
                intentWithPkg = Intent(intent).setPackage(compPkgName).toUri(0)
                intentWithoutPkg = intent.toUri(0)
            }
        } else {
            compPkgName = null
            intentWithPkg = intent.toUri(0)
            intentWithoutPkg = intent.toUri(0)
        }

        val isLauncherAppTarget = PackageManagerHelper.isLauncherAppTarget(intent)
        synchronized(dataModel) {
            for (item in dataModel.itemsIdMap) {
                if (item is WorkspaceItemInfo) {
                    if (item.intent != null && item.user == user) {
                        val copyIntent = Intent(item.intent)
                        copyIntent.sourceBounds = intent.sourceBounds
                        val s = copyIntent.toUri(0)
                        if (intentWithPkg == s || intentWithoutPkg == s) {
                            return true
                        }

                        // checking for existing promise icon with same package name
                        if (isLauncherAppTarget
                            && item.isPromise
                            && item.hasStatusFlag(WorkspaceItemInfo.FLAG_AUTOINSTALL_ICON)
                            && item.targetComponent != null
                            && compPkgName != null
                            && compPkgName == item.targetComponent!!.packageName
                        ) {
                            return true
                        }
                    }
                }
            }
        }
        return false
    }

    /**
     * Find a position on the screen for the given size or adds a new screen.
     * @return screenId and the coordinates for the item in an int array of size 3.
     */
    protected open fun findSpaceForItem(
        app: LauncherAppState, dataModel: BgDataModel,
        workspaceScreens: IntArray, addedWorkspaceScreensFinal: IntArray, spanX: Int, spanY: Int
    ): kotlin.IntArray {
        val screenItems = LongSparseArray<ArrayList<ItemInfo>>()

        // Use sBgItemsIdMap as all the items are already loaded.
        synchronized(dataModel) {
            for (info in dataModel.itemsIdMap) {
                if (info.container == LauncherSettings.Favorites.CONTAINER_DESKTOP) {
                    var items = screenItems.get(info.screenId.toLong())
                    if (items == null) {
                        items = ArrayList()
                        screenItems.put(info.screenId.toLong(), items)
                    }
                    items.add(info)
                }
            }
        }

        // Find appropriate space for the item.
        var screenId = 0
        val cordinates = kotlin.IntArray(2)
        var found = false

        val screenCount = workspaceScreens.size()
        // First check the preferred screen.
        val preferredScreenIndex = if (workspaceScreens.isEmpty()) 0 else 1
        if (preferredScreenIndex < screenCount) {
            screenId = workspaceScreens.get(preferredScreenIndex)
            found = findNextAvailableIconSpaceInScreen(
                app, screenItems.get(screenId.toLong()), cordinates, spanX, spanY
            )
        }

        if (!found) {
            // Search on any of the screens starting from the first screen.
            for (screen in 1 until screenCount) {
                screenId = workspaceScreens.get(screen)
                if (findNextAvailableIconSpaceInScreen(
                        app, screenItems.get(screenId.toLong()), cordinates, spanX, spanY
                    )
                ) {
                    // We found a space for it
                    found = true
                    break
                }
            }
        }

        if (!found) {
            // Still no position found. Add a new screen to the end.
            screenId = LauncherSettings.Settings.call(
                app.context.contentResolver,
                LauncherSettings.Settings.METHOD_NEW_SCREEN_ID
            )!!
                .getInt(LauncherSettings.Settings.EXTRA_VALUE)

            // Save the screen id for binding in the workspace
            workspaceScreens.add(screenId)
            addedWorkspaceScreensFinal.add(screenId)

            // If we still can't find an empty space, then God help us all!!!
            if (!findNextAvailableIconSpaceInScreen(
                    app, screenItems.get(screenId.toLong()), cordinates, spanX, spanY
                )
            ) {
                throw RuntimeException("Can't find space to add the item")
            }
        }
        return intArrayOf(screenId, cordinates[0], cordinates[1])
    }

    private fun findNextAvailableIconSpaceInScreen(
        app: LauncherAppState, occupiedPos: ArrayList<ItemInfo>?,
        xy: kotlin.IntArray, spanX: Int, spanY: Int
    ): Boolean {
        val profile = app.invariantDeviceProfile

        val occupied = GridOccupancy(profile.numColumns, profile.numRows)
        if (occupiedPos != null) {
            for (r in occupiedPos) {
                occupied.markCells(r, true)
            }
        }
        return occupied.findVacantCell(xy, spanX, spanY)
    }
}
