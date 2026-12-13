/*
 * Copyright (C) 2016 The Android Open Source Project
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

package com.android.launcher3

import android.animation.Animator
import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.util.Pair
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
import android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import androidx.annotation.IntDef
import com.android.launcher3.compat.AccessibilityManagerCompat.isAccessibilityEnabled
import com.android.launcher3.compat.AccessibilityManagerCompat.sendCustomAccessibilityEvent
import com.android.launcher3.util.TouchController
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.BaseDragLayer

/**
 * Base class for a View which shows a floating UI on top of the launcher UI.
 */
abstract class AbstractFloatingView : LinearLayout, TouchController {

    @IntDef(
        flag = true, value = [
            TYPE_FOLDER,
            TYPE_ACTION_POPUP,
            TYPE_WIDGETS_BOTTOM_SHEET,
            TYPE_WIDGET_RESIZE_FRAME,
            TYPE_WIDGETS_FULL_SHEET,
            TYPE_ON_BOARD_POPUP,
            TYPE_DISCOVERY_BOUNCE,
            TYPE_SNACKBAR,
            TYPE_LISTENER,

            TYPE_TASK_MENU,
            TYPE_OPTIONS_POPUP
        ]
    )
    @Retention(AnnotationRetention.SOURCE)
    annotation class FloatingViewType

