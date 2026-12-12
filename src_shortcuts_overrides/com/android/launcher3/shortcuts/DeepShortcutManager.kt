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

package com.android.launcher3.shortcuts

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.LauncherApps.ShortcutQuery
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.UserHandle
import android.util.Log

/**
 * Performs operations related to deep shortcuts, such as querying for them, pinning them, etc.
 */
class DeepShortcutManager private constructor(context: Context) {

    private val mLauncherApps =
        context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps

    /**
     * Queries for the shortcuts with the package name and provided ids.
     *
     * This method is intended to get the full details for shortcuts when they are added or updated,
     * because we only get "key" fields in onShortcutsChanged().
     */
    fun queryForFullDetails(
        packageName: String?,
        shortcutIds: List<String>?, user: UserHandle
    ): QueryResult {
        return query(FLAG_GET_ALL, packageName, null, shortcutIds, user)
    }

    /**
     * Gets all the manifest and dynamic shortcuts associated with the given package and user,
     * to be displayed in the shortcuts container on long press.
     */
    fun queryForShortcutsContainer(activity: ComponentName?, user: UserHandle): QueryResult {
        if (activity == null) return QueryResult.FAILURE
        return query(ShortcutQuery.FLAG_MATCH_MANIFEST or ShortcutQuery.FLAG_MATCH_DYNAMIC,
                activity.packageName, activity, null, user)
    }

    /**
     * Removes the given shortcut from the current list of pinned shortcuts.
     * (Runs on background thread)
     */
    fun unpinShortcut(key: ShortcutKey) {
        val packageName = key.componentName.packageName
        val id = key.id
        val user = key.user
        val pinnedIds = extractIds(queryForPinnedShortcuts(packageName, user))
        pinnedIds.remove(id)
        try {
            mLauncherApps.pinShortcuts(packageName, pinnedIds, user)
        } catch (e: SecurityException) {
            Log.w(TAG, "Failed to unpin shortcut", e)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Failed to unpin shortcut", e)
        }
    }

    /**
     * Adds the given shortcut to the current list of pinned shortcuts.
     * (Runs on background thread)
     */
    fun pinShortcut(key: ShortcutKey) {
        val packageName = key.componentName.packageName
        val id = key.id
        val user = key.user
        val pinnedIds = extractIds(queryForPinnedShortcuts(packageName, user))
        pinnedIds.add(id)
        try {
            mLauncherApps.pinShortcuts(packageName, pinnedIds, user)
        } catch (e: SecurityException) {
            Log.w(TAG, "Failed to pin shortcut", e)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Failed to pin shortcut", e)
        }
    }

    fun startShortcut(
        packageName: String, id: String, sourceBounds: Rect?,
        startActivityOptions: Bundle?, user: UserHandle
    ) {
        try {
            mLauncherApps.startShortcut(packageName, id, sourceBounds,
                    startActivityOptions, user)
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to start shortcut", e)
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Failed to start shortcut", e)
        }
    }

    fun getShortcutIconDrawable(shortcutInfo: ShortcutInfo, density: Int): Drawable? {
        return try {
            mLauncherApps.getShortcutIconDrawable(shortcutInfo, density)
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to get shortcut icon", e)
            null
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Failed to get shortcut icon", e)
            null
        }
    }

    /**
     * Returns the id's of pinned shortcuts associated with the given package and user.
     *
     * If packageName is null, returns all pinned shortcuts regardless of package.
     */
    fun queryForPinnedShortcuts(packageName: String?, user: UserHandle): QueryResult {
        return queryForPinnedShortcuts(packageName, null, user)
    }

    fun queryForPinnedShortcuts(
        packageName: String?, shortcutIds: List<String>?,
        user: UserHandle
    ): QueryResult {
        return query(ShortcutQuery.FLAG_MATCH_PINNED, packageName, null, shortcutIds, user)
    }

    fun queryForAllShortcuts(user: UserHandle): QueryResult {
        return query(FLAG_GET_ALL, null, null, null, user)
    }

    /**
     * Query the system server for all the shortcuts matching the given parameters.
     * If packageName == null, we query for all shortcuts with the passed flags, regardless of app.
     *
     * TODO: Use the cache to optimize this so we don't make an RPC every time.
     */
    private fun query(
        flags: Int, packageName: String?, activity: ComponentName?,
        shortcutIds: List<String>?, user: UserHandle
    ): QueryResult {
        val q = ShortcutQuery()
        q.setQueryFlags(flags)
        if (packageName != null) {
            q.setPackage(packageName)
            q.setActivity(activity)
            q.setShortcutIds(shortcutIds)
        }
        return try {
            QueryResult(mLauncherApps.getShortcuts(q, user))
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to query for shortcuts", e)
            QueryResult.FAILURE
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Failed to query for shortcuts", e)
            QueryResult.FAILURE
        }
    }

    fun hasHostPermission(): Boolean {
        try {
            return mLauncherApps.hasShortcutHostPermission()
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to make shortcut manager call", e)
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Failed to make shortcut manager call", e)
        }
        return false
    }

    class QueryResult : ArrayList<ShortcutInfo> {

        private val mWasSuccess: Boolean

        internal constructor(result: List<ShortcutInfo>?) : super(result ?: emptyList()) {
            mWasSuccess = true
        }

        internal constructor() : super() {
            mWasSuccess = false
        }

        fun wasSuccess(): Boolean = mWasSuccess

        companion object {
            @JvmField
            internal val FAILURE = QueryResult()
        }
    }

    companion object {
        private const val TAG = "DeepShortcutManager"

        private const val FLAG_GET_ALL = ShortcutQuery.FLAG_MATCH_DYNAMIC or
                ShortcutQuery.FLAG_MATCH_MANIFEST or ShortcutQuery.FLAG_MATCH_PINNED

        private var sInstance: DeepShortcutManager? = null

        @JvmStatic
        fun getInstance(context: Context): DeepShortcutManager {
            return sInstance ?: DeepShortcutManager(context.applicationContext).also {
                sInstance = it
            }
        }

        private fun extractIds(shortcuts: List<ShortcutInfo>): MutableList<String> {
            val shortcutIds = ArrayList<String>(shortcuts.size)
            for (shortcut in shortcuts) {
                shortcutIds.add(shortcut.id)
            }
            return shortcutIds
        }
    }
}
