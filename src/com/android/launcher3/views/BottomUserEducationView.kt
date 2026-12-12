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
package com.android.launcher3.views

import android.animation.PropertyValuesHolder
import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.TouchDelegate
import android.view.View
import android.view.accessibility.AccessibilityEvent
import com.android.launcher3.Insettable
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.anim.Interpolators
import com.android.launcher3.compat.AccessibilityManagerCompat.sendCustomAccessibilityEvent

class BottomUserEducationView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet?, defStyleAttr: Int = 0
) : AbstractSlideInView(context, attrs, defStyleAttr), Insettable {

    private val mInsets = Rect()

    private lateinit var mCloseButton: View

    init {
        mContent = this
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        mCloseButton = findViewById(R.id.close_bottom_user_tip)
        mCloseButton.setOnClickListener { handleClose(true) }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        setTranslationShift(mTranslationShift)
        expandTouchAreaOfCloseButton()
    }

    override fun isOfType(type: Int): Boolean = (type and TYPE_ON_BOARD_POPUP) != 0

    override fun setInsets(insets: Rect) {
        // Extend behind left, right, and bottom insets.
        val leftInset = insets.left - mInsets.left
        val rightInset = insets.right - mInsets.right
        val bottomInset = insets.bottom - mInsets.bottom
        mInsets.set(insets)
        setPadding(paddingLeft + leftInset, paddingTop,
            paddingRight + rightInset, paddingBottom + bottomInset)
    }

    override fun handleClose(animate: Boolean) {
        handleClose(animate, DEFAULT_CLOSE_DURATION.toLong())
        if (animate) {
            // We animate only when the user is visible, which is a proxy for an explicit
            // close action.
            mLauncher.sharedPrefs.edit()
                .putBoolean(KEY_SHOWED_BOTTOM_USER_EDUCATION, true).apply()
            sendCustomAccessibilityEvent(
                this@BottomUserEducationView,
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                context.getString(R.string.bottom_work_tab_user_education_closed))
        }
    }

    private fun open(animate: Boolean) {
        if (mIsOpen || mOpenCloseAnimator.isRunning) {
            return
        }
        mIsOpen = true
        if (animate) {
            mOpenCloseAnimator.setValues(
                PropertyValuesHolder.ofFloat(TRANSLATION_SHIFT, TRANSLATION_SHIFT_OPENED))
            mOpenCloseAnimator.interpolator = Interpolators.FAST_OUT_SLOW_IN
            mOpenCloseAnimator.start()
        } else {
            setTranslationShift(TRANSLATION_SHIFT_OPENED)
        }
    }

    private fun expandTouchAreaOfCloseButton() {
        val hitRect = Rect()
        mCloseButton.getHitRect(hitRect)
        hitRect.left -= mCloseButton.width
        hitRect.top -= mCloseButton.height
        hitRect.right += mCloseButton.width
        hitRect.bottom += mCloseButton.height
        val parent = mCloseButton.parent as View
        parent.touchDelegate = TouchDelegate(hitRect, mCloseButton)
    }

    companion object {
        private const val KEY_SHOWED_BOTTOM_USER_EDUCATION = "showed_bottom_user_education"

        private const val DEFAULT_CLOSE_DURATION = 200

        @JvmStatic
        fun showIfNeeded(launcher: Launcher) {
            if (launcher.sharedPrefs.getBoolean(KEY_SHOWED_BOTTOM_USER_EDUCATION, false)) {
                return
            }

            val layoutInflater = LayoutInflater.from(launcher)
            val bottomUserEducationView = layoutInflater.inflate(
                R.layout.work_tab_bottom_user_education_view, launcher.dragLayer,
                false) as BottomUserEducationView
            launcher.dragLayer.addView(bottomUserEducationView)
            bottomUserEducationView.open(true)
        }
    }
}
