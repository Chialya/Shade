/*
 * Copyright (C) 2017 The Android Open Source Project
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

import android.os.Looper
import android.os.MessageQueue

/**
 * Utility class to block execution until the UI looper is idle.
 */
open class LooperIdleLock(private val mLock: Any, looper: Looper) :
    MessageQueue.IdleHandler, Runnable {

    private var mIsLocked = true

    init {
        looper.queue.addIdleHandler(this)
    }

    override fun run() {
        Looper.myQueue().addIdleHandler(this)
    }

    override fun queueIdle(): Boolean {
        synchronized(mLock) {
            mIsLocked = false
            (mLock as Object).notify()
        }
        return false
    }

    fun awaitLocked(ms: Long): Boolean {
        if (mIsLocked) {
            try {
                // Just in case mFlushingWorkerThread changes but we aren't woken up,
                // wait no longer than 1sec at a time
                (mLock as Object).wait(ms)
            } catch (ex: InterruptedException) {
                // Ignore
            }
        }
        return mIsLocked
    }
}
