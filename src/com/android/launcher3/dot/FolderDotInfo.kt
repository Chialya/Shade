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

package com.android.launcher3.dot

import android.view.ViewDebug
import com.android.launcher3.Utilities

/**
 * Subclass of DotInfo that only contains the dot count, which is
 * the sum of all the Folder's items' notifications (each counts as 1).
 */
class FolderDotInfo : DotInfo() {

    private var mNumNotifications = 0

    fun addDotInfo(dotToAdd: DotInfo?) {
        if (dotToAdd == null) {
            return
        }
        mNumNotifications += dotToAdd.notificationKeys.size
        mNumNotifications = Utilities.boundToRange(
            mNumNotifications, MIN_COUNT, MAX_COUNT)
    }

    fun subtractDotInfo(dotToSubtract: DotInfo?) {
        if (dotToSubtract == null) {
            return
        }
        mNumNotifications -= dotToSubtract.notificationKeys.size
        mNumNotifications = Utilities.boundToRange(
            mNumNotifications, MIN_COUNT, MAX_COUNT)
    }

    override val notificationCount: Int
        get() = mNumNotifications

    @ViewDebug.ExportedProperty(category = "launcher")
    fun hasDot(): Boolean = mNumNotifications > 0

    companion object {
        private const val MIN_COUNT = 0
    }
}
