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

import android.os.UserHandle
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherSettings
import com.android.launcher3.WorkspaceItemInfo

/**
 * Handles changes due to cache updates.
 */
class CacheDataUpdatedTask(
    private val mOp: Int,
    private val mUser: UserHandle,
    private val mPackages: HashSet<String>
) : BaseModelUpdateTask() {

    override fun execute(app: LauncherAppState, dataModel: BgDataModel, apps: AllAppsList) {
        val iconCache = app.iconCache

        val updatedShortcuts = ArrayList<WorkspaceItemInfo>()

        synchronized(dataModel) {
            for (info in dataModel.itemsIdMap) {
                if (info is WorkspaceItemInfo && mUser == info.user) {
                    val cn = info.targetComponent
                    if (info.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
                        && isValidShortcut(info) && cn != null
                        && mPackages.contains(cn.packageName)
                    ) {
                        iconCache.getTitleAndIcon(info, info.usingLowResIcon())
                        updatedShortcuts.add(info)
                    }
                }
            }
            apps.updateIconsAndLabels(mPackages, mUser)
        }
        bindUpdatedWorkspaceItems(updatedShortcuts)
        bindApplicationsIfNeeded()
    }

    fun isValidShortcut(si: WorkspaceItemInfo): Boolean {
        return when (mOp) {
            OP_CACHE_UPDATE -> true
            OP_SESSION_UPDATE -> si.hasPromiseIconUi()
            else -> false
        }
    }

    companion object {
        const val OP_CACHE_UPDATE = 1
        const val OP_SESSION_UPDATE = 2
    }
}
