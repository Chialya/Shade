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

import android.content.pm.PackageManager
import com.android.launcher3.ItemInfo
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherModel.CallbackTask
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.compat.PackageInstallerCompat
import com.android.launcher3.compat.PackageInstallerCompat.PackageInstallInfo
import com.android.launcher3.model.BgDataModel.Callbacks
import com.android.launcher3.util.InstantAppResolver

/**
 * Handles changes due to a sessions updates for a currently installing app.
 */
class PackageInstallStateChangedTask(private val mInstallInfo: PackageInstallInfo) :
    BaseModelUpdateTask() {

    override fun execute(app: LauncherAppState, dataModel: BgDataModel, apps: AllAppsList) {
        if (mInstallInfo.state == PackageInstallerCompat.STATUS_INSTALLED) {
            try {
                // For instant apps we do not get package-add. Use setting events to update
                // any pinned icons.
                val ai = app.context
                    .packageManager.getApplicationInfo(mInstallInfo.packageName, 0)
                if (InstantAppResolver.newInstance(app.context).isInstantApp(ai)) {
                    app.model.onPackageAdded(ai.packageName, mInstallInfo.user)
                }
            } catch (e: PackageManager.NameNotFoundException) {
                // Ignore
            }
            // Ignore install success events as they are handled by Package add events.
            return
        }

        synchronized(apps) {
            val updated = apps.updatePromiseInstallInfo(mInstallInfo)
            if (updated != null) {
                scheduleCallbackTask { c -> c.bindPromiseAppProgressUpdated(updated) }
            }
            bindApplicationsIfNeeded()
        }

        synchronized(dataModel) {
            val updates = HashSet<ItemInfo>()
            for (info in dataModel.itemsIdMap) {
                if (info is WorkspaceItemInfo) {
                    val cn = info.targetComponent
                    if (info.hasPromiseIconUi() && (cn != null)
                        && mInstallInfo.packageName == cn.packageName
                    ) {
                        info.setInstallProgress(mInstallInfo.progress)

                        if (mInstallInfo.state == PackageInstallerCompat.STATUS_FAILED) {
                            // Mark this info as broken.
                            info.status = info.status and
                                    WorkspaceItemInfo.FLAG_INSTALL_SESSION_ACTIVE.inv()
                        }
                        updates.add(info)
                    }
                }
            }

            for (widget in dataModel.appWidgets) {
                if (widget.providerName!!.packageName == mInstallInfo.packageName) {
                    widget.installProgress = mInstallInfo.progress
                    updates.add(widget)
                }
            }

            if (updates.isNotEmpty()) {
                scheduleCallbackTask(object : CallbackTask {
                    override fun execute(callbacks: Callbacks) {
                        callbacks.bindRestoreItemsChange(updates)
                    }
                })
            }
        }
    }
}
