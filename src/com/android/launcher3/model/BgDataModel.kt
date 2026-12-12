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

import android.content.Context
import android.content.pm.ShortcutInfo
import android.os.UserHandle
import android.text.TextUtils
import android.util.Log
import com.android.launcher3.AppInfo
import com.android.launcher3.FolderInfo
import com.android.launcher3.InstallShortcutReceiver
import com.android.launcher3.ItemInfo
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.LauncherSettings
import com.android.launcher3.PromiseAppInfo
import com.android.launcher3.Workspace
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.config.FeatureFlags
import com.android.launcher3.shortcuts.DeepShortcutManager
import com.android.launcher3.shortcuts.ShortcutKey
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.IntArray
import com.android.launcher3.util.IntSet
import com.android.launcher3.util.IntSparseArrayMap
import com.android.launcher3.util.ItemInfoMatcher
import com.android.launcher3.util.ViewOnDrawExecutor
import com.android.launcher3.widget.WidgetListRowEntry
import java.io.FileDescriptor
import java.io.PrintWriter

/**
 * All the data stored in-memory and managed by the LauncherModel
 */
open class BgDataModel {

    /**
     * Map of all the ItemInfos (shortcuts, folders, and widgets) created by
     * LauncherModel to their ids
     */
    @JvmField
    val itemsIdMap = IntSparseArrayMap<ItemInfo>()

    /**
     * List of all the folders and shortcuts directly on the home screen (no widgets
     * or shortcuts within folders).
     */
    @JvmField
    val workspaceItems = ArrayList<ItemInfo>()

    /**
     * All LauncherAppWidgetInfo created by LauncherModel.
     */
    @JvmField
    val appWidgets = ArrayList<LauncherAppWidgetInfo>()

    /**
     * Map of id to FolderInfos of all the folders created by LauncherModel
     */
    @JvmField
    val folders = IntSparseArrayMap<FolderInfo>()

    /**
     * Map of ShortcutKey to the number of times it is pinned.
     */
    @JvmField
    val pinnedShortcutCounts: MutableMap<ShortcutKey, Int> = HashMap()

    /**
     * True if the launcher has permission to access deep shortcuts.
     */
    @JvmField
    var hasShortcutHostPermission = false

    /**
     * Maps all launcher activities to counts of their shortcuts.
     */
    @JvmField
    val deepShortcutMap = HashMap<ComponentKey, Int>()

    /**
     * Entire list of widgets.
     */
    @JvmField
    val widgetsModel = WidgetsModel()

    /**
     * Id when the model was last bound
     */
    @JvmField
    var lastBindId = 0

    /**
     * Clears all the data
     */
    @Synchronized
    open fun clear() {
        workspaceItems.clear()
        appWidgets.clear()
        folders.clear()
        itemsIdMap.clear()
        pinnedShortcutCounts.clear()
        deepShortcutMap.clear()
    }

    /**
     * Creates an array of valid workspace screens based on current items in the model.
     */
    @Synchronized
    open fun collectWorkspaceScreens(): IntArray {
        val screenSet = IntSet()
        for (item in itemsIdMap) {
            if (item.container == LauncherSettings.Favorites.CONTAINER_DESKTOP) {
                screenSet.add(item.screenId)
            }
        }
        if (FeatureFlags.QSB_ON_FIRST_SCREEN || screenSet.isEmpty()) {
            screenSet.add(Workspace.FIRST_SCREEN_ID)
        }
        return screenSet.array
    }

    @Synchronized
    open fun dump(
        prefix: String, fd: FileDescriptor?, writer: PrintWriter,
        args: Array<String>
    ) {
        writer.println(prefix + "Data Model:")
        writer.println("$prefix ---- workspace items ")
        for (i in workspaceItems.indices) {
            writer.println(prefix + '\t' + workspaceItems[i].toString())
        }
        writer.println("$prefix ---- appwidget items ")
        for (i in appWidgets.indices) {
            writer.println(prefix + '\t' + appWidgets[i].toString())
        }
        writer.println("$prefix ---- folder items ")
        for (i in 0 until folders.size()) {
            writer.println(prefix + '\t' + folders.valueAt(i).toString())
        }
        writer.println("$prefix ---- items id map ")
        for (i in 0 until itemsIdMap.size()) {
            writer.println(prefix + '\t' + itemsIdMap.valueAt(i).toString())
        }

        if (args.isNotEmpty() && TextUtils.equals(args[0], "--all")) {
            writer.println(prefix + "shortcut counts ")
            for (count in deepShortcutMap.values) {
                writer.print("$count, ")
            }
            writer.println()
        }
    }

    @Synchronized
    open fun removeItem(context: Context, vararg items: ItemInfo) {
        removeItem(context, items.asList())
    }

    @Synchronized
    open fun removeItem(context: Context, items: Iterable<ItemInfo>) {
        for (item in items) {
            when (item.itemType) {
                LauncherSettings.Favorites.ITEM_TYPE_FOLDER -> {
                    folders.remove(item.id)
                    if (BaseFlags.IS_DOGFOOD_BUILD) {
                        for (info in itemsIdMap) {
                            if (info.container == item.id) {
                                // We are deleting a folder which still contains items that
                                // think they are contained by that folder.
                                val msg = "deleting a folder (" + item + ") which still " +
                                        "contains items (" + info + ")"
                                Log.e(TAG, msg)
                            }
                        }
                    }
                    workspaceItems.remove(item)
                }
                LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT -> {
                    if (item.getIntent()!!.getPackage() != null) {
                        // Decrement pinned shortcut count
                        val pinnedShortcut = ShortcutKey.fromItemInfo(item)
                        var count = pinnedShortcutCounts[pinnedShortcut]
                        if (count != null) {
                            count--
                            pinnedShortcutCounts[pinnedShortcut] = count
                        }
                        if ((count == null || count == 0)
                            && !InstallShortcutReceiver.getPendingShortcuts(context)
                                .contains(pinnedShortcut)
                        ) {
                            DeepShortcutManager.getInstance(context).unpinShortcut(pinnedShortcut)
                        }
                    }
                    // Fall through.
                    workspaceItems.remove(item)
                }
                LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT -> workspaceItems.remove(item)
                LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET,
                LauncherSettings.Favorites.ITEM_TYPE_CUSTOM_APPWIDGET -> appWidgets.remove(item)
            }
            itemsIdMap.remove(item.id)
        }
    }

