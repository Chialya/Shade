/*
 * Copyright (C) 2008 The Android Open Source Project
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

package com.android.launcher3

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.os.UserHandle
import android.text.TextUtils
import android.util.Log
import android.util.Pair
import com.android.launcher3.LauncherAppState.Companion.ACTION_FORCE_ROLOAD
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.compat.PackageInstallerCompat.PackageInstallInfo
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.config.BaseFlags.Companion.IS_DOGFOOD_BUILD
import com.android.launcher3.icons.IconCache
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.logging.FileLog
import com.android.launcher3.model.AddWorkspaceItemsTask
import com.android.launcher3.model.AllAppsList
import com.android.launcher3.model.BaseModelUpdateTask
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.BgDataModel.Callbacks
import com.android.launcher3.model.CacheDataUpdatedTask
import com.android.launcher3.model.LoaderResults
import com.android.launcher3.model.LoaderTask
import com.android.launcher3.model.ModelWriter
import com.android.launcher3.model.PackageInstallStateChangedTask
import com.android.launcher3.model.PackageUpdatedTask
import com.android.launcher3.model.ShortcutsChangedTask
import com.android.launcher3.model.UserLockStateChangedTask
import com.android.launcher3.shortcuts.DeepShortcutManager
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.IntSparseArrayMap
import com.android.launcher3.util.ItemInfoMatcher
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.util.Preconditions
import java.io.FileDescriptor
import java.io.PrintWriter
import java.lang.ref.WeakReference
import java.util.concurrent.CancellationException
import java.util.concurrent.Executor
import java.util.function.Supplier

/**
 * Maintains in-memory state of the Launcher. It is expected that there should be only one
 * LauncherModel object held in a static. Also provide APIs for updating the database state
 * for the Launcher.
 */
