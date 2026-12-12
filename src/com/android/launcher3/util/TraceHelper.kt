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

import android.os.SystemClock
import android.os.Trace
import android.util.ArrayMap
import android.util.Log
import android.util.Log.VERBOSE
import android.util.Log.isLoggable
import java.util.concurrent.atomic.AtomicLong

/**
 * A wrapper around [Trace] with some utility information.
 *
 * To enable any tracing log, execute the following command:
 * $ adb shell setprop log.tag.LAUNCHER_TRACE VERBOSE
 * $ adb shell setprop log.tag.TAGNAME VERBOSE
 */
object TraceHelper {

    private val ENABLED = isLoggable("LAUNCHER_TRACE", VERBOSE)

    private val SYSTEM_TRACE = ENABLED
    private val sUpTimes: ArrayMap<String, AtomicLong>? = if (ENABLED) ArrayMap() else null

    @JvmStatic
    fun beginSection(sectionName: String) {
        if (ENABLED) {
            val upTimes = sUpTimes!!
            synchronized(upTimes) {
                var time = upTimes[sectionName]
                if (time == null) {
                    time = AtomicLong(if (isLoggable(sectionName, VERBOSE)) 0 else -1)
                    upTimes[sectionName] = time
                }
                if (time.get() >= 0) {
                    if (SYSTEM_TRACE) {
                        Trace.beginSection(sectionName)
                    }
                    time.set(SystemClock.uptimeMillis())
                }
            }
        }
    }

    @JvmStatic
    fun partitionSection(sectionName: String, partition: String?) {
        if (ENABLED) {
            val upTimes = sUpTimes!!
            synchronized(upTimes) {
                val time = upTimes[sectionName]
                if (time != null && time.get() >= 0) {
                    if (SYSTEM_TRACE) {
                        Trace.endSection()
                        Trace.beginSection(sectionName)
                    }

                    val now = SystemClock.uptimeMillis()
                    Log.d(sectionName, partition + " : " + (now - time.get()))
                    time.set(now)
                }
            }
        }
    }

    @JvmStatic
    fun endSection(sectionName: String) {
        if (ENABLED) {
            endSection(sectionName, "End")
        }
    }

    @JvmStatic
    fun endSection(sectionName: String, msg: String?) {
        if (ENABLED) {
            val upTimes = sUpTimes!!
            synchronized(upTimes) {
                val time = upTimes[sectionName]
                if (time != null && time.get() >= 0) {
                    if (SYSTEM_TRACE) {
                        Trace.endSection()
                    }
                    Log.d(sectionName, msg + " : " + (SystemClock.uptimeMillis() - time.get()))
                }
            }
        }
    }
}
