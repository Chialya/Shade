/*
 * Copyright (C) 2015 The Android Open Source Project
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

package com.android.launcher3.config

import com.android.launcher3.uioverrides.TogglableFlag

/**
 * Defines a set of flags used to control various launcher behaviors
 */
// BaseFlags throws in its constructor, so this class must never be instantiated (no object).
class FeatureFlags private constructor() : BaseFlags() {
    companion object {
        @JvmField
        val DRAG_HANDLE = TogglableFlag("DRAG_HANDLE_ACCESSIBILITY", false,
            "Show a drag handle when accessibility services are enabled.")

        // Enable moving the QSB on the 0th screen of the workspace
        @JvmField
        var QSB_ON_FIRST_SCREEN = true

        // When enabled add space for a search widget in the dock.
        @JvmField
        var HOTSEAT_WIDGET = false

        // When enabled load partner overrides from package.
        const val PARTNER_CUSTOMIZATION = false

        // When enabled maintain the app drawer grid separately from the workspace.
        const val MAINTAIN_DRAWER_GRID = false
    }
}
