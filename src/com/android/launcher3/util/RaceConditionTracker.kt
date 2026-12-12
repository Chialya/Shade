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
package com.android.launcher3.util

/**
 * Event tracker for reliably reproducing race conditions in tests.
 * The app should call onEvent() for events that the test will try to reproduce in all possible
 * orders.
 */
object RaceConditionTracker {
    const val ENTER = true
    const val EXIT = false
    const val ENTER_POSTFIX = "enter"
    const val EXIT_POSTFIX = "exit"

    fun interface EventProcessor {
        fun onEvent(eventName: String?)
    }

    private var sEventProcessor: EventProcessor? = null

    @JvmStatic
    fun setEventProcessor(eventProcessor: EventProcessor?) {
        sEventProcessor = eventProcessor
    }

    @JvmStatic
    fun onEvent(eventName: String?) {
        sEventProcessor?.onEvent(eventName)
    }

    @JvmStatic
    fun onEvent(eventName: String?, isEnter: Boolean) {
        sEventProcessor?.onEvent(enterExitEvt(eventName, isEnter))
    }

    @JvmStatic
    fun enterExitEvt(eventName: String?, isEnter: Boolean): String {
        return eventName + ":" + if (isEnter) ENTER_POSTFIX else EXIT_POSTFIX
    }

    @JvmStatic
    fun enterEvt(eventName: String?): String = enterExitEvt(eventName, ENTER)

    @JvmStatic
    fun exitEvt(eventName: String?): String = enterExitEvt(eventName, EXIT)
}
