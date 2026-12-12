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

import android.os.Looper
import android.util.Log
import com.android.launcher3.ItemInfo
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.LauncherModel.CallbackTask
import com.android.launcher3.LauncherSettings
import com.android.launcher3.PagedView
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.model.BgDataModel.Callbacks
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.IntArray
import com.android.launcher3.util.IntSet
import com.android.launcher3.util.LooperIdleLock
import com.android.launcher3.util.ViewOnDrawExecutor
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.concurrent.Executor

/**
 * Base Helper class to handle results of [com.android.launcher3.model.LoaderTask].
 */
abstract class BaseLoaderResults(
    @JvmField protected val mApp: LauncherAppState,
    @JvmField protected val mBgDataModel: BgDataModel,
    private val mBgAllAppsList: AllAppsList,
    @JvmField protected val mPageToBindFirst: Int,
    callbacks: WeakReference<Callbacks>?
) {

    @JvmField
    protected val mUiExecutor: Executor = MAIN_EXECUTOR
    @JvmField
    protected val mCallbacks: WeakReference<Callbacks> = callbacks ?: WeakReference(null)

    private var mMyBindingId = 0

    /**
     * Binds all loaded data to actual views on the main thread.
     */
    open fun bindWorkspace() {
        val callbacks = mCallbacks.get()
        // Don't use these two variables in any of the callback runnables.
        // Otherwise we hold a reference to them.
        if (callbacks == null) {
            // This launcher has exited and nobody bothered to tell us.  Just bail.
            Log.w(TAG, "LoaderTask running with no launcher")
            return
        }

        // Save a copy of all the bg-thread collections
        val workspaceItems = ArrayList<ItemInfo>()
        val appWidgets = ArrayList<LauncherAppWidgetInfo>()
        val orderedScreenIds = IntArray()

        synchronized(mBgDataModel) {
            workspaceItems.addAll(mBgDataModel.workspaceItems)
            appWidgets.addAll(mBgDataModel.appWidgets)
            orderedScreenIds.addAll(mBgDataModel.collectWorkspaceScreens())
            mBgDataModel.lastBindId++
            mMyBindingId = mBgDataModel.lastBindId
        }

        val currentScreen: Int
        run {
            var currScreen = if (mPageToBindFirst != PagedView.INVALID_RESTORE_PAGE)
                mPageToBindFirst else callbacks.currentWorkspaceScreen
            if (currScreen >= orderedScreenIds.size()) {
                // There may be no workspace screens (just hotseat items and an empty page).
                currScreen = PagedView.INVALID_RESTORE_PAGE
            }
            currentScreen = currScreen
        }
        val validFirstPage = currentScreen >= 0
        val currentScreenId =
            if (validFirstPage) orderedScreenIds.get(currentScreen) else INVALID_SCREEN_ID

        // Separate the items that are on the current screen, and all the other remaining items
        val currentWorkspaceItems = ArrayList<ItemInfo>()
        val otherWorkspaceItems = ArrayList<ItemInfo>()
        val currentAppWidgets = ArrayList<LauncherAppWidgetInfo>()
        val otherAppWidgets = ArrayList<LauncherAppWidgetInfo>()

        filterCurrentWorkspaceItems(
            currentScreenId, workspaceItems, currentWorkspaceItems,
            otherWorkspaceItems
        )
        filterCurrentWorkspaceItems(
            currentScreenId, appWidgets, currentAppWidgets,
            otherAppWidgets
        )
        sortWorkspaceItemsSpatially(currentWorkspaceItems)
        sortWorkspaceItemsSpatially(otherWorkspaceItems)

        // Tell the workspace that we're about to start binding items
        executeCallbacksTask({ c ->
            c.clearPendingBinds()
            c.startBinding()
        }, mUiExecutor)

        // Bind workspace screens
        executeCallbacksTask({ c -> c.bindScreens(orderedScreenIds) }, mUiExecutor)

        val mainExecutor = mUiExecutor
        // Load items on the current page.
        bindWorkspaceItems(currentWorkspaceItems, mainExecutor)
        bindAppWidgets(currentAppWidgets, mainExecutor)
        // In case of validFirstPage, only bind the first screen, and defer binding the
        // remaining screens after first onDraw (and an optional the fade animation whichever
        // happens later).
        // This ensures that the first screen is immediately visible (eg. during rotation)
        // In case of !validFirstPage, bind all pages one after other.
        val deferredExecutor: Executor =
            if (validFirstPage) ViewOnDrawExecutor() else mainExecutor

        executeCallbacksTask({ c ->
            c.finishFirstPageBind(
                if (validFirstPage) deferredExecutor as ViewOnDrawExecutor else null
            )
        }, mainExecutor)

        bindWorkspaceItems(otherWorkspaceItems, deferredExecutor)
        bindAppWidgets(otherAppWidgets, deferredExecutor)
        // Tell the workspace that we're done binding items
        executeCallbacksTask({ c -> c.finishBindingItems(mPageToBindFirst) }, deferredExecutor)

        if (validFirstPage) {
            executeCallbacksTask({ c ->
                // We are loading synchronously, which means, some of the pages will be
                // bound after first draw. Inform the callbacks that page binding is
                // not complete, and schedule the remaining pages.
                if (currentScreen != PagedView.INVALID_RESTORE_PAGE) {
                    c.onPageBoundSynchronously(currentScreen)
                }
                c.executeOnNextDraw(deferredExecutor as ViewOnDrawExecutor)
            }, mUiExecutor)
        }
    }

    /** Sorts the set of items by hotseat, workspace (spatially from top to bottom, left to
     * right)  */
    protected open fun sortWorkspaceItemsSpatially(workspaceItems: ArrayList<ItemInfo>) {
        val profile = mApp.invariantDeviceProfile
        val screenCols = profile.numColumns
        val screenCellCount = profile.numColumns * profile.numRows
        Collections.sort(workspaceItems, Comparator { lhs, rhs ->
            if (lhs.container == rhs.container) {
                // Within containers, order by their spatial position in that container
                when (lhs.container) {
                    LauncherSettings.Favorites.CONTAINER_DESKTOP -> {
                        val lr = (lhs.screenId * screenCellCount +
                                lhs.cellY * screenCols + lhs.cellX)
                        val rr = (rhs.screenId * screenCellCount +
                                rhs.cellY * screenCols + rhs.cellX)
                        lr.compareTo(rr)
                    }
                    LauncherSettings.Favorites.CONTAINER_HOTSEAT -> {
                        // We currently use the screen id as the rank
                        lhs.screenId.compareTo(rhs.screenId)
                    }
                    else -> {
                        if (BaseFlags.IS_DOGFOOD_BUILD) {
                            throw RuntimeException(
                                "Unexpected container type when " +
                                        "sorting workspace items."
                            )
                        }
                        0
                    }
                }
            } else {
                // Between containers, order by hotseat, desktop
                lhs.container.compareTo(rhs.container)
            }
        })
    }

    protected open fun bindWorkspaceItems(
        workspaceItems: ArrayList<ItemInfo>,
        executor: Executor
    ) {
        // Bind the workspace items
        val n = workspaceItems.size
        var i = 0
        while (i < n) {
            val start = i
            val chunkSize = if (i + ITEMS_CHUNK <= n) ITEMS_CHUNK else (n - i)
            executeCallbacksTask(
                { c -> c.bindItems(workspaceItems.subList(start, start + chunkSize), false) },
                executor
            )
            i += ITEMS_CHUNK
        }
    }

    private fun bindAppWidgets(appWidgets: ArrayList<LauncherAppWidgetInfo>, executor: Executor) {
        // Bind the widgets, one at a time
        val n = appWidgets.size
        for (i in 0 until n) {
            val widget: ItemInfo = appWidgets[i]
            executeCallbacksTask(
                { c -> c.bindItems(mutableListOf<ItemInfo>(widget), false) }, executor
            )
        }
    }

    abstract fun bindDeepShortcuts()

    open fun bindAllApps() {
        // shallow copy
        val apps = mBgAllAppsList.copyData()
        executeCallbacksTask({ c -> c.bindAllApplications(apps) }, mUiExecutor)
    }

    abstract fun bindWidgets()

    protected open fun executeCallbacksTask(task: CallbackTask, executor: Executor) {
        executor.execute {
            if (mMyBindingId != mBgDataModel.lastBindId) {
                Log.d(TAG, "Too many consecutive reloads, skipping obsolete data-bind")
                return@execute
            }
            val callbacks = mCallbacks.get()
            if (callbacks != null) {
                task.execute(callbacks)
            }
        }
    }

    open fun newIdleLock(lock: Any): LooperIdleLock {
        val idleLock = LooperIdleLock(lock, Looper.getMainLooper())
        // If we are not binding, there is no reason to wait for idle.
        if (mCallbacks.get() == null) {
            idleLock.queueIdle()
        }
        return idleLock
    }

    companion object {
        protected const val TAG = "LoaderResults"
        const val INVALID_SCREEN_ID = -1
        private const val ITEMS_CHUNK = 6 // batch size for the workspace icons

        /** Filters the set of items who are directly or indirectly (via another container) on
         * the specified screen.  */
        @JvmStatic
        fun <T : ItemInfo?> filterCurrentWorkspaceItems(
            currentScreenId: Int,
            allWorkspaceItems: ArrayList<T>,
            currentScreenItems: ArrayList<T>,
            otherScreenItems: ArrayList<T>
        ) {
            // Purge any null ItemInfos
            val iter = allWorkspaceItems.iterator()
            while (iter.hasNext()) {
                val i: ItemInfo? = iter.next()
                if (i == null) {
                    iter.remove()
                }
            }

            // Order the set of items by their containers first, this allows use to walk through
            // the list sequentially, build up a list of containers that are in the specified
            // screen, as well as all items in those containers.
            val itemsOnScreen = IntSet()
            Collections.sort(allWorkspaceItems) { lhs, rhs ->
                lhs!!.container.compareTo(rhs!!.container)
            }
            for (info in allWorkspaceItems) {
                info!!
                if (info.container == LauncherSettings.Favorites.CONTAINER_DESKTOP) {
                    if (info.screenId == currentScreenId) {
                        currentScreenItems.add(info)
                        itemsOnScreen.add(info.id)
                    } else {
                        otherScreenItems.add(info)
                    }
                } else if (info.container == LauncherSettings.Favorites.CONTAINER_HOTSEAT) {
                    currentScreenItems.add(info)
                    itemsOnScreen.add(info.id)
                } else {
                    if (itemsOnScreen.contains(info.container)) {
                        currentScreenItems.add(info)
                        itemsOnScreen.add(info.id)
                    } else {
                        otherScreenItems.add(info)
                    }
                }
            }
        }
    }
}
