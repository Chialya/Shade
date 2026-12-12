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
 * limitations under the License
 */
package com.android.launcher3.util

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.TimeUnit

/**
 * Extension of [AbstractExecutorService] which executed on a provided looper.
 */
open class LooperExecutor(looper: Looper) : AbstractExecutorService() {

    val handler: Handler = Handler(looper)

    override fun execute(runnable: Runnable) {
        if (handler.looper == Looper.myLooper()) {
            runnable.run()
        } else {
            handler.post(runnable)
        }
    }

    /**
     * Same as execute, but never runs the action inline.
     */
    fun post(runnable: Runnable) {
        handler.post(runnable)
    }

    /**
     * Not supported and throws an exception when used.
     */
    @Deprecated("Not supported")
    override fun shutdown() {
        throw UnsupportedOperationException()
    }

    /**
     * Not supported and throws an exception when used.
     */
    @Deprecated("Not supported")
    override fun shutdownNow(): MutableList<Runnable> {
        throw UnsupportedOperationException()
    }

    override fun isShutdown(): Boolean = false

    override fun isTerminated(): Boolean = false

    /**
     * Not supported and throws an exception when used.
     */
    @Deprecated("Not supported")
    override fun awaitTermination(l: Long, timeUnit: TimeUnit): Boolean {
        throw UnsupportedOperationException()
    }

    /**
     * Returns the thread for this executor
     */
    val thread: Thread
        get() = handler.looper.thread

    /**
     * Returns the looper for this executor
     */
    val looper: Looper
        get() = handler.looper

    /**
     * Set the priority of a thread, based on Linux priorities.
     * @param priority Linux priority level, from -20 for highest scheduling priority
     * to 19 for lowest scheduling priority.
     * @see Process.setThreadPriority
     */
    fun setThreadPriority(priority: Int) {
        Process.setThreadPriority((thread as HandlerThread).threadId, priority)
    }
}
