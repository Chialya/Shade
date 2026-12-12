/*
 * Copyright (C) 2019 The Android Open Source Project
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

package com.android.systemui.plugins

import android.content.ComponentName
import android.os.UserHandle
import com.android.systemui.plugins.annotations.ProvidesInterface

/**
 * Plugin interface which sends app launch events.
 */
@ProvidesInterface(action = AppLaunchEventsPlugin.ACTION, version = AppLaunchEventsPlugin.VERSION)
interface AppLaunchEventsPlugin : Plugin {

    /**
     * Receives onStartShortcut event from
     * com.android.launcher3.appprediction.PredictionAppTracker.
     */
    fun onStartShortcut(packageName: String, shortcutId: String, user: UserHandle, container: String)

    /**
     * Receives onStartApp event from
     * com.android.launcher3.appprediction.PredictionAppTracker.
     */
    fun onStartApp(componentName: ComponentName, user: UserHandle, container: String)

    /**
     * Receives onDismissApp event from
     * com.android.launcher3.appprediction.PredictionAppTracker.
     */
    fun onDismissApp(componentName: ComponentName, user: UserHandle, container: String)

    /**
     * Receives onReturnedToHome event from
     * com.android.launcher3.appprediction.PredictionAppTracker.
     */
    fun onReturnedToHome()

    companion object {
        const val ACTION = "com.android.systemui.action.PLUGIN_APP_EVENTS"
        const val VERSION = 1
    }
}
