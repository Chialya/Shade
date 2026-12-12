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

package com.android.launcher3.icons

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.Intent.ACTION_MANAGED_PROFILE_ADDED
import android.content.Intent.ACTION_MANAGED_PROFILE_REMOVED
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.UserHandle
import android.os.UserManager
import com.android.launcher3.icons.cache.BaseIconCache

/**
 * Wrapper class to provide access to [BaseIconFactory] and also to provide pool of this class
 * that are threadsafe.
 */
class SimpleIconCache(
    context: Context, dbFileName: String?, bgLooper: Looper, iconDpi: Int,
    iconPixelSize: Int, inMemoryCache: Boolean
) : BaseIconCache(context, dbFileName, bgLooper, iconDpi, iconPixelSize, inMemoryCache) {

    private val mUserSerialMap = HashMap<UserHandle, Long>(2)
    private val mUserManager: UserManager = context.getSystemService(UserManager::class.java)

    init {
        // Listen for user cache changes.
        val filter = IntentFilter(ACTION_MANAGED_PROFILE_ADDED)
        filter.addAction(ACTION_MANAGED_PROFILE_REMOVED)
        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                resetUserCache()
            }
        }, filter, null, Handler(bgLooper), 0)
    }

    override fun getSerialNumberForUser(user: UserHandle): Long {
        synchronized(mUserSerialMap) {
            val serial = mUserSerialMap[user]
            if (serial != null) {
                return serial
            }
            val resolvedSerial = mUserManager.getSerialNumberForUser(user)
            mUserSerialMap[user] = resolvedSerial
            return resolvedSerial
        }
    }

    private fun resetUserCache() {
        synchronized(mUserSerialMap) {
            mUserSerialMap.clear()
        }
    }

    override fun isInstantApp(info: ApplicationInfo): Boolean {
        // Use the public PackageManager API instead of the hidden ApplicationInfo method.
        return mPackageManager.isInstantApp(info.packageName)
    }

    override fun getIconFactory(): BaseIconFactory = IconFactory.obtain(mContext)

    companion object {
        private var sIconCache: SimpleIconCache? = null
        private val CACHE_LOCK = Any()

        @JvmStatic
        fun getIconCache(context: Context): SimpleIconCache {
            synchronized(CACHE_LOCK) {
                sIconCache?.let { return it }
                val inMemoryCache =
                        context.resources.getBoolean(R.bool.simple_cache_enable_im_memory)
                val dbFileName = context.getString(R.string.cache_db_name)

                val bgThread = HandlerThread("simple-icon-cache")
                bgThread.start()

                return SimpleIconCache(context.applicationContext, dbFileName,
                        bgThread.looper, context.resources.configuration.densityDpi,
                        context.resources.getDimensionPixelSize(R.dimen.default_icon_bitmap_size),
                        inMemoryCache).also { sIconCache = it }
            }
        }
    }
}
