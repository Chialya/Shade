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

package com.android.launcher3.compat

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.UserHandle
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.LauncherAppWidgetProviderInfo
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.PackageUserKey

abstract class AppWidgetManagerCompat internal constructor(
    @JvmField internal val mContext: Context
) {

    @JvmField
    internal val mAppWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(mContext)

    open fun getLauncherAppWidgetInfo(appWidgetId: Int): LauncherAppWidgetProviderInfo? {
        if (appWidgetId <= LauncherAppWidgetInfo.CUSTOM_WIDGET_ID) {
            // Custom (plugin) widgets are not supported.
            return null
        }
        val info = mAppWidgetManager.getAppWidgetInfo(appWidgetId)
        return if (info == null) null
        else LauncherAppWidgetProviderInfo.fromProviderInfo(mContext, info)
    }

    abstract fun getAllProviders(packageUser: PackageUserKey?): List<AppWidgetProviderInfo>

    abstract fun bindAppWidgetIdIfAllowed(
        appWidgetId: Int, info: AppWidgetProviderInfo, options: Bundle?
    ): Boolean

    abstract fun findProvider(
        provider: ComponentName, user: UserHandle
    ): LauncherAppWidgetProviderInfo?

    abstract fun getAllProvidersMap(): HashMap<ComponentKey, AppWidgetProviderInfo>

    companion object {
        private val sInstanceLock = Any()
        private var sInstance: AppWidgetManagerCompat? = null

        @JvmStatic
        fun getInstance(context: Context): AppWidgetManagerCompat {
            synchronized(sInstanceLock) {
                return sInstance ?: AppWidgetManagerCompatVO(context.applicationContext)
                    .also { sInstance = it }
            }
        }
    }
}
