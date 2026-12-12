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

import android.util.Log
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherModel
import com.android.launcher3.LauncherModel.CallbackTask
import com.android.launcher3.LauncherModel.ModelUpdateTask
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.ItemInfoMatcher
import java.util.concurrent.Executor

/**
 * Extension of [ModelUpdateTask] with some utility methods
 */
abstract class BaseModelUpdateTask : ModelUpdateTask {

    private var mApp: LauncherAppState? = null
    private var mModel: LauncherModel? = null
    private var mDataModel: BgDataModel? = null
    private var mAllAppsList: AllAppsList? = null
    private var mUiExecutor: Executor? = null

    override fun init(
        app: LauncherAppState, model: LauncherModel,
        dataModel: BgDataModel, allAppsList: AllAppsList, uiExecutor: Executor
    ) {
        mApp = app
        mModel = model
        mDataModel = dataModel
        mAllAppsList = allAppsList
        mUiExecutor = uiExecutor
    }

    final override fun run() {
        if (!mModel!!.isModelLoaded) {
            if (DEBUG_TASKS) {
                Log.d(TAG, "Ignoring model task since loader is pending=$this")
            }
            // Loader has not yet run.
            return
        }
        execute(mApp!!, mDataModel!!, mAllAppsList!!)
    }

    /**
     * Execute the actual task. Called on the worker thread.
     */
    abstract fun execute(app: LauncherAppState, dataModel: BgDataModel, apps: AllAppsList)

    /**
     * Schedules a {@param task} to be executed on the current callbacks.
     */
    fun scheduleCallbackTask(task: CallbackTask) {
        val model = mModel!!
        val callbacks = model.callback
        mUiExecutor!!.execute {
            val cb = model.callback
            if (callbacks === cb && cb != null) {
                task.execute(callbacks)
            }
        }
    }

    // Updates from model task, do not deal with icon position in hotseat. Also no need to
    // verify changes as the ModelTasks always push the changes to callbacks
    open val modelWriter: ModelWriter
        get() = mModel!!.getWriter(false /* hasVerticalHotseat */, false /* verifyChanges */)

    open fun bindUpdatedWorkspaceItems(updatedShortcuts: ArrayList<WorkspaceItemInfo>) {
        if (updatedShortcuts.isNotEmpty()) {
            scheduleCallbackTask { c -> c.bindWorkspaceItemsChanged(updatedShortcuts) }
        }
    }

    open fun bindDeepShortcuts(dataModel: BgDataModel) {
        val shortcutMapCopy = HashMap<ComponentKey, Int>(dataModel.deepShortcutMap)
        scheduleCallbackTask { callbacks -> callbacks.bindDeepShortcutMap(shortcutMapCopy) }
    }

    open fun bindUpdatedWidgets(dataModel: BgDataModel) {
        val widgets = dataModel.widgetsModel.getWidgetsList(mApp!!.context)
        scheduleCallbackTask { c -> c.bindAllWidgets(widgets) }
    }

    open fun deleteAndBindComponentsRemoved(matcher: ItemInfoMatcher) {
        modelWriter.deleteItemsFromDatabase(matcher)

        // Call the components-removed callback
        scheduleCallbackTask { c -> c.bindWorkspaceComponentsRemoved(matcher) }
    }

    open fun bindApplicationsIfNeeded() {
        val allAppsList = mAllAppsList!!
        if (allAppsList.getAndResetChangeFlag()) {
            val apps = allAppsList.copyData()
            scheduleCallbackTask { c -> c.bindAllApplications(apps) }
        }
    }

    companion object {
        private const val DEBUG_TASKS = false
        private const val TAG = "BaseModelUpdateTask"
    }
}
