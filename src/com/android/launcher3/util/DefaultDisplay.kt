/*
 * Copyright (C) 2019 The Android Open Source Project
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
package com.android.launcher3.util

import android.content.Context
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.display.DisplayManager.DisplayListener
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR

/**
 * Utility class to cache properties of default display to avoid a system RPC on every call.
 */
class DefaultDisplay private constructor(context: Context) : DisplayListener {

    // Window context for the default display, needed for WindowMetrics.
    private val mWindowContext: Context
    private val mId: Int
    private val mListeners = ArrayList<DisplayInfoChangeListener>()
    private val mChangeHandler: Handler

    var info: Info
        private set

    init {
        val display = context.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY)
        mWindowContext = context.createWindowContext(display, LayoutParams.TYPE_APPLICATION, null)
        info = Info(mWindowContext)
        mId = info.id
        mChangeHandler = Handler(Looper.getMainLooper()) { msg -> onChange(msg) }

        context.getSystemService(DisplayManager::class.java)
            .registerDisplayListener(this, UI_HELPER_EXECUTOR.handler)
    }

    override fun onDisplayAdded(displayId: Int) {}

    override fun onDisplayRemoved(displayId: Int) {}

    override fun onDisplayChanged(displayId: Int) {
        if (displayId != mId) {
            return
        }

        val oldInfo = info
        val newInfo = Info(mWindowContext)

        var change = 0
        if (newInfo.hasDifferentSize(oldInfo)) {
            change = change or CHANGE_SIZE
        }
        if (oldInfo.rotation != newInfo.rotation) {
            change = change or CHANGE_ROTATION
        }
        if (newInfo.singleFrameMs != oldInfo.singleFrameMs) {
            change = change or CHANGE_FRAME_DELAY
        }

        if (change != 0) {
            info = newInfo
            mChangeHandler.sendEmptyMessage(change)
        }
    }

    fun addChangeListener(listener: DisplayInfoChangeListener) {
        mListeners.add(listener)
    }

    fun removeChangeListener(listener: DisplayInfoChangeListener) {
        mListeners.remove(listener)
    }

    private fun onChange(msg: Message): Boolean {
        for (i in mListeners.indices.reversed()) {
            mListeners[i].onDisplayInfoChanged(info, msg.what)
        }
        return true
    }

    class Info internal constructor(context: Context) {

        @JvmField val id: Int
        @JvmField val rotation: Int
        @JvmField val singleFrameMs: Int

        @JvmField val realSize = Point()
        @JvmField val smallestSize = Point()
        @JvmField val largestSize = Point()

        @JvmField val metrics = DisplayMetrics()

        init {
            val display = context.display!!
            id = display.displayId
            rotation = display.rotation

            val refreshRate = display.refreshRate
            singleFrameMs = if (refreshRate > 0) (1000 / refreshRate).toInt() else 16

            val bounds = context.getSystemService(WindowManager::class.java)
                .maximumWindowMetrics.bounds
            realSize.set(bounds.width(), bounds.height())
            display.getCurrentSizeRange(smallestSize, largestSize)

            metrics.setTo(context.resources.displayMetrics)
        }

        internal fun hasDifferentSize(info: Info): Boolean {
            if (realSize != info.realSize && !realSize.equals(info.realSize.y, info.realSize.x)) {
                Log.d(TAG, String.format("Display size changed from %s to %s",
                    info.realSize, realSize))
                return true
            }

            if (smallestSize != info.smallestSize || largestSize != info.largestSize) {
                Log.d(TAG, String.format("Available size changed from [%s, %s] to [%s, %s]",
                    smallestSize, largestSize, info.smallestSize, info.largestSize))
                return true
            }

            return false
        }
    }

    /**
     * Interface for listening for display changes
     */
    fun interface DisplayInfoChangeListener {
        fun onDisplayInfoChanged(info: Info, flags: Int)
    }

    companion object {
        @JvmField
        val INSTANCE = MainThreadInitializedObject { context -> DefaultDisplay(context) }

        private const val TAG = "DefaultDisplay"

        const val CHANGE_SIZE = 1 shl 0
        const val CHANGE_ROTATION = 1 shl 1
        const val CHANGE_FRAME_DELAY = 1 shl 2

        @JvmStatic
        fun getSingleFrameMs(context: Context): Int {
            return INSTANCE.get(context).info.singleFrameMs
        }
    }
}
