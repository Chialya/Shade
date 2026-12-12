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
package com.android.launcher3.logging

import java.io.PrintWriter
import java.text.SimpleDateFormat
import java.util.Arrays
import java.util.Date
import java.util.Locale
import java.util.Random

/**
 * A utility class to record and log events. Events are stored in a fixed size array and old logs
 * are purged as new events come.
 */
open class EventLogArray(private val name: String?, size: Int) {

    private val logs: Array<EventEntry?> = arrayOfNulls(size)
    private var nextIndex = 0
    private var mLogId = 0

    fun addLog(event: String?) {
        addLog(TYPE_ONE_OFF, event, 0f)
    }

    fun addLog(event: String?, extras: Int) {
        addLog(TYPE_INTEGER, event, extras.toFloat())
    }

    fun addLog(event: String?, extras: Boolean) {
        addLog(if (extras) TYPE_BOOL_TRUE else TYPE_BOOL_FALSE, event, 0f)
    }

    private fun addLog(type: Int, event: String?, extras: Float) {
        // Merge the logs if its a duplicate
        val last = (nextIndex + logs.size - 1) % logs.size
        val secondLast = (nextIndex + logs.size - 2) % logs.size
        if (isEntrySame(logs[last], type, event) && isEntrySame(logs[secondLast], type, event)) {
            logs[last]!!.update(type, event, extras, mLogId)
            logs[secondLast]!!.duplicateCount++
            return
        }

        if (logs[nextIndex] == null) {
            logs[nextIndex] = EventEntry()
        }
        logs[nextIndex]!!.update(type, event, extras, mLogId)
        nextIndex = (nextIndex + 1) % logs.size
    }

    fun clear() {
        Arrays.fill(logs, null)
    }

    fun dump(prefix: String?, writer: PrintWriter) {
        writer.println(prefix + "EventLog (" + name + ") history:")
        val sdf = SimpleDateFormat("  HH:mm:ss.SSSZ  ", Locale.US)
        val date = Date()

        for (i in logs.indices) {
            val log = logs[(nextIndex + logs.size - i - 1) % logs.size] ?: continue
            date.time = log.time

            val msg = StringBuilder(prefix.toString()).append(sdf.format(date))
                .append(log.event)
            when (log.type) {
                TYPE_BOOL_FALSE -> msg.append(": false")
                TYPE_BOOL_TRUE -> msg.append(": true")
                TYPE_FLOAT -> msg.append(": ").append(log.extras)
                TYPE_INTEGER -> msg.append(": ").append(log.extras.toInt())
                else -> {}
            }
            if (log.duplicateCount > 0) {
                msg.append(" & ").append(log.duplicateCount).append(" similar events")
            }
            msg.append(" traceId: ").append(log.traceId)
            writer.println(msg)
        }
    }

    /** Returns a 3 digit random number between 100-999  */
    fun generateAndSetLogId(): Int {
        val r = Random()
        mLogId = r.nextInt(900) + 100
        return mLogId
    }

    private fun isEntrySame(entry: EventEntry?, type: Int, event: String?): Boolean {
        return entry != null && entry.type == type && entry.event == event
    }

    /** A single event entry.  */
    private class EventEntry {
        var type = 0
        var event: String? = null
        var extras = 0f
        var time: Long = 0
        var duplicateCount = 0
        var traceId = 0

        fun update(type: Int, event: String?, extras: Float, traceId: Int) {
            this.type = type
            this.event = event
            this.extras = extras
            this.traceId = traceId
            time = System.currentTimeMillis()
            duplicateCount = 0
        }
    }

    private companion object {
        const val TYPE_ONE_OFF = 0
        const val TYPE_FLOAT = 1
        const val TYPE_INTEGER = 2
        const val TYPE_BOOL_TRUE = 3
        const val TYPE_BOOL_FALSE = 4
    }
}
