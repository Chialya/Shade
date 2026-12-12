/*
 * Copyright (C) 2018 The Android Open Source Project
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

package com.android.launcher3.icons.cache

import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteException
import android.os.SystemClock
import android.os.UserHandle
import android.text.TextUtils
import android.util.Log
import android.util.SparseBooleanArray
import com.android.launcher3.icons.cache.BaseIconCache.IconDB
import java.util.Stack

/**
 * Utility class to handle updating the Icon cache
 */
class IconCacheUpdateHandler internal constructor(private val mIconCache: BaseIconCache) {

    private val mPkgInfoMap = HashMap<String, PackageInfo>()

    private val mPackagesToIgnore = HashMap<UserHandle, Set<String>>()

    private val mItemsToDelete = SparseBooleanArray()
    private var mFilterMode = MODE_SET_INVALID_ITEMS

    init {
        // Remove all active icon update tasks.
        mIconCache.workerHandler.removeCallbacksAndMessages(ICON_UPDATE_TOKEN)

        createPackageInfoMap()
    }

    fun setPackagesToIgnore(userHandle: UserHandle, packages: Set<String>) {
        mPackagesToIgnore[userHandle] = packages
    }

    private fun createPackageInfoMap() {
        val pm = mIconCache.packageManager
        for (info in pm.getInstalledPackages(PackageManager.MATCH_UNINSTALLED_PACKAGES)) {
            mPkgInfoMap[info.packageName] = info
        }
    }

    /**
     * Updates the persistent DB, such that only entries corresponding to `apps` remain in
     * the DB and are updated.
     */
    fun <T> updateIcons(
        apps: List<T>, cachingLogic: CachingLogic<T>,
        onUpdateCallback: OnUpdateCallback
    ) {
        // Filter the list per user
        val userComponentMap = HashMap<UserHandle, HashMap<ComponentName, T>>()
        for (app in apps) {
            val userHandle = cachingLogic.getUser(app)
            val componentMap = userComponentMap.getOrPut(userHandle) { HashMap() }
            componentMap[cachingLogic.getComponent(app)] = app
        }

        for ((key, value) in userComponentMap) {
            updateIconsPerUser(key, value, cachingLogic, onUpdateCallback)
        }

        // From now on, clear every valid item from the global valid map.
        mFilterMode = MODE_CLEAR_VALID_ITEMS
    }

    /**
     * Updates the persistent DB, such that only entries corresponding to `componentMap` remain
     * in the DB and are updated.
     */
    private fun <T> updateIconsPerUser(
        user: UserHandle, componentMap: HashMap<ComponentName, T>,
        cachingLogic: CachingLogic<T>, onUpdateCallback: OnUpdateCallback
    ) {
        val ignorePackages: Set<String> = mPackagesToIgnore[user] ?: emptySet()
        val userSerial = mIconCache.serialNumberForUser(user)

        val appsToUpdate = Stack<T>()

        try {
            mIconCache.iconDb.query(
                    arrayOf(IconDB.COLUMN_ROWID, IconDB.COLUMN_COMPONENT,
                            IconDB.COLUMN_LAST_UPDATED, IconDB.COLUMN_VERSION,
                            IconDB.COLUMN_SYSTEM_STATE),
                    IconDB.COLUMN_USER + " = ? ",
                    arrayOf(userSerial.toString())).use { c ->

                val indexComponent = c.getColumnIndex(IconDB.COLUMN_COMPONENT)
                val indexLastUpdate = c.getColumnIndex(IconDB.COLUMN_LAST_UPDATED)
                val indexVersion = c.getColumnIndex(IconDB.COLUMN_VERSION)
                val rowIndex = c.getColumnIndex(IconDB.COLUMN_ROWID)
                val systemStateIndex = c.getColumnIndex(IconDB.COLUMN_SYSTEM_STATE)

                while (c.moveToNext()) {
                    val cn = c.getString(indexComponent)
                    val component = ComponentName.unflattenFromString(cn)!!
                    val info = mPkgInfoMap[component.packageName]

                    val rowId = c.getInt(rowIndex)
                    if (info == null) {
                        if (!ignorePackages.contains(component.packageName)) {
                            if (mFilterMode == MODE_SET_INVALID_ITEMS) {
                                mIconCache.remove(component, user)
                                mItemsToDelete.put(rowId, true)
                            }
                        }
                        continue
                    }
                    if ((info.applicationInfo!!.flags and ApplicationInfo.FLAG_IS_DATA_ONLY) != 0) {
                        // Application is not present
                        continue
                    }

                    val updateTime = c.getLong(indexLastUpdate)
                    val version = c.getLong(indexVersion)
                    val app = componentMap.remove(component)
                    if (version == info.longVersionCode && updateTime == info.lastUpdateTime &&
                            TextUtils.equals(c.getString(systemStateIndex),
                                    mIconCache.iconSystemState(info.packageName))) {

                        if (mFilterMode == MODE_CLEAR_VALID_ITEMS) {
                            mItemsToDelete.put(rowId, false)
                        }
                        continue
                    }

                    if (app == null) {
                        if (mFilterMode == MODE_SET_INVALID_ITEMS) {
                            mIconCache.remove(component, user)
                            mItemsToDelete.put(rowId, true)
                        }
                    } else {
                        appsToUpdate.add(app)
                    }
                }
            }
        } catch (e: SQLiteException) {
            Log.d(TAG, "Error reading icon cache", e)
            // Continue updating whatever we have read so far
        }

        // Insert remaining apps.
        if (componentMap.isNotEmpty() || appsToUpdate.isNotEmpty()) {
            val appsToAdd = Stack<T>()
            appsToAdd.addAll(componentMap.values)
            SerializedIconUpdateTask(userSerial, user, appsToAdd, appsToUpdate, cachingLogic,
                    onUpdateCallback).scheduleNext()
        }
    }