    @Synchronized
    open fun addItem(context: Context, item: ItemInfo, newItem: Boolean) {
        itemsIdMap.put(item.id, item)
        when (item.itemType) {
            LauncherSettings.Favorites.ITEM_TYPE_FOLDER -> {
                folders.put(item.id, item as FolderInfo)
                workspaceItems.add(item)
            }
            LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT -> {
                // Increment the count for the given shortcut
                val pinnedShortcut = ShortcutKey.fromItemInfo(item)
                val count = pinnedShortcutCounts.merge(pinnedShortcut, 1, Integer::sum)!!

                // Since this is a new item, pin the shortcut in the system server.
                if (newItem && count == 1) {
                    DeepShortcutManager.getInstance(context).pinShortcut(pinnedShortcut)
                }
                // Fall through
                addShortcutOrApp(item, newItem)
            }
            LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
            LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT -> addShortcutOrApp(item, newItem)
            LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET,
            LauncherSettings.Favorites.ITEM_TYPE_CUSTOM_APPWIDGET ->
                appWidgets.add(item as LauncherAppWidgetInfo)
        }
    }

    private fun addShortcutOrApp(item: ItemInfo, newItem: Boolean) {
        if (item.container == LauncherSettings.Favorites.CONTAINER_DESKTOP ||
            item.container == LauncherSettings.Favorites.CONTAINER_HOTSEAT
        ) {
            workspaceItems.add(item)
        } else {
            if (newItem) {
                if (!folders.containsKey(item.container)) {
                    // Adding an item to a folder that doesn't exist.
                    val msg = "adding item: " + item + " to a folder that " +
                            " doesn't exist"
                    Log.e(TAG, msg)
                }
            } else {
                findOrMakeFolder(item.container).add(item as WorkspaceItemInfo, false)
            }
        }
    }

    /**
     * Return an existing FolderInfo object if we have encountered this ID previously,
     * or make a new one.
     */
    @Synchronized
    open fun findOrMakeFolder(id: Int): FolderInfo {
        // See if a placeholder was created for us already
        var folderInfo = folders.get(id)
        if (folderInfo == null) {
            // No placeholder -- create a new instance
            folderInfo = FolderInfo()
            folders.put(id, folderInfo)
        }
        return folderInfo
    }

    /**
     * Clear all the deep shortcut counts for the given package, and re-add the new shortcut
     * counts.
     */
    @Synchronized
    open fun updateDeepShortcutCounts(
        packageName: String?, user: UserHandle, shortcuts: List<ShortcutInfo>
    ) {
        if (packageName != null) {
            val keysIter = deepShortcutMap.keys.iterator()
            while (keysIter.hasNext()) {
                val next = keysIter.next()
                if (next.componentName.packageName == packageName
                    && next.user == user
                ) {
                    keysIter.remove()
                }
            }
        }

        // Now add the new shortcuts to the map.
        for (shortcut in shortcuts) {
            val shouldShowInContainer = shortcut.isEnabled
                    && (shortcut.isDeclaredInManifest || shortcut.isDynamic)
            if (shouldShowInContainer) {
                val targetComponent = ComponentKey(shortcut.activity, shortcut.userHandle)

                val previousCount = deepShortcutMap[targetComponent]
                deepShortcutMap[targetComponent] = if (previousCount == null) 1 else previousCount + 1
            }
        }
    }

    interface Callbacks {
        fun rebindModel()

        val currentWorkspaceScreen: Int

        fun clearPendingBinds()
        fun startBinding()
        fun bindItems(shortcuts: MutableList<ItemInfo>, forceAnimateIcons: Boolean)
        fun bindScreens(orderedScreenIds: IntArray)
        fun finishFirstPageBind(executor: ViewOnDrawExecutor?)
        fun finishBindingItems(pageBoundFirst: Int)
        fun preAddApps()
        fun bindAppsAdded(
            newScreens: IntArray?,
            addNotAnimated: ArrayList<ItemInfo>?, addAnimated: ArrayList<ItemInfo>?
        )

        fun bindPromiseAppProgressUpdated(app: PromiseAppInfo)
        fun bindWorkspaceItemsChanged(updated: ArrayList<WorkspaceItemInfo>)
        fun bindWidgetsRestored(widgets: ArrayList<LauncherAppWidgetInfo>)
        fun bindRestoreItemsChange(updates: HashSet<ItemInfo>)
        fun bindWorkspaceComponentsRemoved(matcher: ItemInfoMatcher)
        fun bindAllWidgets(widgets: ArrayList<WidgetListRowEntry>)
        fun onPageBoundSynchronously(page: Int)
        fun executeOnNextDraw(executor: ViewOnDrawExecutor)
        fun bindDeepShortcutMap(deepShortcutMap: HashMap<ComponentKey, Int>)
        fun bindAllApplications(apps: Array<AppInfo>)
    }

    companion object {
        private const val TAG = "BgDataModel"
    }
}
