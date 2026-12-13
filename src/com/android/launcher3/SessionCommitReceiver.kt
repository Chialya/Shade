/*
 * Copyright (C) 2008 The Android Open Source Project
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

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionInfo
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.UserHandle
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import androidx.annotation.WorkerThread
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.compat.PackageInstallerCompat
import com.android.launcher3.compat.PackageInstallerCompat.Companion.getUserHandle
import com.android.launcher3.util.Executors

/**
 * BroadcastReceiver to handle session commit intent.
 */
class SessionCommitReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (!isEnabled(context)) {
            // User has decided to not add icons on homescreen.
            return
        }

        val info = intent.getParcelableExtra(PackageInstaller.EXTRA_SESSION, SessionInfo::class.java)
        val user = intent.getParcelableExtra(Intent.EXTRA_USER, UserHandle::class.java)

        if (PackageInstaller.ACTION_SESSION_COMMITTED != intent.action ||
            info == null || user == null
        ) {
            // Invalid intent.
            return
        }

        val packageInstallerCompat = PackageInstallerCompat.getInstance(context)
        if (TextUtils.isEmpty(info.appPackageName) ||
            info.installReason != PackageManager.INSTALL_REASON_USER ||
            packageInstallerCompat.promiseIconAddedForId(info.sessionId)
        ) {
            packageInstallerCompat.removePromiseIconId(info.sessionId)
            return
        }

        queueAppIconAddition(context, info.appPackageName!!, user)
    }

    companion object {
        private const val TAG = "SessionCommitReceiver"

        // The content provider for the add to home screen setting. It should be of the format:
        // <package name>.addtohomescreen
        private const val MARKER_PROVIDER_PREFIX = ".addtohomescreen"

        // Preference key for automatically adding icon to homescreen.
        const val ADD_ICON_PREFERENCE_KEY = "pref_add_icon_to_home"
        const val ADD_ICON_PREFERENCE_INITIALIZED_KEY = "pref_add_icon_to_home_initialized"

        @JvmStatic
        fun queuePromiseAppIconAddition(context: Context, sessionInfo: SessionInfo) {
            val packageName = sessionInfo.appPackageName
            val activities = LauncherAppsCompat.getInstance(context)
                .getActivityList(packageName, getUserHandle(sessionInfo))
            if (activities == null || activities.isEmpty()) {
                // Ensure application isn't already installed.
                queueAppIconAddition(
                    context, packageName!!, sessionInfo.appLabel,
                    sessionInfo.appIcon, getUserHandle(sessionInfo)
                )
            }
        }

        @JvmStatic
        fun queueAppIconAddition(context: Context, packageName: String, user: UserHandle) {
            val activities = LauncherAppsCompat.getInstance(context)
                .getActivityList(packageName, user)
            if (activities == null || activities.isEmpty()) {
                // no activity found
                return
            }
            queueAppIconAddition(context, packageName, activities[0].label, null, user)
        }

        @Suppress("DEPRECATION")
        private fun queueAppIconAddition(
            context: Context, packageName: String,
            label: CharSequence?, icon: Bitmap?, user: UserHandle
        ) {
            val data = Intent()
            data.putExtra(
                Intent.EXTRA_SHORTCUT_INTENT, Intent().setComponent(
                    ComponentName(packageName, "")
                ).setPackage(packageName)
            )
            data.putExtra(Intent.EXTRA_SHORTCUT_NAME, label)
            data.putExtra(Intent.EXTRA_SHORTCUT_ICON, icon)

            InstallShortcutReceiver.queueApplication(data, user, context)
        }

        @JvmStatic
        fun isEnabled(context: Context): Boolean {
            return Utilities.getPrefs(context).getBoolean(ADD_ICON_PREFERENCE_KEY, true)
        }

        @JvmStatic
        fun applyDefaultUserPrefs(context: Context) {
            val prefs = Utilities.getPrefs(context)
            if (prefs.all.isEmpty()) {
                // This logic assumes that the code is the first thing that is executed (before any
                // shared preference is written).
                // TODO: Move this logic to DB upgrade once we have proper support for db downgrade
                // If it is a fresh start, just apply the default value. We use prefs.isEmpty() to infer
                // a fresh start as put preferences always contain some values corresponding to current
                // grid.
                prefs.edit().putBoolean(ADD_ICON_PREFERENCE_KEY, true).apply()
            } else if (!prefs.contains(ADD_ICON_PREFERENCE_INITIALIZED_KEY)) {
                val appContext = context.applicationContext
                Executors.THREAD_POOL_EXECUTOR.execute { initPrefFromMarketApp(appContext) }
            }
        }

        @WorkerThread
        private fun initPrefFromMarketApp(context: Context) {
            val addIconToHomeScreenEnabled = readValueFromMarketApp(context)
            Utilities.getPrefs(context).edit()
                .putBoolean(ADD_ICON_PREFERENCE_KEY, addIconToHomeScreenEnabled)
                .putBoolean(ADD_ICON_PREFERENCE_INITIALIZED_KEY, true)
                .apply()
        }

        private fun readValueFromMarketApp(context: Context): Boolean {
            // Get the marget package
            val ri = context.packageManager.resolveActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MARKET),
                PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY
            ) ?: return true

            var c: Cursor? = null
            try {
                c = context.contentResolver.query(
                    Uri.parse(
                        "content://" + ri.activityInfo.packageName +
                                MARKER_PROVIDER_PREFIX
                    ),
                    null, null, null, null
                )
                if (c!!.moveToNext()) {
                    return c.getInt(c.getColumnIndexOrThrow(Settings.NameValueTable.VALUE)) != 0
                }
            } catch (e: Exception) {
                Log.d(TAG, "Error reading add to homescreen preference", e)
            } finally {
                c?.close()
            }
            return true
        }
    }
}
