/*
 * Copyright (C) 2013 The Android Open Source Project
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

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.util.Log
import com.android.launcher3.InvariantDeviceProfile.Companion.CHANGE_FLAG_ICON_PARAMS
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.compat.PackageInstallerCompat
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.icons.IconCache
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.notification.NotificationListener
import com.android.launcher3.util.MainThreadInitializedObject
import com.android.launcher3.util.Preconditions
import com.android.launcher3.util.SecureSettingsObserver
import com.android.launcher3.util.SecureSettingsObserver.Companion.newNotificationSettingsObserver

class LauncherAppState private constructor(context: Context) {

    val context: Context
    val model: LauncherModel
    val iconCache: IconCache
    val widgetCache: WidgetPreviewLoader
    val invariantDeviceProfile: InvariantDeviceProfile
    private val mNotificationDotsObserver: SecureSettingsObserver?

    init {
        if (getLocalProvider(context) == null) {
            throw RuntimeException(
                "Initializing LauncherAppState in the absence of LauncherProvider"
            )
        }
        Log.v(Launcher.TAG, "LauncherAppState initiated")
        Preconditions.assertUIThread()
        this.context = context

        invariantDeviceProfile = InvariantDeviceProfile.INSTANCE.get(context)
        iconCache = IconCache(context, invariantDeviceProfile)
        widgetCache = WidgetPreviewLoader(context, iconCache)
        model = LauncherModel(this, iconCache, AppFilter.newInstance(context))

        LauncherAppsCompat.getInstance(context).addOnAppsChangedCallback(model)

        // Register intent receivers
        val filter = IntentFilter()
        filter.addAction(Intent.ACTION_LOCALE_CHANGED)
        // For handling managed profiles
        filter.addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
        filter.addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
        filter.addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
        filter.addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
        filter.addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)

        if (BaseFlags.IS_DOGFOOD_BUILD) {
            filter.addAction(ACTION_FORCE_ROLOAD)
        }
        BaseFlags.APP_SEARCH_IMPROVEMENTS.addChangeListener(context) { model.forceReload() }

        context.registerReceiver(model, filter)
        UserManagerCompat.getInstance(context).enableAndResetCache()
        invariantDeviceProfile.addOnChangeListener { changeFlags, idp ->
            onIdpChanged(changeFlags, idp)
        }
        Handler(Looper.getMainLooper()).post {
            invariantDeviceProfile.verifyConfigChangedInBackground(context)
        }

        if (!context.resources.getBoolean(R.bool.notification_dots_enabled)) {
            mNotificationDotsObserver = null
        } else {
            // Register an observer to rebind the notification listener when dots are re-enabled.
            val observer = newNotificationSettingsObserver(context) { enabled ->
                onNotificationSettingsChanged(enabled)
            }
            mNotificationDotsObserver = observer
            observer.register()
            observer.dispatchOnChange()
        }
    }

    private fun onNotificationSettingsChanged(areNotificationDotsEnabled: Boolean) {
        if (areNotificationDotsEnabled) {
            NotificationListenerService.requestRebind(
                ComponentName(context, NotificationListener::class.java)
            )
        }
    }

    private fun onIdpChanged(changeFlags: Int, idp: InvariantDeviceProfile) {
        if (changeFlags == 0) {
            return
        }

        if ((changeFlags and CHANGE_FLAG_ICON_PARAMS) != 0) {
            LauncherIcons.clearPool()
            iconCache.updateIconParams(idp.fillResIconDpi, idp.iconBitmapSize)
            widgetCache.refresh()
        }

        model.forceReload()
    }

    /**
     * Call from Application.onTerminate(), which is not guaranteed to ever be called.
     */
    fun onTerminate() {
        context.unregisterReceiver(model)
        val launcherApps = LauncherAppsCompat.getInstance(context)
        launcherApps.removeOnAppsChangedCallback(model)
        PackageInstallerCompat.getInstance(context).onStop()
        mNotificationDotsObserver?.unregister()
    }

    fun setLauncher(launcher: Launcher?): LauncherModel {
        getLocalProvider(context)!!.setLauncherProviderChangeListener(launcher)
        model.initialize(launcher)
        return model
    }

    companion object {
        const val ACTION_FORCE_ROLOAD = "force-reload-launcher"

        // We do not need any synchronization for this variable as its only written on UI thread.
        private val INSTANCE = MainThreadInitializedObject { context -> LauncherAppState(context) }

        @JvmStatic
        fun getInstance(context: Context?): LauncherAppState {
            return INSTANCE.get(context!!)
        }

        @JvmStatic
        fun getInstanceNoCreate(): LauncherAppState? {
            return INSTANCE.noCreate
        }

        /**
         * Shorthand for [invariantDeviceProfile]
         */
        @JvmStatic
        fun getIDP(context: Context?): InvariantDeviceProfile {
            return InvariantDeviceProfile.INSTANCE.get(context!!)
        }

        private fun getLocalProvider(context: Context): LauncherProvider? {
            context.contentResolver
                .acquireContentProviderClient(LauncherProvider.AUTHORITY).use { cl ->
                    return cl?.localContentProvider as LauncherProvider?
                }
        }
    }
}
