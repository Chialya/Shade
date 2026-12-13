/*
 * Copyright (C) 2014 The Android Open Source Project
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

package com.android.launcher3

import android.content.pm.PackageManager
import android.content.res.Resources
import android.util.DisplayMetrics
import android.util.Log
import com.android.launcher3.config.FeatureFlags.Companion.PARTNER_CUSTOMIZATION
import com.android.launcher3.util.PackageManagerHelper.Companion.findSystemApk
import java.io.File

/**
 * Utilities to discover and interact with partner customizations. There can
 * only be one set of customizations on a device, and it must be bundled with
 * the system.
 */
class Partner private constructor(
    val packageName: String,
    val resources: Resources
) {

    fun hasDefaultLayout(): Boolean {
        val defaultLayout = resources.getIdentifier(RES_DEFAULT_LAYOUT, "xml", packageName)
        return defaultLayout != 0
    }

    fun hasFolder(): Boolean {
        val folder = resources.getIdentifier(RES_FOLDER, "xml", packageName)
        return folder != 0
    }

    fun hideDefaultWallpaper(): Boolean {
        val resId = resources.getIdentifier(RES_DEFAULT_WALLPAPER_HIDDEN, "bool", packageName)
        return resId != 0 && resources.getBoolean(resId)
    }

    val wallpaperDirectory: File?
        get() {
            val resId = resources.getIdentifier(RES_SYSTEM_WALLPAPER_DIR, "string", packageName)
            return if (resId != 0) File(resources.getString(resId)) else null
        }

    fun requiresFirstRunFlow(): Boolean {
        val resId = resources.getIdentifier(RES_REQUIRE_FIRST_RUN_FLOW, "bool", packageName)
        return resId != 0 && resources.getBoolean(resId)
    }

    fun applyInvariantDeviceProfileOverrides(inv: InvariantDeviceProfile, dm: DisplayMetrics) {
        var numRows = -1
        var numColumns = -1
        var iconSize = -1f

        try {
            var resId = resources.getIdentifier(RES_GRID_NUM_ROWS, "integer", packageName)
            if (resId > 0) {
                numRows = resources.getInteger(resId)
            }

            resId = resources.getIdentifier(RES_GRID_NUM_COLUMNS, "integer", packageName)
            if (resId > 0) {
                numColumns = resources.getInteger(resId)
            }

            resId = resources.getIdentifier(RES_GRID_ICON_SIZE_DP, "dimen", packageName)
            if (resId > 0) {
                val px = resources.getDimensionPixelSize(resId)
                iconSize = Utilities.dpiFromPx(px, dm)
            }
        } catch (ex: Resources.NotFoundException) {
            Log.e(TAG, "Invalid Partner grid resource!", ex)
            return
        }

        if (numRows > 0 && numColumns > 0) {
            inv.numRows = numRows
            inv.numColumns = numColumns
        }

        if (iconSize > 0) {
            inv.iconSize = iconSize
        }
    }

    companion object {
        const val TAG = "Launcher.Partner"

        /** Marker action used to discover partner */
        private const val ACTION_PARTNER_CUSTOMIZATION =
            "com.android.launcher3.action.PARTNER_CUSTOMIZATION"

        const val RES_FOLDER = "partner_folder"
        const val RES_WALLPAPERS = "partner_wallpapers"
        const val RES_DEFAULT_LAYOUT = "partner_default_layout"

        const val RES_DEFAULT_WALLPAPER_HIDDEN = "default_wallpapper_hidden"
        const val RES_SYSTEM_WALLPAPER_DIR = "system_wallpaper_directory"

        const val RES_REQUIRE_FIRST_RUN_FLOW = "requires_first_run_flow"

        /** These resources are used to override the device profile  */
        const val RES_GRID_NUM_ROWS = "grid_num_rows"
        const val RES_GRID_NUM_COLUMNS = "grid_num_columns"
        const val RES_GRID_ICON_SIZE_DP = "grid_icon_size_dp"

        private var sSearched = !PARTNER_CUSTOMIZATION
        private var sPartner: Partner? = null

        /**
         * Find and return partner details, or `null` if none exists.
         */
        @JvmStatic
        @Synchronized
        fun get(pm: PackageManager): Partner? {
            if (!sSearched) {
                val apkInfo = findSystemApk(ACTION_PARTNER_CUSTOMIZATION, pm)
                if (apkInfo != null) {
                    sPartner = Partner(apkInfo.first, apkInfo.second)
                }
                sSearched = true
            }
            return sPartner
        }
    }
}
