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

package com.android.launcher3.shortcuts

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.Toast
import com.android.launcher3.BubbleTextView
import com.android.launcher3.R
import com.android.launcher3.Utilities

/**
 * A [BubbleTextView] that has the shortcut icon on the left and drag handle on the right.
 */
open class DeepShortcutTextView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : BubbleTextView(context, attrs, defStyle) {

    private val mDragHandleBounds = Rect()
    private val mDragHandleWidth: Int
    private var mShowInstructionToast = false

    private var mInstructionToast: Toast? = null

    private var mShowLoadingState = false
    private var mLoadingStatePlaceholder: Drawable? = null
    private val mLoadingStateBounds = Rect()

    init {
        val resources = resources
        mDragHandleWidth = resources.getDimensionPixelSize(R.dimen.popup_padding_end) +
            resources.getDimensionPixelSize(R.dimen.deep_shortcut_drag_handle_size) +
            resources.getDimensionPixelSize(R.dimen.deep_shortcut_drawable_padding) / 2
        showLoadingState(true)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)

        mDragHandleBounds.set(0, 0, mDragHandleWidth, measuredHeight)
        if (!Utilities.isRtl(resources)) {
            mDragHandleBounds.offset(measuredWidth - mDragHandleBounds.width(), 0)
        }

        setLoadingBounds()
    }

    private fun setLoadingBounds() {
        val placeholder = mLoadingStatePlaceholder ?: return
        mLoadingStateBounds.set(
            0,
            0,
            measuredWidth - mDragHandleWidth - paddingStart,
            placeholder.intrinsicHeight)
        mLoadingStateBounds.offset(
            if (Utilities.isRtl(resources)) mDragHandleWidth else paddingStart,
            ((measuredHeight - placeholder.intrinsicHeight) / 2.0f).toInt()
        )
        placeholder.bounds = mLoadingStateBounds
    }

    override fun applyCompoundDrawables(icon: Drawable?) {
        // The icon is drawn in a separate view.
    }

    override fun setText(text: CharSequence?, type: BufferType?) {
        super.setText(text, type)

        if (!TextUtils.isEmpty(text)) {
            showLoadingState(false)
        }
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            // Show toast if user touches the drag handle (long clicks still start the drag).
            mShowInstructionToast = mDragHandleBounds.contains(ev.x.toInt(), ev.y.toInt())
        }
        return super.onTouchEvent(ev)
    }

    override fun performClick(): Boolean {
        if (mShowInstructionToast) {
            showToast()
            return true
        }
        return super.performClick()
    }

    override fun onDraw(canvas: Canvas) {
        if (!mShowLoadingState) {
            super.onDraw(canvas)
            return
        }

        mLoadingStatePlaceholder!!.draw(canvas)
    }

    private fun showLoadingState(loading: Boolean) {
        if (loading == mShowLoadingState) {
            return
        }

        mShowLoadingState = loading

        if (loading) {
            mLoadingStatePlaceholder = context.getDrawable(
                R.drawable.deep_shortcuts_text_placeholder)
            setLoadingBounds()
        } else {
            mLoadingStatePlaceholder = null
        }

        invalidate()
    }

    private fun showToast() {
        mInstructionToast?.cancel()
        val msg = Utilities.wrapForTts(
            context.getText(R.string.long_press_shortcut_to_add),
            context.getString(R.string.long_accessible_way_to_add_shortcut))
        val toast = Toast.makeText(context, msg, Toast.LENGTH_SHORT)
        mInstructionToast = toast
        toast.show()
    }
}
