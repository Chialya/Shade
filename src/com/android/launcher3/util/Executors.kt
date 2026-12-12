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
package com.android.launcher3.util

import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Various different executors used in Launcher
 */
object Executors {

    // Thread pool sizing.
    private val CPU_COUNT = Runtime.getRuntime().availableProcessors()
    private val CORE_POOL_SIZE = CPU_COUNT + 1
    private val MAXIMUM_POOL_SIZE = CPU_COUNT * 2 + 1
    private const val KEEP_ALIVE = 1

    /**
     * An [Executor] to be used with async task with no limit on the queue size.
     */
    @JvmField
    val THREAD_POOL_EXECUTOR: Executor = ThreadPoolExecutor(
        CORE_POOL_SIZE, MAXIMUM_POOL_SIZE, KEEP_ALIVE.toLong(),
        TimeUnit.SECONDS, LinkedBlockingQueue())

    /**
     * Returns the executor for running tasks on the main thread.
     */
    @JvmField
    val MAIN_EXECUTOR = LooperExecutor(Looper.getMainLooper())

    /**
     * A background executor for using time sensitive actions where user is waiting for response.
     */
    @JvmField
    val UI_HELPER_EXECUTOR = LooperExecutor(createAndStartNewForegroundLooper("UiThreadHelper"))

    /**
     * Utility method to get a started handler thread statically
     */
    @JvmStatic
    fun createAndStartNewLooper(name: String): Looper {
        return createAndStartNewLooper(name, Process.THREAD_PRIORITY_DEFAULT)
    }

    /**
     * Utility method to get a started handler thread statically with the provided priority
     */
    @JvmStatic
    fun createAndStartNewLooper(name: String, priority: Int): Looper {
        val thread = HandlerThread(name, priority)
        thread.start()
        return thread.looper
    }

    /**
     * Similar to [createAndStartNewLooper], but starts the thread with
     * foreground priority.
     * Think before using
     */
    @JvmStatic
    fun createAndStartNewForegroundLooper(name: String): Looper {
        return createAndStartNewLooper(name, Process.THREAD_PRIORITY_FOREGROUND)
    }

    /**
     * Executor used for running Launcher model related tasks (eg loading icons or updated db)
     */
    @JvmField
    val MODEL_EXECUTOR = LooperExecutor(createAndStartNewLooper("launcher-loader"))
}
