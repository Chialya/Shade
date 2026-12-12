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

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageInstaller.SessionInfo
import android.os.UserHandle
import com.android.launcher3.util.PackageUserKey

abstract class PackageInstallerCompat {

    /**
     * @return a map of active installs to their progress
     */
    abstract fun updateAndGetActiveSessionCache(): HashMap<PackageUserKey, SessionInfo>

    /**
     * @return an active SessionInfo for `pkg` or null if none exists.
     */
    abstract fun getActiveSessionInfo(user: UserHandle, pkg: String): SessionInfo?

    abstract fun onStop()

    class PackageInstallInfo {
        @JvmField val componentName: ComponentName
        @JvmField val packageName: String
        @JvmField val state: Int
        @JvmField val progress: Int
        @JvmField val user: UserHandle

        private constructor(info: SessionInfo) {
            this.state = STATUS_INSTALLING
            this.packageName = info.appPackageName!!
            this.componentName = ComponentName(packageName, "")
            this.progress = (info.progress * 100f).toInt()
            this.user = getUserHandle(info)
        }

        constructor(packageName: String, state: Int, progress: Int, user: UserHandle) {
            this.state = state
            this.packageName = packageName
            this.componentName = ComponentName(packageName, "")
            this.progress = progress
            this.user = user
        }

        companion object {
            @JvmStatic
            fun fromInstallingState(info: SessionInfo): PackageInstallInfo = PackageInstallInfo(info)

            @JvmStatic
            fun fromState(state: Int, packageName: String, user: UserHandle): PackageInstallInfo =
                PackageInstallInfo(packageName, state, 0 /* progress */, user)
        }
    }

    abstract fun getAllVerifiedSessions(): List<SessionInfo>

    /**
     * Returns true if a promise icon was already added to the home screen for `sessionId`.
     * Applicable only for icons with flag FLAG_PROMISE_NEW_INSTALLS.
     */
    abstract fun promiseIconAddedForId(sessionId: Int): Boolean

    /**
     * Applicable only for icons with flag FLAG_PROMISE_NEW_INSTALLS.
     */
    abstract fun removePromiseIconId(sessionId: Int)

    companion object {
        // Set<String> of session ids of promise icons that have been added to the home screen
        // as FLAG_PROMISE_NEW_INSTALLS.
        const val PROMISE_ICON_IDS = "promise_icon_ids"

        const val STATUS_INSTALLED = 0
        const val STATUS_INSTALLING = 1
        const val STATUS_FAILED = 2

        private val sInstanceLock = Any()
        private var sInstance: PackageInstallerCompat? = null

        @JvmStatic
        fun getInstance(context: Context): PackageInstallerCompat {
            synchronized(sInstanceLock) {
                return sInstance ?: PackageInstallerCompatVL(context).also { sInstance = it }
            }
        }

        @JvmStatic
        fun getUserHandle(info: SessionInfo): UserHandle = info.user
    }
}