    @JvmField
    protected var mIsOpen = false

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)

    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) :
            super(context, attrs, defStyleAttr)

    /**
     * We need to handle touch events to prevent them from falling through to the workspace below.
     */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        return true
    }

    fun close(animate: Boolean) {
        handleClose(animate && Utilities.areAnimationsEnabled(context))
        mIsOpen = false
    }

    protected abstract fun handleClose(animate: Boolean)

    /**
     * Creates a user-controlled animation to hint that the view will be closed if completed.
     * @param distanceToMove The max distance that elements should move from their starting point.
     */
    open fun createHintCloseAnim(distanceToMove: Float): Animator? {
        return null
    }

    val isOpen: Boolean
        get() = mIsOpen

    protected abstract fun isOfType(@FloatingViewType type: Int): Boolean

    /** @return Whether the back is consumed. If false, Launcher will handle the back as well. */
    open fun onBackPressed(): Boolean {
        close(true)
        return true
    }

    override fun onControllerTouchEvent(ev: MotionEvent): Boolean {
        return false
    }

    protected open fun announceAccessibilityChanges() {
        val targetInfo = getAccessibilityTarget()
        if (targetInfo == null || !isAccessibilityEnabled(context)) {
            return
        }
        sendCustomAccessibilityEvent(
            targetInfo.first, TYPE_WINDOW_STATE_CHANGED, targetInfo.second
        )

        if (mIsOpen) {
            performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        }
        ActivityContext.lookupContext(context).dragLayer
            .sendAccessibilityEvent(TYPE_WINDOW_CONTENT_CHANGED)
    }

    protected open fun getAccessibilityTarget(): Pair<View, String>? {
        return null
    }

    companion object {
        const val TYPE_FOLDER = 1 shl 0
        const val TYPE_ACTION_POPUP = 1 shl 1
        const val TYPE_WIDGETS_BOTTOM_SHEET = 1 shl 2
        const val TYPE_WIDGET_RESIZE_FRAME = 1 shl 3
        const val TYPE_WIDGETS_FULL_SHEET = 1 shl 4
        const val TYPE_ON_BOARD_POPUP = 1 shl 5
        const val TYPE_DISCOVERY_BOUNCE = 1 shl 6
        const val TYPE_SNACKBAR = 1 shl 7
        const val TYPE_LISTENER = 1 shl 8

        // Popups related to quickstep UI
        const val TYPE_TASK_MENU = 1 shl 9
        const val TYPE_OPTIONS_POPUP = 1 shl 10

        const val TYPE_ALL = (TYPE_FOLDER or TYPE_ACTION_POPUP
                or TYPE_WIDGETS_BOTTOM_SHEET or TYPE_WIDGET_RESIZE_FRAME or TYPE_WIDGETS_FULL_SHEET
                or TYPE_ON_BOARD_POPUP or TYPE_DISCOVERY_BOUNCE or TYPE_TASK_MENU
                or TYPE_OPTIONS_POPUP or TYPE_SNACKBAR or TYPE_LISTENER)

        // Type of popups which should be kept open during launcher rebind
        const val TYPE_REBIND_SAFE = (TYPE_WIDGETS_FULL_SHEET
                or TYPE_WIDGETS_BOTTOM_SHEET or TYPE_ON_BOARD_POPUP or TYPE_DISCOVERY_BOUNCE)

        // Usually we show the back button when a floating view is open. Instead, hide for these types.
        const val TYPE_HIDE_BACK_BUTTON = (TYPE_ON_BOARD_POPUP or TYPE_DISCOVERY_BOUNCE
                or TYPE_SNACKBAR or TYPE_WIDGET_RESIZE_FRAME or TYPE_LISTENER)

        const val TYPE_ACCESSIBLE = TYPE_ALL and TYPE_DISCOVERY_BOUNCE.inv() and TYPE_LISTENER.inv()

        // These view all have particular operation associated with swipe down interaction.
        const val TYPE_STATUS_BAR_SWIPE_DOWN_DISALLOW = (TYPE_WIDGETS_BOTTOM_SHEET or
                TYPE_WIDGETS_FULL_SHEET or TYPE_WIDGET_RESIZE_FRAME or TYPE_ON_BOARD_POPUP or
                TYPE_DISCOVERY_BOUNCE or TYPE_TASK_MENU)

        @JvmStatic
        fun <T : AbstractFloatingView> getOpenView(
            activity: ActivityContext, @FloatingViewType type: Int
        ): T? {
            val dragLayer: BaseDragLayer<*> = activity.dragLayerOrNull ?: return null
            // Iterate in reverse order. AbstractFloatingView is added later to the dragLayer,
            // and will be one of the last views.
            for (i in dragLayer.childCount - 1 downTo 0) {
                val child = dragLayer.getChildAt(i)
                if (child is AbstractFloatingView) {
                    if (child.isOfType(type) && child.isOpen) {
                        @Suppress("UNCHECKED_CAST")
                        return child as T
                    }
                }
            }
            return null
        }

        @JvmStatic
        fun closeOpenContainer(activity: ActivityContext, @FloatingViewType type: Int) {
            getOpenView<AbstractFloatingView>(activity, type)?.close(true)
        }

        @JvmStatic
        fun closeOpenViews(
            activity: ActivityContext, animate: Boolean, @FloatingViewType type: Int
        ) {
            val dragLayer: BaseDragLayer<*> = activity.dragLayerOrNull ?: return
            // Iterate in reverse order. AbstractFloatingView is added later to the dragLayer,
            // and will be one of the last views.
            for (i in dragLayer.childCount - 1 downTo 0) {
                val child = dragLayer.getChildAt(i)
                if (child is AbstractFloatingView) {
                    if (child.isOfType(type)) {
                        child.close(animate)
                    }
                }
            }
        }

        @JvmStatic
        @JvmOverloads
        fun closeAllOpenViews(activity: ActivityContext, animate: Boolean = true) {
            closeOpenViews(activity, animate, TYPE_ALL)
            activity.finishAutoCancelActionMode()
        }

        @JvmStatic
        fun closeAllOpenViewsExcept(
            activity: ActivityContext, animate: Boolean, @FloatingViewType type: Int
        ) {
            closeOpenViews(activity, animate, TYPE_ALL and type.inv())
            activity.finishAutoCancelActionMode()
        }

        @JvmStatic
        fun closeAllOpenViewsExcept(activity: ActivityContext, @FloatingViewType type: Int) {
            closeAllOpenViewsExcept(activity, true, type)
        }

        @JvmStatic
        fun getTopOpenView(activity: ActivityContext): AbstractFloatingView? {
            return getTopOpenViewWithType(activity, TYPE_ALL)
        }

        @JvmStatic
        fun getTopOpenViewWithType(
            activity: ActivityContext, @FloatingViewType type: Int
        ): AbstractFloatingView? {
            return getOpenView(activity, type)
        }
    }
}
