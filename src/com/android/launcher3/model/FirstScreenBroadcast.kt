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
package com.android.launcher3.model

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller.SessionInfo
import android.os.Process.myUserHandle
import android.util.Log
import com.android.launcher3.FolderInfo
import com.android.launcher3.ItemInfo
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.LauncherSettings
import com.android.launcher3.util.MultiHashMap
import com.android.launcher3.util.PackageUserKey

/**
 * Helper class to send broadcasts to package installers that have:
 * - Items on the first screen
 * - Items with an active install session
 *
 * The packages are broken down by: folder items, workspace items, hotseat items, and widgets.
 *
 * Package installers only receive data for items that they are installing.
 */
class FirstScreenBroadcast(sessionInfoForPackage: HashMap<PackageUserKey, SessionInfo>) {

    private val mPackagesForInstaller: MultiHashMap<String?, String?> =
        getPackagesForInstaller(sessionInfoForPackage)

    /**
     * @return Map where the key is the package name of the installer, and the value is a list
     * of packages with active sessions for that installer.
     */
    private fun getPackagesForInstaller(
        sessionInfoForPackage: HashMap<PackageUserKey, SessionInfo>
    ): MultiHashMap<String?, String?> {
        val packagesForInstaller = MultiHashMap<String?, String?>()
        for ((key, value) in sessionInfoForPackage) {
            if (myUserHandle() == key.mUser) {
                packagesForInstaller.addToList(value.installerPackageName, key.mPackageName)
            }
        }
        return packagesForInstaller
    }

    /**
     * Sends a broadcast to all package installers that have items with active sessions on the users
     * first screen.
     */
    fun sendBroadcasts(context: Context, firstScreenItems: List<ItemInfo>) {
        for ((key, value) in mPackagesForInstaller) {
            sendBroadcastToInstaller(context, key, value, firstScreenItems)
        }
    }

    /**
     * @param installerPackageName Package name of the package installer.
     * @param packages List of packages with active sessions for this package installer.
     * @param firstScreenItems List of items on the first screen.
     */
    private fun sendBroadcastToInstaller(
        context: Context, installerPackageName: String?,
        packages: List<String?>, firstScreenItems: List<ItemInfo>
    ) {
        val folderItems: MutableSet<String> = HashSet()
        val workspaceItems: MutableSet<String> = HashSet()
        val hotseatItems: MutableSet<String> = HashSet()
        val widgetItems: MutableSet<String> = HashSet()

        for (info in firstScreenItems) {
            if (info is FolderInfo) {
                var folderItemInfoPackage: String?
                for (folderItemInfo in info.contents) {
                    folderItemInfoPackage = getPackageName(folderItemInfo)
                    if (folderItemInfoPackage != null
                        && packages.contains(folderItemInfoPackage)
                    ) {
                        folderItems.add(folderItemInfoPackage)
                    }
                }
            }

            val packageName = getPackageName(info)
            if (packageName == null || !packages.contains(packageName)) {
                continue
            }
            if (info is LauncherAppWidgetInfo) {
                widgetItems.add(packageName)
            } else if (info.container == LauncherSettings.Favorites.CONTAINER_HOTSEAT) {
                hotseatItems.add(packageName)
            } else if (info.container == LauncherSettings.Favorites.CONTAINER_DESKTOP) {
                workspaceItems.add(packageName)
            }
        }

        if (DEBUG) {
            printList(installerPackageName, "Folder item", folderItems)
            printList(installerPackageName, "Workspace item", workspaceItems)
            printList(installerPackageName, "Hotseat item", hotseatItems)
            printList(installerPackageName, "Widget item", widgetItems)
        }

        context.sendBroadcast(
            Intent(ACTION_FIRST_SCREEN_ACTIVE_INSTALLS)
                .setPackage(installerPackageName)
                .putStringArrayListExtra(FOLDER_ITEM_EXTRA, ArrayList(folderItems))
                .putStringArrayListExtra(WORKSPACE_ITEM_EXTRA, ArrayList(workspaceItems))
                .putStringArrayListExtra(HOTSEAT_ITEM_EXTRA, ArrayList(hotseatItems))
                .putStringArrayListExtra(WIDGET_ITEM_EXTRA, ArrayList(widgetItems))
                .putExtra(
                    VERIFICATION_TOKEN_EXTRA, PendingIntent.getActivity(
                        context, 0,
                        Intent(), PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
        )
    }

    companion object {
        private const val TAG = "FirstScreenBroadcast"
        private const val DEBUG = false

        private const val ACTION_FIRST_SCREEN_ACTIVE_INSTALLS =
            "com.android.launcher3.action.FIRST_SCREEN_ACTIVE_INSTALLS"

        private const val FOLDER_ITEM_EXTRA = "folderItem"
        private const val WORKSPACE_ITEM_EXTRA = "workspaceItem"
        private const val HOTSEAT_ITEM_EXTRA = "hotseatItem"
        private const val WIDGET_ITEM_EXTRA = "widgetItem"

        private const val VERIFICATION_TOKEN_EXTRA = "verificationToken"

        private fun getPackageName(info: ItemInfo): String? {
            var packageName: String? = null
            if (info is LauncherAppWidgetInfo) {
                val providerName = info.providerName
                if (providerName != null) {
                    packageName = providerName.packageName
                }
            } else if (info.targetComponent != null) {
                packageName = info.targetComponent!!.packageName
            }
            return packageName
        }

        private fun printList(packageInstaller: String?, label: String, packages: Set<String>) {
            for (pkg in packages) {
                Log.d(TAG, "$packageInstaller:$label:$pkg")
            }
        }
    }
}
