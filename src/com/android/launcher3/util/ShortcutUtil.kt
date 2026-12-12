/*
 * Copyright (C) 2019 The Android Open Source Project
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
package com.android.launcher3.util

import com.android.launcher3.ItemInfo
import com.android.launcher3.LauncherSettings
import com.android.launcher3.Utilities
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.shortcuts.ShortcutKey

object ShortcutUtil {

    /**
     * Returns true when we should show shortcut menu for the item.
     */
    @JvmStatic
    fun supportsShortcuts(info: ItemInfo): Boolean {
        return isActive(info) && (isApp(info) || isPinnedShortcut(info))
    }

    /**
     * Returns true when we should show depp shortcuts in shortcut menu for the item.
     */
    @JvmStatic
    fun supportsDeepShortcuts(info: ItemInfo): Boolean {
        return isActive(info) && isApp(info)
    }

    /**
     * Returns the shortcut id if the item is a pinned shortcut.
     */
    @JvmStatic
    fun getShortcutIdIfPinnedShortcut(info: ItemInfo): String? {
        return if (isActive(info) && isPinnedShortcut(info))
            ShortcutKey.fromItemInfo(info).getId() else null
    }

    /**
     * Returns the person keys associated with the item. (Has no function right now.)
     */
    @JvmStatic
    fun getPersonKeysIfPinnedShortcut(info: ItemInfo): Array<String> {
        return if (isActive(info) && isPinnedShortcut(info))
            (info as WorkspaceItemInfo).getPersonKeys() else Utilities.EMPTY_STRING_ARRAY
    }

    /**
     * Returns true if the item is a deep shortcut.
     */
    @JvmStatic
    fun isDeepShortcut(info: ItemInfo): Boolean {
        return info.itemType == LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT &&
                info is WorkspaceItemInfo
    }

    private fun isActive(info: ItemInfo): Boolean {
        val isLoading = info is WorkspaceItemInfo && info.hasPromiseIconUi()
        return !isLoading && !info.isDisabled() && !BaseFlags.GO_DISABLE_WIDGETS
    }

    private fun isApp(info: ItemInfo): Boolean {
        return info.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
    }

    private fun isPinnedShortcut(info: ItemInfo): Boolean {
        return info.itemType == LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT &&
                info.container != ItemInfo.NO_ID &&
                info is WorkspaceItemInfo
    }
}
