/*
 * Copyright (C) 2017 The Android Open Source Project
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

import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherActivityInfo
import android.content.pm.PackageInstaller.SessionInfo
import android.content.pm.ShortcutInfo
import android.os.Process
import android.os.UserHandle
import android.text.TextUtils
import android.util.Log
import android.util.LongSparseArray
import com.android.launcher3.AppInfo
import com.android.launcher3.InstallShortcutReceiver
import com.android.launcher3.ItemInfo
import com.android.launcher3.ItemInfoWithIcon
import com.android.launcher3.ItemInfoWithIcon.Companion.FLAG_DISABLED_LOCKED_USER
import com.android.launcher3.ItemInfoWithIcon.Companion.FLAG_DISABLED_SAFEMODE
import com.android.launcher3.ItemInfoWithIcon.Companion.FLAG_DISABLED_SUSPENDED
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.LauncherSettings
import com.android.launcher3.Utilities
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.compat.AppWidgetManagerCompat
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.compat.PackageInstallerCompat
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.folder.Folder
import com.android.launcher3.folder.FolderGridOrganizer
import com.android.launcher3.icons.ComponentWithLabel
import com.android.launcher3.icons.ComponentWithLabel.ComponentCachingLogic
import com.android.launcher3.icons.IconCache
import com.android.launcher3.icons.LauncherActivityCachingLogic
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.icons.cache.IconCacheUpdateHandler
import com.android.launcher3.logging.FileLog
import com.android.launcher3.provider.ImportDataTask
import com.android.launcher3.qsb.QsbContainerView
import com.android.launcher3.shortcuts.DeepShortcutManager
import com.android.launcher3.shortcuts.ShortcutKey
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.IOUtils
import com.android.launcher3.util.MultiHashMap
import com.android.launcher3.util.PackageManagerHelper
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.util.TraceHelper
import java.util.Collections
import java.util.concurrent.CancellationException
import java.util.function.Supplier

/**
 * Runnable for the thread that loads the contents of the launcher:
 * - workspace icons
 * - widgets
 * - all apps icons
 * - deep shortcuts within apps
 */
