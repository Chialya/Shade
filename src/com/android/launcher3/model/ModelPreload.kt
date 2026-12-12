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

import android.content.Context
import android.util.Log
import androidx.annotation.WorkerThread
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherModel
import com.android.launcher3.LauncherModel.ModelUpdateTask
import java.util.concurrent.Executor

/**
 * Utility class to preload LauncherModel
 */
open class ModelPreload : ModelUpdateTask {

    private var mApp: LauncherAppState? = null
    private var mModel: LauncherModel? = null
    private var mBgDataModel: BgDataModel? = null
    private var mAllAppsList: AllAppsList? = null

    final override fun init(
        app: LauncherAppState, model: LauncherModel, dataModel: BgDataModel,
        allAppsList: AllAppsList, uiExecutor: Executor
    ) {
        mApp = app
        mModel = model
        mBgDataModel = dataModel
        mAllAppsList = allAppsList
    }

    final override fun run() {
        val model = mModel!!
        model.startLoaderForResultsIfNotLoaded(
            LoaderResults(mApp!!, mBgDataModel!!, mAllAppsList!!, 0, null)
        )
        Log.d(TAG, "Preload completed : " + model.isModelLoaded)
        onComplete(model.isModelLoaded)
    }

    /**
     * Called when the task is complete
     */
    @WorkerThread
    open fun onComplete(isSuccess: Boolean) {
    }

    open fun start(context: Context) {
        LauncherAppState.getInstance(context).model.enqueueModelUpdateTask(this)
    }

    companion object {
        private const val TAG = "ModelPreload"
    }
}
