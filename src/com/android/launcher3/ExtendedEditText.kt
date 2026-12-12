/*
 * Copyright (C) 2015 The Android Open Source Project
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

import android.content.Context
import android.text.TextUtils
import android.util.AttributeSet
import android.view.DragEvent
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import com.android.launcher3.util.UiThreadHelper

/**
 * The edit text that reports back when the back key has been pressed.
 */
open class ExtendedEditText : EditText {

    private var mShowImeAfterFirstLayout = false
    private var mForceDisableSuggestions = false

    /**
     * Implemented by listeners of the back key.
     */
    fun interface OnBackKeyListener {
        fun onBackKey(): Boolean
    }

    private var mBackKeyListener: OnBackKeyListener? = null

    // ctor chaining breaks the touch handling
    constructor(context: Context) : super(context)

    // ctor chaining breaks the touch handling
    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)

    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) :
            super(context, attrs, defStyleAttr)

    fun setOnBackKeyListener(listener: OnBackKeyListener?) {
        mBackKeyListener = listener
        // With predictive back the IME consumes the back gesture itself and onKeyPreIme is not
        // called. Treat the keyboard being hidden while this field still has focus as back.
        setWindowInsetsAnimationCallback(
            if (listener == null) null
            else object : WindowInsetsAnimation.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                override fun onProgress(
                    insets: WindowInsets,
                    runningAnimations: MutableList<WindowInsetsAnimation>
                ): WindowInsets {
                    return insets
                }

                override fun onEnd(animation: WindowInsetsAnimation) {
                    if ((animation.typeMask and WindowInsets.Type.ime()) == 0) {
                        return
                    }
                    val insets = rootWindowInsets
                    if (insets != null && !insets.isVisible(WindowInsets.Type.ime())
                        && hasFocus()
                    ) {
                        mBackKeyListener?.onBackKey()
                    }
                }
            }
        )
    }

    override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean {
        // If this is a back key, propagate the key back to the listener
        if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            return mBackKeyListener?.onBackKey() ?: false
        }
        return super.onKeyPreIme(keyCode, event)
    }

    override fun onDragEvent(event: DragEvent): Boolean {
        // We don't want this view to interfere with Launcher own drag and drop.
        return false
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (mShowImeAfterFirstLayout) {
            // soft input only shows one frame after the layout of the EditText happens,
            post {
                showSoftInput()
                mShowImeAfterFirstLayout = false
            }
        }
    }

    fun showKeyboard() {
        mShowImeAfterFirstLayout = !showSoftInput()
    }

    open fun hideKeyboard() {
        UiThreadHelper.hideKeyboardAsync(context, windowToken)
    }

    private fun showSoftInput(): Boolean {
        return requestFocus() &&
                (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(this, 0)
    }

    fun dispatchBackKey() {
        hideKeyboard()
        mBackKeyListener?.onBackKey()
    }

    /**
     * Set to true when you want isSuggestionsEnabled to return false.
     * Use this to disable the red underlines that appear under typos when suggestions is enabled.
     */
    fun forceDisableSuggestions(forceDisableSuggestions: Boolean) {
        mForceDisableSuggestions = forceDisableSuggestions
    }

    override fun isSuggestionsEnabled(): Boolean {
        return !mForceDisableSuggestions && super.isSuggestionsEnabled()
    }

    open fun reset() {
        if (!TextUtils.isEmpty(text)) {
            setText("")
        }
        if (isFocused) {
            focusSearch(View.FOCUS_DOWN)?.requestFocus()
        }
        hideKeyboard()
    }
}
