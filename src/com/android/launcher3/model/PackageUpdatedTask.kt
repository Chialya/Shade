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

import com.android.launcher3.ItemInfoWithIcon
import android.content.ComponentName
import android.content.Context
import android.content.pm.ShortcutInfo
import android.os.UserHandle
import android.util.Log
import com.android.launcher3.InstallShortcutReceiver
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.WorkspaceItemInfo.Companion.FLAG_AUTOINSTALL_ICON
import com.android.launcher3.WorkspaceItemInfo.Companion.FLAG_RESTORED_ICON
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.icons.cache.BaseIconCache
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.logging.FileLog
import com.android.launcher3.shortcuts.DeepShortcutManager
import com.android.launcher3.testing.TestProtocol
import com.android.launcher3.util.FlagOp
import com.android.launcher3.util.IntSparseArrayMap
import com.android.launcher3.util.ItemInfoMatcher
import com.android.launcher3.util.PackageManagerHelper
import com.android.launcher3.util.PackageUserKey
import java.util.Arrays
import java.util.Collections

/**
 * Handles updates due to changes in package manager (app installed/updated/removed)
 * or when a user availability changes.
 */
class PackageUpdatedTask(
    private val mOp: Int,
    private val mUser: UserHandle,
    vararg packages: String
) : BaseModelUpdateTask() {

    private val mPackages: Array<out String> = packages

    override fun execute(app: LauncherAppState, dataModel: BgDataModel, appsList: AllAppsList) {
        if (TestProtocol.sDebugTracing) {
            Log.d(TestProtocol.APP_NOT_DISABLED, "PackageUpdatedTask: " + mOp + ", " +
                    Arrays.toString(mPackages))
        }
        val context = app.context
        val iconCache = app.iconCache

        val packages = mPackages
        val N = packages.size
        var flagOp = FlagOp.NO_OP
        val packageSet = HashSet<String>(packages.asList())
        var matcher = ItemInfoMatcher.ofPackages(packageSet, mUser)
        val removedComponents = HashSet<ComponentName>()

        fun removeUnavailable() {
            for (i in 0 until N) {
                if (DEBUG) Log.d(TAG, "mAllAppsList.removePackage " + packages[i])
                appsList.removePackage(packages[i], mUser)
                app.widgetCache.removePackage(packages[i], mUser)
            }
            flagOp = FlagOp.addFlag(ItemInfoWithIcon.FLAG_DISABLED_NOT_AVAILABLE)
        }

        when (mOp) {
            OP_ADD -> {
                for (i in 0 until N) {
                    if (DEBUG) Log.d(TAG, "mAllAppsList.addPackage " + packages[i])
                    iconCache.updateIconsForPkg(packages[i], mUser)
                    if (BaseFlags.LAUNCHER3_PROMISE_APPS_IN_ALL_APPS) {
                        appsList.removePackage(packages[i], mUser)
                    }
                    appsList.addPackage(context, packages[i], mUser)
                }
                flagOp = FlagOp.removeFlag(ItemInfoWithIcon.FLAG_DISABLED_NOT_AVAILABLE)
            }
            OP_UPDATE -> {
                appsList.trackRemoves { a -> removedComponents.add(a.componentName!!) }.use {
                    for (i in 0 until N) {
                        if (DEBUG) Log.d(TAG, "mAllAppsList.updatePackage " + packages[i])
                        iconCache.updateIconsForPkg(packages[i], mUser)
                        appsList.updatePackage(context, packages[i], mUser)
                        app.widgetCache.removePackage(packages[i], mUser)
                    }
                }
                // Since package was just updated, the target must be available now.
                flagOp = FlagOp.removeFlag(ItemInfoWithIcon.FLAG_DISABLED_NOT_AVAILABLE)
            }
            OP_REMOVE -> {
                for (i in 0 until N) {
                    FileLog.d(TAG, "Removing app icon" + packages[i])
                    iconCache.removeIconsForPkg(packages[i], mUser)
                }
                // Fall through
                removeUnavailable()
            }
            OP_UNAVAILABLE -> removeUnavailable()
            OP_SUSPEND, OP_UNSUSPEND -> {
                flagOp = if (mOp == OP_SUSPEND)
                    FlagOp.addFlag(ItemInfoWithIcon.FLAG_DISABLED_SUSPENDED)
                else
                    FlagOp.removeFlag(ItemInfoWithIcon.FLAG_DISABLED_SUSPENDED)
                if (DEBUG) Log.d(TAG, "mAllAppsList.(un)suspend $N")
                appsList.updateDisabledFlags(matcher, flagOp)
            }
            OP_USER_AVAILABILITY_CHANGE -> {
                flagOp = if (UserManagerCompat.getInstance(context).isQuietModeEnabled(mUser))
                    FlagOp.addFlag(ItemInfoWithIcon.FLAG_DISABLED_QUIET_USER)
                else
                    FlagOp.removeFlag(ItemInfoWithIcon.FLAG_DISABLED_QUIET_USER)
                // We want to update all packages for this user.
                matcher = ItemInfoMatcher.ofUser(mUser)
                appsList.updateDisabledFlags(matcher, flagOp)
            }
        }

        bindApplicationsIfNeeded()

        val removedShortcuts = IntSparseArrayMap<Boolean>()

        // Update shortcut infos
        if (mOp == OP_ADD || flagOp !== FlagOp.NO_OP) {
            val updatedWorkspaceItems = ArrayList<WorkspaceItemInfo>()
            val widgets = ArrayList<LauncherAppWidgetInfo>()

            // For system apps, package manager send OP_UPDATE when an app is enabled.
            val isNewApkAvailable = mOp == OP_ADD || mOp == OP_UPDATE
            synchronized(dataModel) {
                for (info in dataModel.itemsIdMap) {
                    if (info is WorkspaceItemInfo && mUser == info.user) {
                        val si = info
                        var infoUpdated = false
                        var shortcutUpdated = false

                        // Update shortcuts which use iconResource.
                        val iconResource = si.iconResource
                        if (iconResource != null
                                && packageSet.contains(iconResource.packageName)) {
                            val li = LauncherIcons.obtain(context)
                            val iconInfo = li.createIconBitmap(iconResource)
                            li.recycle()
                            if (iconInfo != null) {
                                si.applyFrom(iconInfo)
                                infoUpdated = true
                            }
                        }

                        val cn = si.targetComponent
                        if (cn != null && matcher.matches(si, cn)) {
                            val packageName = cn.packageName

                            if (si.hasStatusFlag(WorkspaceItemInfo.FLAG_SUPPORTS_WEB_UI)) {
                                removedShortcuts.put(si.id, false)
                                if (mOp == OP_REMOVE) {
                                    continue
                                }
                            }

                            if (si.isPromise && isNewApkAvailable) {
                                var isTargetValid = true
                                if (si.itemType == Favorites.ITEM_TYPE_DEEP_SHORTCUT) {
                                    val shortcut: List<ShortcutInfo> = DeepShortcutManager
                                            .getInstance(context).queryForPinnedShortcuts(
                                                    cn.packageName,
                                                    Arrays.asList(si.deepShortcutId), mUser)
                                    if (shortcut.isEmpty()) {
                                        isTargetValid = false
                                    } else {
                                        si.updateFromDeepShortcutInfo(shortcut[0], context)
                                        infoUpdated = true
                                    }
                                } else if (cn.className != BaseIconCache.EMPTY_CLASS_NAME) {
                                    isTargetValid = LauncherAppsCompat.getInstance(context)
                                            .isActivityEnabledForProfile(cn, mUser)
                                }
                                if (si.hasStatusFlag(FLAG_RESTORED_ICON or FLAG_AUTOINSTALL_ICON)) {
                                    if (updateWorkspaceItemIntent(context, si, packageName)) {
                                        infoUpdated = true
                                    } else if (si.hasPromiseIconUi()) {
                                        removedShortcuts.put(si.id, true)
                                        continue
                                    }
                                } else if (!isTargetValid) {
                                    removedShortcuts.put(si.id, true)
                                    FileLog.e(TAG, "Restored shortcut no longer valid "
                                            + si.intent)
                                    continue
                                } else {
                                    si.status = WorkspaceItemInfo.DEFAULT
                                    infoUpdated = true
                                }
                            } else if (isNewApkAvailable && removedComponents.contains(cn)) {
                                if (updateWorkspaceItemIntent(context, si, packageName)) {
                                    infoUpdated = true
                                }
                            }

                            if (isNewApkAvailable &&
                                    si.itemType == Favorites.ITEM_TYPE_APPLICATION) {
                                iconCache.getTitleAndIcon(si, si.usingLowResIcon())
                                infoUpdated = true
                            }

                            val oldRuntimeFlags = si.runtimeStatusFlags
                            si.runtimeStatusFlags = flagOp.apply(si.runtimeStatusFlags)
                            if (isNewApkAvailable &&
                                    si.itemType == Favorites.ITEM_TYPE_APPLICATION) {
                                // Archiviert-Zustand neu lesen (Wolken-Symbol)
                                val archived = try {
                                    context.packageManager.getApplicationInfo(packageName,
                                        android.content.pm.PackageManager.ApplicationInfoFlags.of(
                                            android.content.pm.PackageManager.MATCH_ARCHIVED_PACKAGES)
                                    ).isArchived
                                } catch (e: Exception) {
                                    false
                                }
                                si.runtimeStatusFlags = if (archived)
                                    si.runtimeStatusFlags or ItemInfoWithIcon.FLAG_ARCHIVED
                                else si.runtimeStatusFlags and ItemInfoWithIcon.FLAG_ARCHIVED.inv()
                            }
                            if (si.runtimeStatusFlags != oldRuntimeFlags) {
                                shortcutUpdated = true
                            }
                        }

                        if (infoUpdated || shortcutUpdated) {
                            updatedWorkspaceItems.add(si)
                        }
                        if (infoUpdated) {
                            modelWriter.updateItemInDatabase(si)
                        }
                    } else if (info is LauncherAppWidgetInfo && isNewApkAvailable) {
                        val widgetInfo = info
                        if (mUser == widgetInfo.user
                                && widgetInfo.hasRestoreFlag(LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY)
                                && packageSet.contains(widgetInfo.providerName!!.packageName)) {
                            widgetInfo.restoreStatus = widgetInfo.restoreStatus and
                                    LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY.inv() and
                                    LauncherAppWidgetInfo.FLAG_RESTORE_STARTED.inv()

                            // adding this flag ensures that launcher shows 'click to setup'
                            // if the widget has a config activity. In case there is no config
                            // activity, it will be marked as 'restored' during bind.
                            widgetInfo.restoreStatus =
                                    widgetInfo.restoreStatus or LauncherAppWidgetInfo.FLAG_UI_NOT_READY

                            widgets.add(widgetInfo)
                            modelWriter.updateItemInDatabase(widgetInfo)
                        }
                    }
                }
            }

            bindUpdatedWorkspaceItems(updatedWorkspaceItems)
            if (!removedShortcuts.isEmpty()) {
                deleteAndBindComponentsRemoved(ItemInfoMatcher.ofItemIds(removedShortcuts, false))
            }

            if (widgets.isNotEmpty()) {
                scheduleCallbackTask { c -> c.bindWidgetsRestored(widgets) }
            }
        }

        val removedPackages = HashSet<String>()
        if (mOp == OP_REMOVE) {
            // Mark all packages in the broadcast to be removed
            Collections.addAll(removedPackages, *packages)

            // No need to update the removedComponents as
            // removedPackages is a super-set of removedComponents
        } else if (mOp == OP_UPDATE) {
            // Mark disabled packages in the broadcast to be removed
            val launcherApps = LauncherAppsCompat.getInstance(context)
            for (i in 0 until N) {
                if (!launcherApps.isPackageEnabledForProfile(packages[i], mUser)) {
                    removedPackages.add(packages[i])
                }
            }
        }

        if (removedPackages.isNotEmpty() || removedComponents.isNotEmpty()) {
            val removeMatch = ItemInfoMatcher.ofPackages(removedPackages, mUser)
                    .or(ItemInfoMatcher.ofComponents(removedComponents, mUser))
                    .and(ItemInfoMatcher.ofItemIds(removedShortcuts, true))
            deleteAndBindComponentsRemoved(removeMatch)

            // Remove any queued items from the install queue
            InstallShortcutReceiver.removeFromInstallQueue(context, removedPackages, mUser)
        }

        if (mOp == OP_ADD) {
            // Load widgets for the new package. Changes due to app updates are handled through
            // AppWidgetHost events, this is just to initialize the long-press options.
            for (i in 0 until N) {
                dataModel.widgetsModel.update(app, PackageUserKey(packages[i], mUser))
            }
            bindUpdatedWidgets(dataModel)
        }
    }

    /**
     * Updates {@param si}'s intent to point to a new ComponentName.
     * @return Whether the shortcut intent was changed.
     */
    private fun updateWorkspaceItemIntent(
        context: Context,
        si: WorkspaceItemInfo, packageName: String
    ): Boolean {
        // Try to find the best match activity.
        val intent = PackageManagerHelper(context).getAppLaunchIntent(packageName, mUser)
        if (intent != null) {
            si.intent = intent
            si.status = WorkspaceItemInfo.DEFAULT
            return true
        }
        return false
    }

    companion object {
        private const val DEBUG = false
        private const val TAG = "PackageUpdatedTask"

        const val OP_NONE = 0
        const val OP_ADD = 1
        const val OP_UPDATE = 2
        const val OP_REMOVE = 3 // uninstalled
        const val OP_UNAVAILABLE = 4 // external media unmounted
        const val OP_SUSPEND = 5 // package suspended
        const val OP_UNSUSPEND = 6 // package unsuspended
        const val OP_USER_AVAILABILITY_CHANGE = 7 // user available/unavailable
    }
}
