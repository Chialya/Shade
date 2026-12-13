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

package com.android.launcher3.compat

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import com.android.launcher3.Utilities
import com.android.launcher3.testing.TestProtocol
import com.android.launcher3.views.ActivityContext
import java.util.function.Consumer

object AccessibilityManagerCompat {

    @JvmStatic
    fun isAccessibilityEnabled(context: Context): Boolean = getManager(context).isEnabled

    @JvmStatic
    fun isObservedEventType(context: Context, eventType: Int): Boolean {
        // TODO: Use new API once available
        return isAccessibilityEnabled(context)
    }

    @JvmStatic
    fun sendCustomAccessibilityEvent(target: View, type: Int, text: String?) {
        if (isObservedEventType(target.context, type)) {
            val event = AccessibilityEvent(type)
            target.onInitializeAccessibilityEvent(event)
            event.text.add(text)
            getManager(target.context).sendAccessibilityEvent(event)
        }
    }

    private const val ANNOUNCER_TAG = "accessibility_announcer"

    /**
     * Spoken feedback for screen readers (replaces the deprecated
     * [View.announceForAccessibility]): the text is placed in an invisible 1-pixel
     * live region in the drag layer, which TalkBack reads out when it changes.
     */
    @JvmStatic
    fun announce(anchor: View, text: CharSequence?) {
        val context = anchor.context
        if (TextUtils.isEmpty(text) || !isAccessibilityEnabled(context)) {
            return
        }
        val host: ViewGroup?
        try {
            host = ActivityContext.lookupContext(context).dragLayerOrNull
        } catch (e: IllegalArgumentException) {
            return
        }
        if (host == null) {
            return
        }
        val found: View? = host.findViewWithTag(ANNOUNCER_TAG)
        val existing = found as? TextView
        val announcer: TextView = existing ?: TextView(context).also {
            it.tag = ANNOUNCER_TAG
            it.setTextColor(Color.TRANSPARENT)
            it.isFocusable = false
            it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            it.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            host.addView(it, 1, 1)
        }
        // Clear first so that repeating the same text is announced again.
        announcer.text = null
        announcer.text = text
    }

    private fun getManager(context: Context): AccessibilityManager =
        context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager

    @JvmStatic
    fun sendStateEventToTest(context: Context, stateOrdinal: Int) {
        val accessibilityManager = getAccessibilityManagerForTest(context) ?: return

        val parcel = Bundle()
        parcel.putInt(TestProtocol.STATE_FIELD, stateOrdinal)

        sendEventToTest(accessibilityManager, TestProtocol.SWITCHED_TO_STATE_MESSAGE, parcel)
    }

    @JvmStatic
    fun sendScrollFinishedEventToTest(context: Context) {
        val accessibilityManager = getAccessibilityManagerForTest(context) ?: return

        sendEventToTest(accessibilityManager, TestProtocol.SCROLL_FINISHED_MESSAGE, null)
    }

    @JvmStatic
    fun sendPauseDetectedEventToTest(context: Context) {
        val accessibilityManager = getAccessibilityManagerForTest(context) ?: return

        sendEventToTest(accessibilityManager, TestProtocol.PAUSE_DETECTED_MESSAGE, null)
    }

    private fun sendEventToTest(
        accessibilityManager: AccessibilityManager, eventTag: String, data: Bundle?
    ) {
        val e = AccessibilityEvent(AccessibilityEvent.TYPE_ANNOUNCEMENT)
        e.className = eventTag
        e.parcelableData = data
        accessibilityManager.sendAccessibilityEvent(e)
    }

    /**
     * Returns accessibility manager to be used for communication with UI Automation tests.
     * The tests may exchange custom accessibility messages with the launcher; the accessibility
     * manager is used in these communications.
     *
     * If the launcher runs not under a test, the return is null, and no attempt to process or send
     * custom accessibility messages should be made.
     */
    private fun getAccessibilityManagerForTest(context: Context): AccessibilityManager? {
        // If not running in a test harness, don't participate in test exchanges.
        if (!Utilities.IS_RUNNING_IN_TEST_HARNESS) return null

        val accessibilityManager = getManager(context)
        if (!accessibilityManager.isEnabled) return null

        return accessibilityManager
    }

    @JvmStatic
    fun processTestRequest(
        context: Context, eventTag: String, action: Int,
        request: Bundle, responseFiller: Consumer<Bundle>
    ): Boolean {
        val accessibilityManager = getAccessibilityManagerForTest(context) ?: return false

        // The test sends a request via a ACTION_SET_TEXT.
        if (action == AccessibilityNodeInfo.ACTION_SET_TEXT &&
            eventTag == request.getCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE)) {
            val response = Bundle()
            responseFiller.accept(response)
            sendEventToTest(
                accessibilityManager, eventTag + TestProtocol.RESPONSE_MESSAGE_POSTFIX, response)
            return true
        }
        return false
    }

    @JvmStatic
    fun getRecommendedTimeoutMillis(context: Context, originalTimeout: Int, flags: Int): Int =
        getManager(context).getRecommendedTimeoutMillis(originalTimeout, flags)
}
