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

package com.android.launcher3.widget

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.graphics.Rect
import android.view.KeyEvent
import android.view.View
import android.view.ViewDebug
import android.view.ViewGroup

abstract class NavigableAppWidgetHostView(context: Context) : AppWidgetHostView(context) {

    @field:ViewDebug.ExportedProperty(category = "launcher")
    private var mChildrenFocused = false

    override fun getDescendantFocusability(): Int =
        if (mChildrenFocused) ViewGroup.FOCUS_BEFORE_DESCENDANTS
        else ViewGroup.FOCUS_BLOCK_DESCENDANTS

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (mChildrenFocused && event.keyCode == KeyEvent.KEYCODE_ESCAPE &&
            event.action == KeyEvent.ACTION_UP) {
            mChildrenFocused = false
            requestFocus()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!mChildrenFocused && keyCode == KeyEvent.KEYCODE_ENTER) {
            event.startTracking()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (event.isTracking) {
            if (!mChildrenFocused && keyCode == KeyEvent.KEYCODE_ENTER) {
                mChildrenFocused = true
                val focusableChildren: ArrayList<View> = getFocusables(FOCUS_FORWARD)
                focusableChildren.remove(this)
                val childrenCount = focusableChildren.size
                when (childrenCount) {
                    0 -> mChildrenFocused = false
                    else -> {
                        if (childrenCount == 1 && shouldAllowDirectClick()) {
                            focusableChildren[0].performClick()
                            mChildrenFocused = false
                            return true
                        }
                        focusableChildren[0].requestFocus()
                        return true
                    }
                }
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    /**
     * For a widget with only a single interactive element, return true if whole widget should act
     * as a single interactive element, and clicking 'enter' should activate the child element
     * directly. Otherwise clicking 'enter' will only move the focus inside the widget.
     */
    protected abstract fun shouldAllowDirectClick(): Boolean

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        if (gainFocus) {
            mChildrenFocused = false
            dispatchChildFocus(false)
        }
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
    }

    override fun requestChildFocus(child: View?, focused: View?) {
        super.requestChildFocus(child, focused)
        dispatchChildFocus(mChildrenFocused && focused != null)
        focused?.isFocusableInTouchMode = false
    }

    override fun clearChildFocus(child: View?) {
        super.clearChildFocus(child)
        dispatchChildFocus(false)
    }

    override fun dispatchUnhandledMove(focused: View?, direction: Int): Boolean = mChildrenFocused

    private fun dispatchChildFocus(childIsFocused: Boolean) {
        // The host view's background changes when selected, to indicate the focus is inside.
        isSelected = childIsFocused
    }
}
