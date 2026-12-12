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

import com.android.launcher3.LauncherAppState
import com.android.launcher3.model.BgDataModel.Callbacks
import com.android.launcher3.util.ComponentKey
import java.lang.ref.WeakReference

/**
 * Helper class to handle results of [com.android.launcher3.model.LoaderTask].
 */
class LoaderResults(
    app: LauncherAppState, dataModel: BgDataModel,
    allAppsList: AllAppsList, pageToBindFirst: Int, callbacks: WeakReference<Callbacks>?
) : BaseLoaderResults(app, dataModel, allAppsList, pageToBindFirst, callbacks) {

    override fun bindDeepShortcuts() {
        val shortcutMapCopy: HashMap<ComponentKey, Int>
        synchronized(mBgDataModel) {
            shortcutMapCopy = HashMap(mBgDataModel.deepShortcutMap)
        }
        executeCallbacksTask({ c -> c.bindDeepShortcutMap(shortcutMapCopy) }, mUiExecutor)
    }

    override fun bindWidgets() {
        val widgets = mBgDataModel.widgetsModel.getWidgetsList(mApp.context)
        executeCallbacksTask({ c -> c.bindAllWidgets(widgets) }, mUiExecutor)
    }
}