open class LauncherModel internal constructor(
    @JvmField internal val mApp: LauncherAppState,
    iconCache: IconCache,
    appFilter: AppFilter
) : BroadcastReceiver(), LauncherAppsCompat.OnAppsChangedCallbackCompat {

    @JvmField internal val mLock = Any()

    @JvmField internal var mLoaderTask: LoaderTask? = null
    @JvmField internal var mIsLoaderTaskRunning = false

    // Indicates whether the current model data is valid or not.
    // We start off with everything not loaded. After that, we assume that
    // our monitoring of the package manager provides all updates and we never
    // need to do a requery. This is only ever touched from the loader thread.
    private var mModelLoaded = false

    val isModelLoaded: Boolean
        get() = synchronized(mLock) {
            mModelLoaded && mLoaderTask == null
        }

    @JvmField internal var mCallbacks: WeakReference<Callbacks>? = null

    // < only access in worker thread >
    private val mBgAllAppsList: AllAppsList = AllAppsList(iconCache, appFilter)

    // Runnable to check if the shortcuts permission has changed.
    private val mShortcutPermissionCheckRunnable = Runnable {
        if (mModelLoaded) {
            val hasShortcutHostPermission =
                DeepShortcutManager.getInstance(mApp.context).hasHostPermission()
            if (hasShortcutHostPermission != sBgDataModel.hasShortcutHostPermission) {
                forceReload()
            }
        }
    }

    fun setPackageState(installInfo: PackageInstallInfo) {
        enqueueModelUpdateTask(PackageInstallStateChangedTask(installInfo))
    }

    /**
     * Updates the icons and label of all pending icons for the provided package name.
     */
    fun updateSessionDisplayInfo(packageName: String, user: UserHandle) {
        val packages = HashSet<String>()
        packages.add(packageName)
        enqueueModelUpdateTask(
            CacheDataUpdatedTask(CacheDataUpdatedTask.OP_SESSION_UPDATE, user, packages)
        )
    }

    /**
     * Adds the provided items to the workspace.
     */
    fun addAndBindAddedWorkspaceItems(itemList: List<Pair<ItemInfo?, Any?>>) {
        callback?.preAddApps()
        @Suppress("UNCHECKED_CAST")
        enqueueModelUpdateTask(AddWorkspaceItemsTask(itemList as List<Pair<ItemInfo, Any?>>))
    }

    fun getWriter(hasVerticalHotseat: Boolean, verifyChanges: Boolean): ModelWriter {
        return ModelWriter(
            mApp.context, this, sBgDataModel,
            hasVerticalHotseat, verifyChanges
        )
    }

    /**
     * Set this as the current Launcher activity object for the loader.
     */
    fun initialize(callbacks: Callbacks?) {
        synchronized(mLock) {
            Preconditions.assertUIThread()
            mCallbacks = WeakReference(callbacks)
        }
    }

    override fun onPackageChanged(packageName: String?, user: UserHandle?) {
        val op = PackageUpdatedTask.OP_UPDATE
        enqueueModelUpdateTask(PackageUpdatedTask(op, user!!, packageName!!))
    }

    fun onSessionFailure(packageName: String?, user: UserHandle) {
        enqueueModelUpdateTask(object : BaseModelUpdateTask() {
            override fun execute(app: LauncherAppState, dataModel: BgDataModel, apps: AllAppsList) {
                val removedIds = IntSparseArrayMap<Boolean>()
                synchronized(dataModel) {
                    for (info in dataModel.itemsIdMap) {
                        if (info is WorkspaceItemInfo &&
                            info.hasPromiseIconUi() &&
                            user == info.user &&
                            info.getIntent() != null &&
                            TextUtils.equals(packageName, info.getIntent()!!.getPackage())
                        ) {
                            removedIds.put(info.id, true /* remove */)
                        }
                    }
                }

                if (!removedIds.isEmpty()) {
                    deleteAndBindComponentsRemoved(ItemInfoMatcher.ofItemIds(removedIds, false))
                }
            }
        })
    }

    override fun onPackageRemoved(packageName: String?, user: UserHandle?) {
        onPackagesRemoved(user!!, packageName!!)
    }

    fun onPackagesRemoved(user: UserHandle, vararg packages: String) {
        val op = PackageUpdatedTask.OP_REMOVE
        FileLog.d(TAG, "package removed received " + TextUtils.join(",", packages))
        enqueueModelUpdateTask(PackageUpdatedTask(op, user, *packages))
    }

    override fun onPackageAdded(packageName: String?, user: UserHandle?) {
        val op = PackageUpdatedTask.OP_ADD
        enqueueModelUpdateTask(PackageUpdatedTask(op, user!!, packageName!!))
    }

    override fun onPackagesAvailable(
        packageNames: Array<String>?, user: UserHandle?,
        replacing: Boolean
    ) {
        enqueueModelUpdateTask(
            PackageUpdatedTask(PackageUpdatedTask.OP_UPDATE, user!!, *packageNames!!)
        )
    }

    override fun onPackagesUnavailable(
        packageNames: Array<String>?, user: UserHandle?,
        replacing: Boolean
    ) {
        if (!replacing) {
            enqueueModelUpdateTask(
                PackageUpdatedTask(PackageUpdatedTask.OP_UNAVAILABLE, user!!, *packageNames!!)
            )
        }
    }

    override fun onPackagesSuspended(packageNames: Array<String>?, user: UserHandle?) {
        enqueueModelUpdateTask(
            PackageUpdatedTask(PackageUpdatedTask.OP_SUSPEND, user!!, *packageNames!!)
        )
    }

    override fun onPackagesUnsuspended(packageNames: Array<String>?, user: UserHandle?) {
        enqueueModelUpdateTask(
            PackageUpdatedTask(PackageUpdatedTask.OP_UNSUSPEND, user!!, *packageNames!!)
        )
    }

    override fun onShortcutsChanged(
        packageName: String?, shortcuts: List<ShortcutInfo>?,
        user: UserHandle?
    ) {
        enqueueModelUpdateTask(ShortcutsChangedTask(packageName!!, shortcuts!!, user!!, true))
    }

    fun updatePinnedShortcuts(
        packageName: String, shortcuts: List<ShortcutInfo>,
        user: UserHandle
    ) {
        enqueueModelUpdateTask(ShortcutsChangedTask(packageName, shortcuts, user, false))
    }

    /**
     * Call from the handler for ACTION_PACKAGE_ADDED, ACTION_PACKAGE_REMOVED and
     * ACTION_PACKAGE_CHANGED.
     */
    override fun onReceive(context: Context, intent: Intent) {
        if (DEBUG_RECEIVER) Log.d(TAG, "onReceive intent=$intent")

        val action = intent.action
        if (Intent.ACTION_LOCALE_CHANGED == action) {
            // If we have changed locale we need to clear out the labels in all apps/workspace.
            forceReload()
        } else if (Intent.ACTION_MANAGED_PROFILE_ADDED == action ||
            Intent.ACTION_MANAGED_PROFILE_REMOVED == action
        ) {
            UserManagerCompat.getInstance(context).enableAndResetCache()
            forceReload()
        } else if (Intent.ACTION_MANAGED_PROFILE_AVAILABLE == action ||
            Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE == action ||
            Intent.ACTION_MANAGED_PROFILE_UNLOCKED == action
        ) {
            val user = intent.getParcelableExtra(Intent.EXTRA_USER, UserHandle::class.java)
            if (user != null) {
                if (Intent.ACTION_MANAGED_PROFILE_AVAILABLE == action ||
                    Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE == action
                ) {
                    enqueueModelUpdateTask(
                        PackageUpdatedTask(PackageUpdatedTask.OP_USER_AVAILABILITY_CHANGE, user)
                    )
                }

                // ACTION_MANAGED_PROFILE_UNAVAILABLE sends the profile back to locked mode, so
                // we need to run the state change task again.
                if (Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE == action ||
                    Intent.ACTION_MANAGED_PROFILE_UNLOCKED == action
                ) {
                    enqueueModelUpdateTask(UserLockStateChangedTask(user))
                }
            }
        } else if (IS_DOGFOOD_BUILD && ACTION_FORCE_ROLOAD == action) {
            val l = callback as Launcher
            l.reload()
        }
    }

    /**
     * Reloads the workspace items from the DB and re-binds the workspace. This should generally
     * not be called as DB updates are automatically followed by UI update
     * @param synchronousBindPage The page to bind first. Can pass -1 to use the current page.
     */
    @JvmOverloads
    fun forceReload(synchronousBindPage: Int = -1) {
        var bindPage = synchronousBindPage
        synchronized(mLock) {
            // Stop any existing loaders first, so they don't set mModelLoaded to true later
            stopLoader()
            mModelLoaded = false
        }

        // Start the loader if launcher is already running, otherwise the loader will run,
        // the next time launcher starts
        val callbacks = callback
        if (callbacks != null) {
            if (bindPage < 0) {
                bindPage = callbacks.currentWorkspaceScreen
            }
            startLoader(bindPage)
        }
    }

    fun isCurrentCallbacks(callbacks: Callbacks?): Boolean {
        return mCallbacks != null && mCallbacks!!.get() === callbacks
    }

    /**
     * Starts the loader. Tries to bind {@params synchronousBindPage} synchronously if possible.
     * @return true if the page could be bound synchronously.
     */
    fun startLoader(synchronousBindPage: Int): Boolean {
        // Enable queue before starting loader. It will get disabled in Launcher#finishBindingItems
        InstallShortcutReceiver.enableInstallQueue(InstallShortcutReceiver.FLAG_LOADER_RUNNING)
        synchronized(mLock) {
            // Don't bother to start the thread if we know it's not going to do anything
            val oldCallbacks = mCallbacks?.get()
            if (oldCallbacks != null) {
                // Clear any pending bind-runnables from the synchronized load process.
                MAIN_EXECUTOR.execute { oldCallbacks.clearPendingBinds() }

                // If there is already one running, tell it to stop.
                stopLoader()
                val loaderResults = LoaderResults(
                    mApp, sBgDataModel,
                    mBgAllAppsList, synchronousBindPage, mCallbacks
                )
                if (mModelLoaded && !mIsLoaderTaskRunning) {
                    // Divide the set of loaded items into those that we are binding synchronously,
                    // and everything else that is to be bound normally (asynchronously).
                    loaderResults.bindWorkspace()
                    // For now, continue posting the binding of AllApps as there are other
                    // issues that arise from that.
                    loaderResults.bindAllApps()
                    loaderResults.bindDeepShortcuts()
                    loaderResults.bindWidgets()
                    return true
                } else {
                    startLoaderForResults(loaderResults)
                }
            }
        }
        return false
    }

    /**
     * If there is already a loader task running, tell it to stop.
     */
    fun stopLoader() {
        synchronized(mLock) {
            val oldTask = mLoaderTask
            mLoaderTask = null
            oldTask?.stopLocked()
        }
    }

    fun startLoaderForResults(results: LoaderResults) {
        synchronized(mLock) {
            stopLoader()
            val task = LoaderTask(mApp, mBgAllAppsList, sBgDataModel, results)
            mLoaderTask = task

            // Always post the loader task, instead of running directly (even on same thread) so
            // that we exit any nested synchronized blocks
            MODEL_EXECUTOR.post(task)
        }
    }

    fun startLoaderForResultsIfNotLoaded(results: LoaderResults) {
        synchronized(mLock) {
            if (!isModelLoaded) {
                Log.d(TAG, "Workspace not loaded, loading now")
                startLoaderForResults(results)
            }
        }
    }

    fun onInstallSessionCreated(sessionInfo: PackageInstallInfo) {
        enqueueModelUpdateTask(object : BaseModelUpdateTask() {
            override fun execute(app: LauncherAppState, dataModel: BgDataModel, apps: AllAppsList) {
                apps.addPromiseApp(app.context, sessionInfo)
                bindApplicationsIfNeeded()
            }
        })
    }

    inner class LoaderTransaction internal constructor(private val mTask: LoaderTask) :
        AutoCloseable {

        init {
            synchronized(mLock) {
                if (mLoaderTask !== mTask) {
                    throw CancellationException("Loader already stopped")
                }
                mIsLoaderTaskRunning = true
                mModelLoaded = false
            }
        }

        fun commit() {
            synchronized(mLock) {
                // Everything loaded bind the data.
                mModelLoaded = true
            }
        }

        override fun close() {
            synchronized(mLock) {
                // If we are still the last one to be scheduled, remove ourselves.
                if (mLoaderTask === mTask) {
                    mLoaderTask = null
                }
                mIsLoaderTaskRunning = false
            }
        }
    }

    @Throws(CancellationException::class)
    fun beginLoader(task: LoaderTask): LoaderTransaction {
        return LoaderTransaction(task)
    }

    /**
     * Refreshes the cached shortcuts if the shortcut permission has changed.
     * Current implementation simply reloads the workspace, but it can be optimized to
     * use partial updates similar to [UserManagerCompat]
     */
    fun refreshShortcutsIfRequired() {
        MODEL_EXECUTOR.handler.removeCallbacks(mShortcutPermissionCheckRunnable)
        MODEL_EXECUTOR.post(mShortcutPermissionCheckRunnable)
    }

    /**
     * Called when the icons for packages have been updated in the icon cache.
     */
    fun onPackageIconsUpdated(updatedPackages: HashSet<String>, user: UserHandle) {
        // If any package icon has changed (app was updated while launcher was dead),
        // update the corresponding shortcuts.
        enqueueModelUpdateTask(
            CacheDataUpdatedTask(CacheDataUpdatedTask.OP_CACHE_UPDATE, user, updatedPackages)
        )
    }

    /**
     * Called when the labels for the widgets has updated in the icon cache.
     */
    fun onWidgetLabelsUpdated(updatedPackages: HashSet<String>, user: UserHandle) {
        enqueueModelUpdateTask(object : BaseModelUpdateTask() {
            override fun execute(app: LauncherAppState, dataModel: BgDataModel, apps: AllAppsList) {
                dataModel.widgetsModel.onPackageIconsUpdated(updatedPackages, user, app)
                bindUpdatedWidgets(dataModel)
            }
        })
    }

    fun enqueueModelUpdateTask(task: ModelUpdateTask) {
        task.init(mApp, this, sBgDataModel, mBgAllAppsList, MAIN_EXECUTOR)
        MODEL_EXECUTOR.execute(task)
    }

    /**
     * A task to be executed on the current callbacks on the UI thread.
     * If there is no current callbacks, the task is ignored.
     */
    fun interface CallbackTask {
        fun execute(callbacks: Callbacks)
    }

    /**
     * A runnable which changes/updates the data model of the launcher based on certain events.
     */
    interface ModelUpdateTask : Runnable {

        /**
         * Called before the task is posted to initialize the internal state.
         */
        fun init(
            app: LauncherAppState, model: LauncherModel,
            dataModel: BgDataModel, allAppsList: AllAppsList, uiExecutor: Executor
        )
    }

    fun updateAndBindWorkspaceItem(si: WorkspaceItemInfo?, info: ShortcutInfo?) {
        updateAndBindWorkspaceItem {
            si!!.updateFromDeepShortcutInfo(info!!, mApp.context)
            val li = LauncherIcons.obtain(mApp.context)
            si.applyFrom(li.createShortcutIcon(info))
            li.recycle()
            si
        }
    }

    /**
     * Utility method to update a shortcut on the background thread.
     */
    fun updateAndBindWorkspaceItem(itemProvider: Supplier<WorkspaceItemInfo>) {
        enqueueModelUpdateTask(object : BaseModelUpdateTask() {
            override fun execute(app: LauncherAppState, dataModel: BgDataModel, apps: AllAppsList) {
                val info = itemProvider.get()
                modelWriter.updateItemInDatabase(info)
                val update = ArrayList<WorkspaceItemInfo>()
                update.add(info)
                bindUpdatedWorkspaceItems(update)
            }
        })
    }

    fun refreshAndBindWidgetsAndShortcuts(packageUser: PackageUserKey?) {
        enqueueModelUpdateTask(object : BaseModelUpdateTask() {
            override fun execute(app: LauncherAppState, dataModel: BgDataModel, apps: AllAppsList) {
                dataModel.widgetsModel.update(app, packageUser)
                bindUpdatedWidgets(dataModel)
            }
        })
    }

    fun dumpState(
        prefix: String, fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?
    ) {
        if (args != null && args.isNotEmpty() && TextUtils.equals(args[0], "--all")) {
            writer.println(prefix + "All apps list: size=" + mBgAllAppsList.data.size)
            for (info in mBgAllAppsList.data) {
                writer.println(
                    prefix + "   title=\"" + info.title + "\" iconBitmap=" + info.iconBitmap +
                            " componentName=" + info.componentName!!.packageName
                )
            }
        }
        sBgDataModel.dump(prefix, fd, writer, args?.let { arrayOf(*it) } ?: arrayOf())
    }

    val callback: Callbacks?
        get() = mCallbacks?.get()

    companion object {
        private const val DEBUG_RECEIVER = false

        const val TAG = "Launcher.Model"

        /**
         * All the static data should be accessed on the background thread, A lock should be acquired
         * on this object when accessing any data from this model.
         */
        @JvmField
        internal val sBgDataModel = BgDataModel()
    }
}