    /**
     * Commits all updates as part of the update handler to disk. Not more calls should be made
     * to this class after this.
     */
    fun finish() {
        // Commit all deletes
        var deleteCount = 0
        val queryBuilder = StringBuilder()
                .append(IconDB.COLUMN_ROWID)
                .append(" IN (")

        val count = mItemsToDelete.size()
        for (i in 0 until count) {
            if (mItemsToDelete.valueAt(i)) {
                if (deleteCount > 0) {
                    queryBuilder.append(", ")
                }
                queryBuilder.append(mItemsToDelete.keyAt(i))
                deleteCount++
            }
        }
        queryBuilder.append(')')

        if (deleteCount > 0) {
            mIconCache.iconDb.delete(queryBuilder.toString(), null)
        }
    }

    /**
     * A runnable that updates invalid icons and adds missing icons in the DB for the provided
     * LauncherActivityInfo list. Items are updated/added one at a time, so that the
     * worker thread doesn't get blocked.
     */
    private inner class SerializedIconUpdateTask<T>(
        private val mUserSerial: Long,
        private val mUserHandle: UserHandle,
        private val mAppsToAdd: Stack<T>,
        private val mAppsToUpdate: Stack<T>,
        private val mCachingLogic: CachingLogic<T>,
        private val mOnUpdateCallback: OnUpdateCallback
    ) : Runnable {

        private val mUpdatedPackages = HashSet<String>()

        override fun run() {
            if (mAppsToUpdate.isNotEmpty()) {
                val app = mAppsToUpdate.pop()
                val pkg = mCachingLogic.getComponent(app).packageName
                val info = mPkgInfoMap[pkg]!!

                mIconCache.addToDBAndMemCache(
                        app, mCachingLogic, info, mUserSerial, true /*replace existing*/)
                mUpdatedPackages.add(pkg)

                if (mAppsToUpdate.isEmpty() && mUpdatedPackages.isNotEmpty()) {
                    // No more app to update. Notify callback.
                    mOnUpdateCallback.onPackageIconsUpdated(mUpdatedPackages, mUserHandle)
                }

                // Let it run one more time.
                scheduleNext()
            } else if (mAppsToAdd.isNotEmpty()) {
                val app = mAppsToAdd.pop()
                val info = mPkgInfoMap[mCachingLogic.getComponent(app).packageName]
                // We do not check the mPkgInfoMap when generating the mAppsToAdd. Although every
                // app should have package info, this is not guaranteed by the api
                if (info != null) {
                    mIconCache.addToDBAndMemCache(app, mCachingLogic, info,
                            mUserSerial, false /*replace existing*/)
                }

                if (mAppsToAdd.isNotEmpty()) {
                    scheduleNext()
                }
            }
        }

        fun scheduleNext() {
            mIconCache.workerHandler.postAtTime(this, ICON_UPDATE_TOKEN,
                    SystemClock.uptimeMillis() + 1)
        }
    }

    fun interface OnUpdateCallback {
        fun onPackageIconsUpdated(updatedPackages: HashSet<String>, user: UserHandle)
    }

    companion object {
        private const val TAG = "IconCacheUpdateHandler"

        /**
         * In this mode, all invalid icons are marked as to-be-deleted in [mItemsToDelete].
         * This mode is used for the first run.
         */
        private const val MODE_SET_INVALID_ITEMS = true

        /**
         * In this mode, any valid icon is removed from [mItemsToDelete]. This is used for all
         * subsequent runs, which essentially acts as set-union of all valid items.
         */
        private const val MODE_CLEAR_VALID_ITEMS = false

        private val ICON_UPDATE_TOKEN = Any()
    }
}
