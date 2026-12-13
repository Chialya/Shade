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

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionCallback
import android.content.pm.PackageInstaller.SessionInfo
import android.content.pm.PackageManager
import android.os.UserHandle
import android.text.TextUtils
import android.util.SparseArray
import com.android.launcher3.LauncherAppState
import com.android.launcher3.SessionCommitReceiver
import com.android.launcher3.Utilities.getPrefs
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.icons.IconCache
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.IntArray
import com.android.launcher3.util.IntSet
import com.android.launcher3.util.PackageUserKey

open class PackageInstallerCompatVL internal constructor(context: Context) :
    PackageInstallerCompat() {

    internal val mActiveSessions = SparseArray<PackageUserKey>()
    internal val mInstaller: PackageInstaller = context.packageManager.packageInstaller
    private val mCache: IconCache = LauncherAppState.getInstance(context).iconCache
    private val mAppContext: Context = context.applicationContext
    private val mSessionVerifiedMap = HashMap<String, Boolean>()
    private val mLauncherApps: LauncherAppsCompat = LauncherAppsCompat.getInstance(context)
    private val mPromiseIconIds: IntSet

    private val mCallback: SessionCallback = object : SessionCallback() {

        override fun onCreated(sessionId: Int) {
            val sessionInfo = pushSessionDisplayToLauncher(sessionId)
            if (BaseFlags.LAUNCHER3_PROMISE_APPS_IN_ALL_APPS && sessionInfo != null) {
                val app = LauncherAppState.getInstanceNoCreate()
                app?.model?.onInstallSessionCreated(
                    PackageInstallInfo.fromInstallingState(sessionInfo))
            }

            tryQueuePromiseAppIcon(sessionInfo)
        }

        override fun onFinished(sessionId: Int, success: Boolean) {
            // For a finished session, we can't get the session info. So use the
            // packageName from our local cache.
            val key = mActiveSessions.get(sessionId)
            mActiveSessions.remove(sessionId)

            if (key != null && key.mPackageName != null) {
                val packageName = key.mPackageName!!
                sendUpdate(PackageInstallInfo.fromState(
                    if (success) STATUS_INSTALLED else STATUS_FAILED,
                    packageName, key.mUser!!))

                if (!success && BaseFlags.PROMISE_APPS_NEW_INSTALLS.get()
                    && mPromiseIconIds.contains(sessionId)) {
                    val appState = LauncherAppState.getInstanceNoCreate()
                    appState?.model?.onSessionFailure(packageName, key.mUser!!)
                    // If it is successful, the id is removed in the the package added flow.
                    removePromiseIconId(sessionId)
                }
            }
        }

        override fun onProgressChanged(sessionId: Int, progress: Float) {
            val session = verify(mInstaller.getSessionInfo(sessionId))
            if (session != null && session.appPackageName != null) {
                sendUpdate(PackageInstallInfo.fromInstallingState(session))
            }
        }

        override fun onActiveChanged(sessionId: Int, active: Boolean) {}

        override fun onBadgingChanged(sessionId: Int) {
            val sessionInfo = pushSessionDisplayToLauncher(sessionId)
            if (sessionInfo != null) {
                tryQueuePromiseAppIcon(sessionInfo)
            }
        }

        private fun pushSessionDisplayToLauncher(sessionId: Int): SessionInfo? {
            val session = verify(mInstaller.getSessionInfo(sessionId))
            if (session != null && session.appPackageName != null) {
                val user = getUserHandle(session)
                mActiveSessions.put(session.sessionId,
                    PackageUserKey(session.appPackageName, user))
                addSessionInfoToCache(session, user)
                val app = LauncherAppState.getInstanceNoCreate()
                session.appPackageName?.let { app?.model?.updateSessionDisplayInfo(it, user) }
                return session
            }
            return null
        }
    }

    init {
        mLauncherApps.registerSessionCallback(MODEL_EXECUTOR, mCallback)
        mPromiseIconIds = IntSet.wrap(IntArray.fromConcatString(
            getPrefs(context).getString(PROMISE_ICON_IDS, "")!!))

        cleanUpPromiseIconIds()
    }

    private fun cleanUpPromiseIconIds() {
        val existingIds = IntArray()
        for (info in updateAndGetActiveSessionCache().values) {
            existingIds.add(info.sessionId)
        }
        val idsToRemove = IntArray()

        for (i in mPromiseIconIds.size() - 1 downTo 0) {
            if (!existingIds.contains(mPromiseIconIds.array.get(i))) {
                idsToRemove.add(mPromiseIconIds.array.get(i))
            }
        }
        for (i in idsToRemove.size() - 1 downTo 0) {
            mPromiseIconIds.array.removeValue(idsToRemove.get(i))
        }
    }

    override fun updateAndGetActiveSessionCache(): HashMap<PackageUserKey, SessionInfo> {
        val activePackages = HashMap<PackageUserKey, SessionInfo>()
        for (info in getAllVerifiedSessions()) {
            addSessionInfoToCache(info, getUserHandle(info))
            if (info.appPackageName != null) {
                activePackages[PackageUserKey(info.appPackageName, getUserHandle(info))] = info
                mActiveSessions.put(info.sessionId,
                    PackageUserKey(info.appPackageName, getUserHandle(info)))
            }
        }
        return activePackages
    }

    override fun getActiveSessionInfo(user: UserHandle, pkg: String): SessionInfo? {
        for (info in getAllVerifiedSessions()) {
            var match = pkg == info.appPackageName
            if (user != getUserHandle(info)) {
                match = false
            }
            if (match) {
                return info
            }
        }
        return null
    }

    internal fun addSessionInfoToCache(info: SessionInfo, user: UserHandle) {
        val packageName = info.appPackageName
        if (packageName != null) {
            mCache.cachePackageInstallInfo(packageName, user, info.appIcon,
                info.appLabel)
        }
    }

    override fun onStop() {
        mLauncherApps.unregisterSessionCallback(mCallback)
    }

    internal fun sendUpdate(info: PackageInstallInfo) {
        val app = LauncherAppState.getInstanceNoCreate()
        app?.model?.setPackageState(info)
    }

    /**
     * Add a promise app icon to the workspace iff:
     * - The settings for it are enabled
     * - The user installed the app
     * - There is an app icon and label (For apps with no launching activity, no icon is provided).
     * - The app is not already installed
     * - A promise icon for the session has not already been created
     */
    private fun tryQueuePromiseAppIcon(sessionInfo: SessionInfo?) {
        if (BaseFlags.PROMISE_APPS_NEW_INSTALLS.get()
            && SessionCommitReceiver.isEnabled(mAppContext)
            && verify(sessionInfo) != null
            && sessionInfo!!.installReason == PackageManager.INSTALL_REASON_USER
            && sessionInfo.appIcon != null
            && !TextUtils.isEmpty(sessionInfo.appLabel)
            && !mPromiseIconIds.contains(sessionInfo.sessionId)
            && mLauncherApps.getApplicationInfo(sessionInfo.appPackageName, 0,
                getUserHandle(sessionInfo)) == null) {
            SessionCommitReceiver.queuePromiseAppIconAddition(mAppContext, sessionInfo)
            mPromiseIconIds.add(sessionInfo.sessionId)
            updatePromiseIconPrefs()
        }
    }

    private fun verify(sessionInfo: SessionInfo?): SessionInfo? {
        if (sessionInfo == null
            || sessionInfo.installerPackageName == null
            || TextUtils.isEmpty(sessionInfo.appPackageName)) {
            return null
        }
        val pkg = sessionInfo.installerPackageName!!
        synchronized(mSessionVerifiedMap) {
            if (!mSessionVerifiedMap.containsKey(pkg)) {
                val launcherApps = LauncherAppsCompat.getInstance(mAppContext)
                val hasSystemFlag = launcherApps.getApplicationInfo(pkg,
                    ApplicationInfo.FLAG_SYSTEM, getUserHandle(sessionInfo)) != null
                mSessionVerifiedMap[pkg] = DEBUG || hasSystemFlag
            }
        }
        return if (mSessionVerifiedMap[pkg]!!) sessionInfo else null
    }

    override fun getAllVerifiedSessions(): List<SessionInfo> {
        val list: MutableList<SessionInfo> = ArrayList(mLauncherApps.getAllPackageInstallerSessions())
        val it = list.iterator()
        while (it.hasNext()) {
            if (verify(it.next()) == null) {
                it.remove()
            }
        }
        return list
    }

    override fun promiseIconAddedForId(sessionId: Int): Boolean =
        mPromiseIconIds.contains(sessionId)

    override fun removePromiseIconId(sessionId: Int) {
        if (mPromiseIconIds.contains(sessionId)) {
            mPromiseIconIds.array.removeValue(sessionId)
            updatePromiseIconPrefs()
        }
    }

    private fun updatePromiseIconPrefs() {
        getPrefs(mAppContext).edit()
            .putString(PROMISE_ICON_IDS, mPromiseIconIds.array.toConcatString())
            .apply()
    }

    companion object {
        private const val DEBUG = false
    }
}
