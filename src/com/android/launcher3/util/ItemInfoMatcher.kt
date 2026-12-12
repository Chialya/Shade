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
package com.android.launcher3.util

import android.content.ComponentName
import android.os.UserHandle
import com.android.launcher3.FolderInfo
import com.android.launcher3.ItemInfo
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.shortcuts.ShortcutKey

/**
 * A utility class to check for [ItemInfo]
 */
fun interface ItemInfoMatcher {

    fun matches(info: ItemInfo, cn: ComponentName?): Boolean

    /**
     * Filters {@param infos} to those satisfying the [matches].
     */
    fun filterItemInfos(infos: Iterable<ItemInfo>): HashSet<ItemInfo> {
        val filtered = HashSet<ItemInfo>()
        for (i in infos) {
            if (i is WorkspaceItemInfo) {
                val cn = i.getTargetComponent()
                if (cn != null && matches(i, cn)) {
                    filtered.add(i)
                }
            } else if (i is FolderInfo) {
                for (s in i.contents) {
                    val cn = s.getTargetComponent()
                    if (cn != null && matches(s, cn)) {
                        filtered.add(s)
                    }
                }
            } else if (i is LauncherAppWidgetInfo) {
                val cn = i.providerName
                if (cn != null && matches(i, cn)) {
                    filtered.add(i)
                }
            }
        }
        return filtered
    }

    /**
     * Returns a new matcher with returns true if either this or {@param matcher} returns true.
     */
    fun or(matcher: ItemInfoMatcher): ItemInfoMatcher {
        return ItemInfoMatcher { info, cn -> matches(info, cn) || matcher.matches(info, cn) }
    }

    /**
     * Returns a new matcher with returns true if both this and {@param matcher} returns true.
     */
    fun and(matcher: ItemInfoMatcher): ItemInfoMatcher {
        return ItemInfoMatcher { info, cn -> matches(info, cn) && matcher.matches(info, cn) }
    }

    companion object {
        /**
         * Returns a new matcher which returns the opposite boolean value of the provided
         * {@param matcher}.
         */
        @JvmStatic
        fun not(matcher: ItemInfoMatcher): ItemInfoMatcher {
            return ItemInfoMatcher { info, cn -> !matcher.matches(info, cn) }
        }

        @JvmStatic
        fun ofUser(user: UserHandle?): ItemInfoMatcher {
            return ItemInfoMatcher { info, _ -> info.user == user }
        }

        @JvmStatic
        fun ofComponents(components: HashSet<ComponentName>, user: UserHandle?): ItemInfoMatcher {
            return ItemInfoMatcher { info, cn -> components.contains(cn) && info.user == user }
        }

        @JvmStatic
        fun ofPackages(packageNames: HashSet<String>, user: UserHandle?): ItemInfoMatcher {
            return ItemInfoMatcher { info, cn ->
                packageNames.contains(cn!!.packageName) && info.user == user
            }
        }

        @JvmStatic
        fun ofShortcutKeys(keys: HashSet<ShortcutKey>): ItemInfoMatcher {
            return ItemInfoMatcher { info, _ ->
                info.itemType == Favorites.ITEM_TYPE_DEEP_SHORTCUT &&
                        keys.contains(ShortcutKey.fromItemInfo(info))
            }
        }

        @JvmStatic
        fun ofItemIds(ids: IntSparseArrayMap<Boolean>, matchDefault: Boolean): ItemInfoMatcher {
            return ItemInfoMatcher { info, _ -> ids.get(info.id, matchDefault) }
        }
    }
}