class LoaderTask(
    private val mApp: LauncherAppState,
    private val mBgAllAppsList: AllAppsList,
    private val mBgDataModel: BgDataModel,
    private val mResults: LoaderResults
) : Runnable {

    private var mFirstScreenBroadcast: FirstScreenBroadcast? = null

    private val mLauncherApps: LauncherAppsCompat = LauncherAppsCompat.getInstance(mApp.context)
    private val mUserManager: UserManagerCompat = UserManagerCompat.getInstance(mApp.context)
    private val mShortcutManager: DeepShortcutManager = DeepShortcutManager.getInstance(mApp.context)
    private val mPackageInstaller: PackageInstallerCompat =
        PackageInstallerCompat.getInstance(mApp.context)
    private val mAppWidgetManager: AppWidgetManagerCompat =
        AppWidgetManagerCompat.getInstance(mApp.context)
    private val mIconCache: IconCache = mApp.iconCache

    private var mStopped = false

    @Synchronized
    protected fun waitForIdle() {
        // Wait until the either we're stopped or the other threads are done.
        // This way we don't start loading all apps until the workspace has settled
        // down.
        val idleLock = mResults.newIdleLock(this)
        // Just in case mFlushingWorkerThread changes but we aren't woken up,
        // wait no longer than 1sec at a time
        while (!mStopped && idleLock.awaitLocked(1000));
    }

    @Synchronized
    @Throws(CancellationException::class)
    private fun verifyNotStopped() {
        if (mStopped) {
            throw CancellationException("Loader stopped")
        }
    }

    private fun sendFirstScreenActiveInstallsBroadcast() {
        val firstScreenItems = ArrayList<ItemInfo>()

        val allItems = ArrayList<ItemInfo>()
        synchronized(mBgDataModel) {
            allItems.addAll(mBgDataModel.workspaceItems)
            allItems.addAll(mBgDataModel.appWidgets)
        }
        // Screen set is never empty
        val firstScreen = mBgDataModel.collectWorkspaceScreens().get(0)

        BaseLoaderResults.filterCurrentWorkspaceItems(
            firstScreen, allItems, firstScreenItems,
            ArrayList() /* otherScreenItems are ignored */
        )
        mFirstScreenBroadcast!!.sendBroadcasts(mApp.context, firstScreenItems)
    }

    override fun run() {
        synchronized(this) {
            // Skip fast if we are already stopped.
            if (mStopped) {
                return
            }
        }

        TraceHelper.beginSection(TAG)
        try {
            mApp.model.beginLoader(this).use { transaction ->
                TraceHelper.partitionSection(TAG, "step 1.1: loading workspace")
                loadWorkspace()

                verifyNotStopped()
                TraceHelper.partitionSection(TAG, "step 1.2: bind workspace workspace")
                mResults.bindWorkspace()

                // Notify the installer packages of packages with active installs on the first screen.
                TraceHelper.partitionSection(TAG, "step 1.3: send first screen broadcast")
                sendFirstScreenActiveInstallsBroadcast()

                // Take a break
                TraceHelper.partitionSection(TAG, "step 1 completed, wait for idle")
                waitForIdle()
                verifyNotStopped()

                // second step
                TraceHelper.partitionSection(TAG, "step 2.1: loading all apps")
                val allActivityList = loadAllApps()

                TraceHelper.partitionSection(TAG, "step 2.2: Binding all apps")
                verifyNotStopped()
                mResults.bindAllApps()

                verifyNotStopped()
                TraceHelper.partitionSection(TAG, "step 2.3: Update icon cache")
                val updateHandler = mIconCache.getUpdateHandler()
                setIgnorePackages(updateHandler)
                val model = mApp.model
                updateHandler.updateIcons(
                    allActivityList,
                    LauncherActivityCachingLogic.newInstance(mApp.context),
                    IconCacheUpdateHandler.OnUpdateCallback { p, u -> model.onPackageIconsUpdated(p, u) }
                )

                // Take a break
                TraceHelper.partitionSection(TAG, "step 2 completed, wait for idle")
                waitForIdle()
                verifyNotStopped()

                // third step
                TraceHelper.partitionSection(TAG, "step 3.1: loading deep shortcuts")
                loadDeepShortcuts()

                verifyNotStopped()
                TraceHelper.partitionSection(TAG, "step 3.2: bind deep shortcuts")
                mResults.bindDeepShortcuts()

                // Take a break
                TraceHelper.partitionSection(TAG, "step 3 completed, wait for idle")
                waitForIdle()
                verifyNotStopped()

                // fourth step
                TraceHelper.partitionSection(TAG, "step 4.1: loading widgets")
                val allWidgetsList: List<ComponentWithLabel> =
                    mBgDataModel.widgetsModel.update(mApp, null)

                verifyNotStopped()
                TraceHelper.partitionSection(TAG, "step 4.2: Binding widgets")
                mResults.bindWidgets()

                verifyNotStopped()

                TraceHelper.partitionSection(TAG, "step 4.3: save widgets in icon cache")
                updateHandler.updateIcons(
                    allWidgetsList, ComponentCachingLogic(mApp.context, true),
                    IconCacheUpdateHandler.OnUpdateCallback { p, u -> model.onWidgetLabelsUpdated(p, u) }
                )

                verifyNotStopped()
                TraceHelper.partitionSection(TAG, "step 5: Finish icon cache update")
                updateHandler.finish()

                transaction.commit()
            }
        } catch (e: CancellationException) {
            // Loader stopped, ignore
            TraceHelper.partitionSection(TAG, "Cancelled")
        }
        TraceHelper.endSection(TAG)
    }

    @Synchronized
    fun stopLocked() {
        mStopped = true
        (this as Object).notify()
    }

    private fun loadWorkspace() {
        val context = mApp.context
        val contentResolver = context.contentResolver
        val pmHelper = PackageManagerHelper(context)
        val isSafeMode = pmHelper.isSafeMode
        val isSdCardReady = Utilities.isBootCompleted()
        val pendingPackages = MultiHashMap<UserHandle, String>()

        var clearDb = false
        try {
            ImportDataTask.performImportIfPossible(context)
        } catch (e: Exception) {
            // Migration failed. Clear workspace.
            clearDb = true
        }

        if (!clearDb && !GridSizeMigrationTask.migrateGridIfNeeded(context)) {
            // Migration failed. Clear workspace.
            clearDb = true
        }

        if (clearDb) {
            Log.d(TAG, "loadWorkspace: resetting launcher database")
            LauncherSettings.Settings.call(
                contentResolver,
                LauncherSettings.Settings.METHOD_CREATE_EMPTY_DB
            )
        }

        Log.d(TAG, "loadWorkspace: loading default favorites")
        LauncherSettings.Settings.call(
            contentResolver,
            LauncherSettings.Settings.METHOD_LOAD_DEFAULT_FAVORITES
        )

        synchronized(mBgDataModel) {
            mBgDataModel.clear()

            val installingPkgs: HashMap<PackageUserKey, SessionInfo> =
                mPackageInstaller.updateAndGetActiveSessionCache()
            val tempPackageKey = PackageUserKey(null, null)
            mFirstScreenBroadcast = FirstScreenBroadcast(installingPkgs)

            val shortcutKeyToPinnedShortcuts: MutableMap<ShortcutKey, ShortcutInfo> = HashMap()
            val c = LoaderCursor(
                contentResolver.query(
                    LauncherSettings.Favorites.CONTENT_URI, null, null, null, null
                )!!, mApp
            )

            var widgetProvidersMap: HashMap<ComponentKey, AppWidgetProviderInfo>? = null

            try {
                val appWidgetIdIndex = c.getColumnIndexOrThrow(
                    LauncherSettings.Favorites.APPWIDGET_ID
                )
                val appWidgetProviderIndex = c.getColumnIndexOrThrow(
                    LauncherSettings.Favorites.APPWIDGET_PROVIDER
                )
                val spanXIndex = c.getColumnIndexOrThrow(LauncherSettings.Favorites.SPANX)
                val spanYIndex = c.getColumnIndexOrThrow(LauncherSettings.Favorites.SPANY)
                val rankIndex = c.getColumnIndexOrThrow(LauncherSettings.Favorites.RANK)
                val optionsIndex = c.getColumnIndexOrThrow(LauncherSettings.Favorites.OPTIONS)

                val allUsers: LongSparseArray<UserHandle> = c.allUsers
                val quietMode = LongSparseArray<Boolean>()
                val unlockedUsers = LongSparseArray<Boolean>()
                for (user in mUserManager.userProfiles) {
                    val serialNo = mUserManager.getSerialNumberForUser(user)
                    allUsers.put(serialNo, user)
                    quietMode.put(serialNo, mUserManager.isQuietModeEnabled(user))

                    var userUnlocked = mUserManager.isUserUnlocked(user)

                    // We can only query for shortcuts when the user is unlocked.
                    if (userUnlocked) {
                        val pinnedShortcuts = mShortcutManager.queryForPinnedShortcuts(null, user)
                        if (pinnedShortcuts.wasSuccess()) {
                            for (shortcut in pinnedShortcuts) {
                                shortcutKeyToPinnedShortcuts[ShortcutKey.fromInfo(shortcut)] =
                                    shortcut
                            }
                        } else {
                            // Shortcut manager can fail due to some race condition when the
                            // lock state changes too frequently. For the purpose of the loading
                            // shortcuts, consider the user is still locked.
                            userUnlocked = false
                        }
                    }
                    unlockedUsers.put(serialNo, userUnlocked)
                }

                while (!mStopped && c.moveToNext()) {
                    try {
                        val user = c.user
                        if (user == null) {
                            // User has been deleted, remove the item.
                            c.markDeleted("User has been deleted")
                            continue
                        }

                        var allowMissingTarget = false
                        when (c.itemType) {
                            LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT,
                            LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                            LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT -> {
                                var intent = c.parseIntent()
                                if (intent == null) {
                                    c.markDeleted("Invalid or null intent")
                                    continue
                                }

                                var disabledState = if (quietMode.get(c.serialNumber))
                                    ItemInfoWithIcon.FLAG_DISABLED_QUIET_USER else 0
                                var cn: ComponentName? = intent.component
                                val targetPkg: String? =
                                    if (cn == null) intent.getPackage() else cn.packageName

                                if (allUsers.indexOfValue(user) < 0) {
                                    if (c.itemType == LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT) {
                                        c.markDeleted("Legacy shortcuts are only allowed for current users")
                                        continue
                                    } else if (c.restoreFlag != 0) {
                                        // Don't restore items for other profiles.
                                        c.markDeleted("Restore from other profiles not supported")
                                        continue
                                    }
                                }
                                if (TextUtils.isEmpty(targetPkg) &&
                                    c.itemType != LauncherSettings.Favorites.ITEM_TYPE_SHORTCUT
                                ) {
                                    c.markDeleted("Only legacy shortcuts can have null package")
                                    continue
                                }

                                // If there is no target package, its an implicit intent
                                // (legacy shortcut) which is always valid
                                var validTarget = TextUtils.isEmpty(targetPkg) ||
                                        mLauncherApps.isPackageEnabledForProfile(targetPkg, user)

                                // If it's a deep shortcut, we'll use pinned shortcuts to restore it
                                if (cn != null && validTarget && c.itemType
                                    != LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
                                ) {
                                    // If the apk is present and the shortcut points to a specific
                                    // component.

                                    // If the component is already present
                                    if (mLauncherApps.isActivityEnabledForProfile(cn, user)) {
                                        // no special handling necessary for this item
                                        c.markRestored()
                                    } else {
                                        // Gracefully try to find a fallback activity.
                                        intent = pmHelper.getAppLaunchIntent(targetPkg, user)
                                        if (intent != null) {
                                            c.restoreFlag = 0
                                            c.updater().put(
                                                LauncherSettings.Favorites.INTENT,
                                                intent.toUri(0)
                                            ).commit()
                                            cn = intent.component
                                        } else {
                                            c.markDeleted("Unable to find a launch target")
                                            continue
                                        }
                                    }
                                }
                                // else if cn == null => can't infer much, leave it
                                // else if !validPkg => could be restored icon or missing sd-card

                                if (!TextUtils.isEmpty(targetPkg) && !validTarget) {
                                    // Points to a valid app (superset of cn != null) but the apk
                                    // is not available.

                                    if (c.restoreFlag != 0) {
                                        // Package is not yet available but might be
                                        // installed later.
                                        FileLog.d(TAG, "package not yet restored: $targetPkg")

                                        tempPackageKey.update(targetPkg, user)
                                        if (c.hasRestoreFlag(WorkspaceItemInfo.FLAG_RESTORE_STARTED)) {
                                            // Restore has started once.
                                        } else if (installingPkgs.containsKey(tempPackageKey)) {
                                            // App restore has started. Update the flag
                                            c.restoreFlag =
                                                c.restoreFlag or WorkspaceItemInfo.FLAG_RESTORE_STARTED
                                            c.updater().put(
                                                LauncherSettings.Favorites.RESTORED,
                                                c.restoreFlag
                                            ).commit()
                                        } else {
                                            c.markDeleted("Unrestored app removed: $targetPkg")
                                            continue
                                        }
                                    } else if (pmHelper.isAppOnSdcard(targetPkg, user)) {
                                        // Package is present but not available.
                                        disabledState = disabledState or
                                                ItemInfoWithIcon.FLAG_DISABLED_NOT_AVAILABLE
                                        // Add the icon on the workspace anyway.
                                        allowMissingTarget = true
                                    } else if (!isSdCardReady) {
                                        // SdCard is not ready yet. Package might get available,
                                        // once it is ready.
                                        Log.d(TAG, "Missing pkg, will check later: $targetPkg")
                                        pendingPackages.addToList(user, targetPkg!!)
                                        // Add the icon on the workspace anyway.
                                        allowMissingTarget = true
                                    } else {
                                        // Do not wait for external media load anymore.
                                        c.markDeleted("Invalid package removed: $targetPkg")
                                        continue
                                    }
                                }

                                if ((c.restoreFlag and WorkspaceItemInfo.FLAG_SUPPORTS_WEB_UI) != 0) {
                                    validTarget = false
                                }

                                if (validTarget) {
                                    // The shortcut points to a valid target (either no target
                                    // or something which is ready to be used)
                                    c.markRestored()
                                }

                                val useLowResIcon = !c.isOnWorkspaceOrHotseat

                                val info: WorkspaceItemInfo?
                                if (c.restoreFlag != 0) {
                                    // Already verified above that user is same as default user
                                    info = c.getRestoredItemInfo(intent)
                                } else if (c.itemType ==
                                    LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
                                ) {
                                    info = c.getAppShortcutInfo(
                                        intent, allowMissingTarget, useLowResIcon
                                    )
                                } else if (c.itemType ==
                                    LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
                                ) {
                                    val key = ShortcutKey.fromIntent(intent, user)
                                    if (unlockedUsers.get(c.serialNumber)) {
                                        val pinnedShortcut = shortcutKeyToPinnedShortcuts[key]
                                        if (pinnedShortcut == null) {
                                            // The shortcut is no longer valid.
                                            c.markDeleted("Pinned shortcut not found")
                                            continue
                                        }
                                        info = WorkspaceItemInfo(pinnedShortcut, context)
                                        val finalInfo: WorkspaceItemInfo = info

                                        val li = LauncherIcons.obtain(context)
                                        // If the pinned deep shortcut is no longer published,
                                        // use the last saved icon instead of the default.
                                        val fallbackIconProvider = Supplier<ItemInfoWithIcon?> {
                                            if (c.loadIcon(finalInfo, li)) finalInfo else null
                                        }
                                        info.applyFrom(
                                            li.createShortcutIcon(
                                                pinnedShortcut,
                                                true /* badged */, fallbackIconProvider
                                            )
                                        )
                                        li.recycle()
                                        if (pmHelper.isAppSuspended(
                                                pinnedShortcut.getPackage(), info.user
                                            )
                                        ) {
                                            info.runtimeStatusFlags =
                                                info.runtimeStatusFlags or FLAG_DISABLED_SUSPENDED
                                        }
                                        intent = info.intent
                                    } else {
                                        // Create a shortcut info in disabled mode for now.
                                        info = c.loadSimpleWorkspaceItem()
                                        info.runtimeStatusFlags =
                                            info.runtimeStatusFlags or FLAG_DISABLED_LOCKED_USER
                                    }
                                } else { // item type == ITEM_TYPE_SHORTCUT
                                    info = c.loadSimpleWorkspaceItem()

                                    // Shortcuts are only available on the primary profile
                                    if (!TextUtils.isEmpty(targetPkg)
                                        && pmHelper.isAppSuspended(targetPkg, user)
                                    ) {
                                        disabledState = disabledState or FLAG_DISABLED_SUSPENDED
                                    }

                                    // App shortcuts that used to be automatically added to Launcher
                                    // didn't always have the correct intent flags set, so do that
                                    // here
                                    if (intent.action != null &&
                                        intent.categories != null &&
                                        intent.action == Intent.ACTION_MAIN &&
                                        intent.categories.contains(Intent.CATEGORY_LAUNCHER)
                                    ) {
                                        intent.addFlags(
                                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                                        )
                                    }
                                }

                                if (info != null) {
                                    c.applyCommonProperties(info)

                                    info.intent = intent
                                    info.rank = c.getInt(rankIndex)
                                    info.spanX = 1
                                    info.spanY = 1
                                    info.runtimeStatusFlags = info.runtimeStatusFlags or disabledState
                                    if (isSafeMode &&
                                        !PackageManagerHelper.isSystemApp(context, intent!!)
                                    ) {
                                        info.runtimeStatusFlags =
                                            info.runtimeStatusFlags or FLAG_DISABLED_SAFEMODE
                                    }

                                    if (c.restoreFlag != 0 && !TextUtils.isEmpty(targetPkg)) {
                                        tempPackageKey.update(targetPkg, user)
                                        val si = installingPkgs[tempPackageKey]
                                        if (si == null) {
                                            info.status = info.status and
                                                    WorkspaceItemInfo.FLAG_INSTALL_SESSION_ACTIVE.inv()
                                        } else {
                                            info.setInstallProgress((si.progress * 100).toInt())
                                        }
                                    }

                                    c.checkAndAddItem(info, mBgDataModel)
                                } else {
                                    throw RuntimeException("Unexpected null WorkspaceItemInfo")
                                }
                            }

                            LauncherSettings.Favorites.ITEM_TYPE_FOLDER -> {
                                val folderInfo = mBgDataModel.findOrMakeFolder(c.id)
                                c.applyCommonProperties(folderInfo)

                                // Do not trim the folder label, as is was set by the user.
                                folderInfo.title = c.getString(c.titleIndex)
                                folderInfo.spanX = 1
                                folderInfo.spanY = 1
                                folderInfo.options = c.getInt(optionsIndex)

                                // no special handling required for restored folders
                                c.markRestored()

                                c.checkAndAddItem(folderInfo, mBgDataModel)
                            }

                            LauncherSettings.Favorites.ITEM_TYPE_CUSTOM_APPWIDGET -> {
                                // Custom (plugin) widgets are not supported.
                                c.markDeleted("Custom widgets are not supported")
                                continue
                            }

                            LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET -> {
                                // Read all Launcher-specific widget details
                                val appWidgetId = c.getInt(appWidgetIdIndex)
                                val savedProvider = c.getString(appWidgetProviderIndex)
                                val component: ComponentName?

                                val isSearchWidget = (c.getInt(optionsIndex)
                                        and LauncherAppWidgetInfo.OPTION_SEARCH_WIDGET) != 0
                                if (isSearchWidget) {
                                    component = QsbContainerView.getSearchComponentName(context)
                                    if (component == null) {
                                        c.markDeleted("Discarding SearchWidget without packagename ")
                                        continue
                                    }
                                } else {
                                    component = ComponentName.unflattenFromString(savedProvider)
                                }
                                val isIdValid = !c.hasRestoreFlag(
                                    LauncherAppWidgetInfo.FLAG_ID_NOT_VALID
                                )
                                val wasProviderReady = !c.hasRestoreFlag(
                                    LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY
                                )

                                if (widgetProvidersMap == null) {
                                    widgetProvidersMap = mAppWidgetManager.getAllProvidersMap()
                                }
                                val provider = widgetProvidersMap[ComponentKey(component, user)]

                                val isProviderReady = isValidProvider(provider)
                                if (!isSafeMode && wasProviderReady && !isProviderReady) {
                                    c.markDeleted(
                                        "Deleting widget that isn't installed anymore: $provider"
                                    )
                                } else {
                                    val appWidgetInfo: LauncherAppWidgetInfo
                                    if (isProviderReady) {
                                        appWidgetInfo = LauncherAppWidgetInfo(
                                            appWidgetId,
                                            provider!!.provider
                                        )

                                        // The provider is available. So the widget is either
                                        // available or not available. We do not need to track
                                        // any future restore updates.
                                        var status = c.restoreFlag and
                                                LauncherAppWidgetInfo.FLAG_RESTORE_STARTED.inv() and
                                                LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY.inv()
                                        if (!wasProviderReady) {
                                            // If provider was not previously ready, update the
                                            // status and UI flag.

                                            // Id would be valid only if the widget restore broadcast was received.
                                            if (isIdValid) {
                                                status = status or LauncherAppWidgetInfo.FLAG_UI_NOT_READY
                                            }
                                        }
                                        appWidgetInfo.restoreStatus = status
                                    } else {
                                        Log.v(
                                            TAG, "Widget restore pending id=" + c.id +
                                                    " appWidgetId=" + appWidgetId +
                                                    " status =" + c.restoreFlag
                                        )
                                        appWidgetInfo = LauncherAppWidgetInfo(
                                            appWidgetId,
                                            component
                                        )
                                        appWidgetInfo.restoreStatus = c.restoreFlag

                                        tempPackageKey.update(component!!.packageName, user)
                                        val si = installingPkgs[tempPackageKey]
                                        val installProgress: Int? =
                                            if (si == null) null else (si.progress * 100).toInt()

                                        if (c.hasRestoreFlag(LauncherAppWidgetInfo.FLAG_RESTORE_STARTED)) {
                                            // Restore has started once.
                                        } else if (installProgress != null) {
                                            // App restore has started. Update the flag
                                            appWidgetInfo.restoreStatus = appWidgetInfo.restoreStatus or
                                                    LauncherAppWidgetInfo.FLAG_RESTORE_STARTED
                                        } else if (!isSafeMode) {
                                            c.markDeleted("Unrestored widget removed: $component")
                                            continue
                                        }

                                        appWidgetInfo.installProgress = installProgress ?: 0
                                    }
                                    if (appWidgetInfo.hasRestoreFlag(
                                            LauncherAppWidgetInfo.FLAG_DIRECT_CONFIG
                                        )
                                    ) {
                                        appWidgetInfo.bindOptions = c.parseIntent()
                                    }

                                    c.applyCommonProperties(appWidgetInfo)
                                    appWidgetInfo.spanX = c.getInt(spanXIndex)
                                    appWidgetInfo.spanY = c.getInt(spanYIndex)
                                    appWidgetInfo.options = c.getInt(optionsIndex)
                                    appWidgetInfo.user = user

                                    if (appWidgetInfo.spanX <= 0 || appWidgetInfo.spanY <= 0) {
                                        c.markDeleted(
                                            "Widget has invalid size: " +
                                                    appWidgetInfo.spanX + "x" + appWidgetInfo.spanY
                                        )
                                        continue
                                    }
                                    if (!c.isOnWorkspaceOrHotseat) {
                                        c.markDeleted(
                                            "Widget found where container != " +
                                                    "CONTAINER_DESKTOP nor CONTAINER_HOTSEAT - ignoring!"
                                        )
                                        continue
                                    }

                                    val providerName = appWidgetInfo.providerName!!.flattenToString()
                                    if (providerName != savedProvider ||
                                        (appWidgetInfo.restoreStatus != c.restoreFlag)
                                    ) {
                                        c.updater()
                                            .put(
                                                LauncherSettings.Favorites.APPWIDGET_PROVIDER,
                                                providerName
                                            )
                                            .put(
                                                LauncherSettings.Favorites.RESTORED,
                                                appWidgetInfo.restoreStatus
                                            )
                                            .commit()
                                    }

                                    if (appWidgetInfo.restoreStatus !=
                                        LauncherAppWidgetInfo.RESTORE_COMPLETED
                                    ) {
                                        val pkg = appWidgetInfo.providerName!!.packageName
                                        val pendingItemInfo = PackageItemInfo(pkg)
                                        appWidgetInfo.pendingItemInfo = pendingItemInfo
                                        pendingItemInfo.user = appWidgetInfo.user
                                        mIconCache.getTitleAndIconForApp(pendingItemInfo, false)
                                    }

                                    c.checkAndAddItem(appWidgetInfo, mBgDataModel)
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Desktop items loading interrupted", e)
                    }
                }
            } finally {
                IOUtils.closeSilently(c)
            }

            // Break early if we've stopped loading
            if (mStopped) {
                mBgDataModel.clear()
                return
            }

            // Remove dead items
            if (c.commitDeleted()) {
                // Remove any empty folder
                val deletedFolderIds = LauncherSettings.Settings
                    .call(
                        contentResolver,
                        LauncherSettings.Settings.METHOD_DELETE_EMPTY_FOLDERS
                    )!!
                    .getIntArray(LauncherSettings.Settings.EXTRA_VALUE)!!
                for (folderId in deletedFolderIds) {
                    mBgDataModel.workspaceItems.remove(mBgDataModel.folders.get(folderId))
                    mBgDataModel.folders.remove(folderId)
                    mBgDataModel.itemsIdMap.remove(folderId)
                }

                // Remove any ghost widgets
                LauncherSettings.Settings.call(
                    contentResolver,
                    LauncherSettings.Settings.METHOD_REMOVE_GHOST_WIDGETS
                )
            }

            // Unpin shortcuts that don't exist on the workspace.
            val pendingShortcuts = InstallShortcutReceiver.getPendingShortcuts(context)
            for (key in shortcutKeyToPinnedShortcuts.keys) {
                val numTimesPinned = mBgDataModel.pinnedShortcutCounts[key]
                if ((numTimesPinned == null || numTimesPinned == 0) &&
                    !pendingShortcuts.contains(key)
                ) {
                    // Shortcut is pinned but doesn't exist on the workspace; unpin it.
                    mShortcutManager.unpinShortcut(key)
                }
            }

            // Sort the folder items, update ranks, and make sure all preview items are high res.
            val verifier = FolderGridOrganizer(mApp.invariantDeviceProfile)
            for (folder in mBgDataModel.folders) {
                Collections.sort(folder.contents, Folder.ITEM_POS_COMPARATOR)
                verifier.setFolderInfo(folder)
                val size = folder.contents.size

                // Update ranks here to ensure there are no gaps caused by removed folder items.
                // Ranks are the source of truth for folder items, so cellX and cellY can be ignored
                // for now. Database will be updated once user manually modifies folder.
                for (rank in 0 until size) {
                    val info = folder.contents[rank]
                    info.rank = rank

                    if (info.usingLowResIcon() &&
                        info.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPLICATION &&
                        verifier.isItemInPreview(info.rank)
                    ) {
                        mIconCache.getTitleAndIcon(info, false)
                    }
                }
            }

            c.commitRestoredItems()
            if (!isSdCardReady && pendingPackages.isNotEmpty()) {
                context.registerReceiver(
                    SdCardAvailableReceiver(mApp, pendingPackages),
                    IntentFilter(Intent.ACTION_BOOT_COMPLETED),
                    null,
                    MODEL_EXECUTOR.handler
                )
            }
        }
    }

    private fun setIgnorePackages(updateHandler: IconCacheUpdateHandler) {
        // Ignore packages which have a promise icon.
        val packagesToIgnore = HashSet<String>()
        synchronized(mBgDataModel) {
            for (info in mBgDataModel.itemsIdMap) {
                if (info is WorkspaceItemInfo) {
                    val si = info
                    if (si.isPromise && si.targetComponent != null) {
                        packagesToIgnore.add(si.targetComponent!!.packageName)
                    }
                } else if (info is LauncherAppWidgetInfo) {
                    val lawi = info
                    if (lawi.hasRestoreFlag(LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY)) {
                        packagesToIgnore.add(lawi.providerName!!.packageName)
                    }
                }
            }
        }
        updateHandler.setPackagesToIgnore(Process.myUserHandle(), packagesToIgnore)
    }

    private fun loadAllApps(): List<LauncherActivityInfo> {
        val profiles: List<UserHandle> = mUserManager.userProfiles
        val allActivityList: MutableList<LauncherActivityInfo> = ArrayList()
        // Clear the list of apps
        mBgAllAppsList.clear()
        for (user in profiles) {
            // Query for the set of apps
            val apps: List<LauncherActivityInfo>? = mLauncherApps.getActivityList(null, user)
            // Fail if we don't have any apps
            // TODO: Fix this. Only fail for the current user.
            if (apps == null || apps.isEmpty()) {
                return allActivityList
            }
            val quietMode = mUserManager.isQuietModeEnabled(user)
            // Create the ApplicationInfos
            for (i in apps.indices) {
                val app = apps[i]
                // This builds the icon bitmaps.
                mBgAllAppsList.add(AppInfo(app, user, quietMode), app)
            }
            allActivityList.addAll(apps)
        }

        if (BaseFlags.LAUNCHER3_PROMISE_APPS_IN_ALL_APPS) {
            // get all active sessions and add them to the all apps list
            for (info in mPackageInstaller.getAllVerifiedSessions()) {
                mBgAllAppsList.addPromiseApp(
                    mApp.context,
                    PackageInstallerCompat.PackageInstallInfo.fromInstallingState(info)
                )
            }
        }

        mBgAllAppsList.getAndResetChangeFlag()
        return allActivityList
    }

    private fun loadDeepShortcuts() {
        mBgDataModel.deepShortcutMap.clear()
        mBgDataModel.hasShortcutHostPermission = mShortcutManager.hasHostPermission()
        if (mBgDataModel.hasShortcutHostPermission) {
            for (user in mUserManager.userProfiles) {
                if (mUserManager.isUserUnlocked(user)) {
                    val shortcuts: List<ShortcutInfo> = mShortcutManager.queryForAllShortcuts(user)
                    mBgDataModel.updateDeepShortcutCounts(null, user, shortcuts)
                }
            }
        }
    }

    companion object {
        private const val TAG = "LoaderTask"

        @JvmStatic
        fun isValidProvider(provider: AppWidgetProviderInfo?): Boolean {
            return (provider != null) && (provider.provider != null) &&
                    (provider.provider.packageName != null)
        }
    }
}
