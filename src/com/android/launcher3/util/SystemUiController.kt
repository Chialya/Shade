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
package com.android.launcher3.util

import android.view.Window
import android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS

/**
 * Utility class to manage various window flags to control system UI.
 */
open class SystemUiController(private val mWindow: Window) {

    private val mStates = kotlin.IntArray(5)

    fun updateUiState(uiState: Int, isLight: Boolean) {
        updateUiState(uiState, if (isLight)
            FLAG_LIGHT_NAV or FLAG_LIGHT_STATUS else FLAG_DARK_NAV or FLAG_DARK_STATUS)
    }

    fun updateUiState(uiState: Int, flags: Int) {
        if (mStates[uiState] == flags) {
            return
        }
        mStates[uiState] = flags

        val controller = mWindow.insetsController ?: return

        val oldAppearance = controller.systemBarsAppearance and APPEARANCE_MASK
        // Apply the state flags in priority order
        var newAppearance = oldAppearance
        for (stateFlag in mStates) {
            if (stateFlag and FLAG_LIGHT_NAV != 0) {
                newAppearance = newAppearance or APPEARANCE_LIGHT_NAVIGATION_BARS
            } else if (stateFlag and FLAG_DARK_NAV != 0) {
                newAppearance = newAppearance and APPEARANCE_LIGHT_NAVIGATION_BARS.inv()
            }

            if (stateFlag and FLAG_LIGHT_STATUS != 0) {
                newAppearance = newAppearance or APPEARANCE_LIGHT_STATUS_BARS
            } else if (stateFlag and FLAG_DARK_STATUS != 0) {
                newAppearance = newAppearance and APPEARANCE_LIGHT_STATUS_BARS.inv()
            }
        }

        if (newAppearance != oldAppearance) {
            controller.setSystemBarsAppearance(newAppearance, APPEARANCE_MASK)
        }
    }

    override fun toString(): String = "mStates=" + mStates.contentToString()

    companion object {
        // Various UI states in increasing order of priority
        const val UI_STATE_BASE_WINDOW = 0
        const val UI_STATE_ALL_APPS = 1
        const val UI_STATE_WIDGET_BOTTOM_SHEET = 2
        const val UI_STATE_ROOT_VIEW = 3
        const val UI_STATE_OVERVIEW = 4

        const val FLAG_LIGHT_NAV = 1 shl 0
        const val FLAG_DARK_NAV = 1 shl 1
        const val FLAG_LIGHT_STATUS = 1 shl 2
        const val FLAG_DARK_STATUS = 1 shl 3

        private const val APPEARANCE_MASK =
            APPEARANCE_LIGHT_NAVIGATION_BARS or APPEARANCE_LIGHT_STATUS_BARS
    }
}
