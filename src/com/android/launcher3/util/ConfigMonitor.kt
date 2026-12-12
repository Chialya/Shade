package com.android.launcher3.util

/**
 * Copyright (C) 2015 The Android Open Source Project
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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Point
import android.util.Log
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import java.util.function.Consumer

/**
 * [BroadcastReceiver] which watches configuration changes and
 * notifies the callback in case changes which affect the device profile occur.
 */
open class ConfigMonitor(private val mContext: Context, callback: Consumer<Context>?) :
    BroadcastReceiver(), DefaultDisplay.DisplayInfoChangeListener {

    private val mTmpPoint1 = Point()
    private val mTmpPoint2 = Point()

    private val mFontScale: Float
    private val mDensity: Int

    private val mDisplayId: Int
    private val mRealSize: Point
    private val mSmallestSize: Point
    private val mLargestSize: Point

    private var mCallback: Consumer<Context>? = callback

    init {
        val config = mContext.resources.configuration
        mFontScale = config.fontScale
        mDensity = config.densityDpi

        val display = DefaultDisplay.INSTANCE.get(mContext)
        display.addChangeListener(this)
        val displayInfo = display.info
        mDisplayId = displayInfo.id

        mRealSize = Point(displayInfo.realSize)
        mSmallestSize = Point(displayInfo.smallestSize)
        mLargestSize = Point(displayInfo.largestSize)

        // Listen for configuration change
        mContext.registerReceiver(this, IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED))
    }

    override fun onReceive(context: Context, intent: Intent) {
        val config = context.resources.configuration
        if (mFontScale != config.fontScale || mDensity != config.densityDpi) {
            Log.d(TAG, "Configuration changed.")
            notifyChange()
        }
    }

    override fun onDisplayInfoChanged(info: DefaultDisplay.Info, flags: Int) {
        if (info.id != mDisplayId) {
            return
        }
        mTmpPoint1.set(info.realSize.x, info.realSize.y)
        if (mRealSize != mTmpPoint1 && !mRealSize.equals(mTmpPoint1.y, mTmpPoint1.x)) {
            Log.d(TAG, String.format("Display size changed from %s to %s", mRealSize, mTmpPoint1))
            notifyChange()
            return
        }

        mTmpPoint1.set(info.smallestSize.x, info.smallestSize.y)
        mTmpPoint2.set(info.largestSize.x, info.largestSize.y)
        if (mSmallestSize != mTmpPoint1 || mLargestSize != mTmpPoint2) {
            Log.d(TAG, String.format("Available size changed from [%s, %s] to [%s, %s]",
                mSmallestSize, mLargestSize, mTmpPoint1, mTmpPoint2))
            notifyChange()
        }
    }

    @Synchronized
    private fun notifyChange() {
        val callback = mCallback
        if (callback != null) {
            mCallback = null
            MAIN_EXECUTOR.execute { callback.accept(mContext) }
        }
    }

    fun unregister() {
        try {
            mContext.unregisterReceiver(this)
            val display = DefaultDisplay.INSTANCE.get(mContext)
            display.removeChangeListener(this)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to unregister config monitor", e)
        }
    }

    private companion object {
        const val TAG = "ConfigMonitor"
    }
}
