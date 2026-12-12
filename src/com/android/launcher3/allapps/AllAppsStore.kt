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
package com.android.launcher3.allapps

import android.view.ViewGroup
import com.android.launcher3.AppInfo
import com.android.launcher3.AppInfo.Companion.COMPONENT_KEY_COMPARATOR
import com.android.launcher3.AppInfo.Companion.EMPTY_ARRAY
import com.android.launcher3.BubbleTextView
import com.android.launcher3.ItemInfo
import com.android.launcher3.PromiseAppInfo
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.PackageUserKey
import java.util.Arrays
import java.util.function.Consumer
import java.util.function.Predicate

/**
 * A utility class to maintain the collection of all apps.
 */
class AllAppsStore {

    private val mTempKey = PackageUserKey(null, null)
    private val mTempInfo = AppInfo()

    private var mApps: Array<AppInfo> = EMPTY_ARRAY

    private val mUpdateListeners: MutableList<OnUpdateListener> = ArrayList()
    private val mIconContainers = ArrayList<ViewGroup>()

    var deferUpdatesFlags = 0
        private set
    private var mUpdatePending = false

    /**
     * The current set of apps.
     */
    var apps: Array<AppInfo>
        get() = mApps
        set(apps) {
            mApps = apps
            notifyUpdate()
        }

    fun getApp(key: ComponentKey): AppInfo? {
        mTempInfo.componentName = key.componentName
        mTempInfo.user = key.user
        val index = Arrays.binarySearch(mApps, mTempInfo, COMPONENT_KEY_COMPARATOR)
        return if (index < 0) null else mApps[index]
    }

    fun enableDeferUpdates(flag: Int) {
        deferUpdatesFlags = deferUpdatesFlags or flag
    }

    fun disableDeferUpdates(flag: Int) {
        deferUpdatesFlags = deferUpdatesFlags and flag.inv()
        if (deferUpdatesFlags == 0 && mUpdatePending) {
            notifyUpdate()
            mUpdatePending = false
        }
    }

    fun disableDeferUpdatesSilently(flag: Int) {
        deferUpdatesFlags = deferUpdatesFlags and flag.inv()
    }

    private fun notifyUpdate() {
        if (deferUpdatesFlags != 0) {
            mUpdatePending = true
            return
        }
        val count = mUpdateListeners.size
        for (i in 0 until count) {
            mUpdateListeners[i].onAppsUpdated()
        }
    }

    fun addUpdateListener(listener: OnUpdateListener) {
        mUpdateListeners.add(listener)
    }

    fun removeUpdateListener(listener: OnUpdateListener) {
        mUpdateListeners.remove(listener)
    }

    fun registerIconContainer(container: ViewGroup?) {
        if (container != null) {
            mIconContainers.add(container)
        }
    }

    fun unregisterIconContainer(container: ViewGroup?) {
        mIconContainers.remove(container)
    }

    fun updateNotificationDots(updatedDots: Predicate<PackageUserKey>) {
        updateAllIcons { child ->
            val info = child.tag
            if (info is ItemInfo) {
                if (mTempKey.updateFromItemInfo(info) && updatedDots.test(mTempKey)) {
                    child.applyDotState(info, true /* animate */)
                }
            }
        }
    }

    fun updatePromiseAppProgress(app: PromiseAppInfo) {
        updateAllIcons { child ->
            if (child.tag === app) {
                child.applyProgressLevel(app.level)
            }
        }
    }

    private fun updateAllIcons(action: Consumer<BubbleTextView>) {
        for (i in mIconContainers.indices.reversed()) {
            val parent = mIconContainers[i]
            val childCount = parent.childCount

            for (j in 0 until childCount) {
                val child = parent.getChildAt(j)
                if (child is BubbleTextView) {
                    action.accept(child)
                }
            }
        }
    }

    fun interface OnUpdateListener {
        fun onAppsUpdated()
    }

    companion object {
        // Defer updates flag used to defer all apps updates to the next draw.
        const val DEFER_UPDATES_NEXT_DRAW = 1 shl 0
        // Defer updates flag used to defer all apps updates by a test's request.
        const val DEFER_UPDATES_TEST = 1 shl 1
    }
}
