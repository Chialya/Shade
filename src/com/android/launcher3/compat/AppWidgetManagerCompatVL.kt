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

import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.UserHandle
import android.os.UserManager
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.LauncherAppWidgetProviderInfo
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.PackageUserKey

internal abstract class AppWidgetManagerCompatVL(context: Context) :
    AppWidgetManagerCompat(context) {

    private val mUserManager: UserManager =
        context.getSystemService(Context.USER_SERVICE) as UserManager

    override fun bindAppWidgetIdIfAllowed(
        appWidgetId: Int, info: AppWidgetProviderInfo, options: Bundle?
    ): Boolean {
        if (BaseFlags.GO_DISABLE_WIDGETS) {
            return false
        }
        if (appWidgetId <= LauncherAppWidgetInfo.CUSTOM_WIDGET_ID) {
            return true
        }
        return mAppWidgetManager.bindAppWidgetIdIfAllowed(
            appWidgetId, info.profile, info.provider, options)
    }

    override fun findProvider(
        provider: ComponentName, user: UserHandle
    ): LauncherAppWidgetProviderInfo? {
        if (BaseFlags.GO_DISABLE_WIDGETS) {
            return null
        }
        for (info in getAllProviders(PackageUserKey(provider.packageName, user))) {
            if (info.provider == provider) {
                return LauncherAppWidgetProviderInfo.fromProviderInfo(mContext, info)
            }
        }
        return null
    }

    override fun getAllProvidersMap(): HashMap<ComponentKey, AppWidgetProviderInfo> {
        val result = HashMap<ComponentKey, AppWidgetProviderInfo>()
        if (BaseFlags.GO_DISABLE_WIDGETS) {
            return result
        }
        for (user in mUserManager.userProfiles) {
            for (info in mAppWidgetManager.getInstalledProvidersForProfile(user)) {
                result[ComponentKey(info.provider, user)] = info
            }
        }
        return result
    }
}
