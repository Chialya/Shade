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
package com.android.launcher3.testing

/**
 * Protocol for custom accessibility events for communication with UI Automation tests.
 */
object TestProtocol {
    const val GET_SCROLL_MESSAGE = "TAPL_GET_SCROLL"
    const val SCROLL_Y_FIELD = "scrollY"
    const val STATE_FIELD = "state"
    const val SWITCHED_TO_STATE_MESSAGE = "TAPL_SWITCHED_TO_STATE"
    const val SCROLL_FINISHED_MESSAGE = "TAPL_SCROLL_FINISHED"
    const val PAUSE_DETECTED_MESSAGE = "TAPL_PAUSE_DETECTED"
    const val RESPONSE_MESSAGE_POSTFIX = "_RESPONSE"
    const val NORMAL_STATE_ORDINAL = 0
    const val SPRING_LOADED_STATE_ORDINAL = 1
    const val OVERVIEW_STATE_ORDINAL = 2
    const val OVERVIEW_PEEK_STATE_ORDINAL = 3
    const val QUICK_SWITCH_STATE_ORDINAL = 4
    const val ALL_APPS_STATE_ORDINAL = 5
    const val BACKGROUND_APP_STATE_ORDINAL = 6

    @JvmStatic
    fun stateOrdinalToString(ordinal: Int): String? {
        return when (ordinal) {
            NORMAL_STATE_ORDINAL -> "Normal"
            SPRING_LOADED_STATE_ORDINAL -> "SpringLoaded"
            OVERVIEW_STATE_ORDINAL -> "Overview"
            OVERVIEW_PEEK_STATE_ORDINAL -> "OverviewPeek"
            QUICK_SWITCH_STATE_ORDINAL -> "QuickSwitch"
            ALL_APPS_STATE_ORDINAL -> "AllApps"
            BACKGROUND_APP_STATE_ORDINAL -> "Background"
            else -> null
        }
    }

    const val TEST_INFO_RESPONSE_FIELD = "response"

    const val REQUEST_HOME_TO_OVERVIEW_SWIPE_HEIGHT = "home-to-overview-swipe-height"
    const val REQUEST_BACKGROUND_TO_OVERVIEW_SWIPE_HEIGHT = "background-to-overview-swipe-height"
    const val REQUEST_ALL_APPS_TO_OVERVIEW_SWIPE_HEIGHT = "all-apps-to-overview-swipe-height"
    const val REQUEST_HOME_TO_ALL_APPS_SWIPE_HEIGHT = "home-to-all-apps-swipe-height"
    const val REQUEST_ICON_HEIGHT = "icon-height"
    const val REQUEST_HOTSEAT_TOP = "hotseat-top"
    const val REQUEST_IS_LAUNCHER_INITIALIZED = "is-launcher-initialized"
    const val REQUEST_FREEZE_APP_LIST = "freeze-app-list"
    const val REQUEST_UNFREEZE_APP_LIST = "unfreeze-app-list"
    const val REQUEST_APP_LIST_FREEZE_FLAGS = "app-list-freeze-flags"
    const val REQUEST_OVERVIEW_LEFT_GESTURE_MARGIN = "overview-left-margin"
    const val REQUEST_OVERVIEW_RIGHT_GESTURE_MARGIN = "overview-right-margin"
    const val REQUEST_TOTAL_PSS_KB = "total_pss"
    const val REQUEST_JAVA_LEAK = "java-leak"
    const val REQUEST_NATIVE_LEAK = "native-leak"

    @JvmField
    var sDebugTracing = false
    const val REQUEST_ENABLE_DEBUG_TRACING = "enable-debug-tracing"
    const val REQUEST_DISABLE_DEBUG_TRACING = "disable-debug-tracing"

    const val NO_BACKGROUND_TO_OVERVIEW_TAG = "b/138251824"
    const val NO_DRAG_TO_WORKSPACE = "b/138729456"
    const val APP_NOT_DISABLED = "b/139891609"
    const val NO_CONTEXT_MENU = "b/141770616"
}
