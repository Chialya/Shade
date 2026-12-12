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

package com.android.launcher3.views

import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS
import android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT
import android.widget.TextView
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.anim.Interpolators
import com.android.launcher3.compat.AccessibilityManagerCompat

/**
 * A toast-like UI at the bottom of the screen with a label, button action, and dismiss action.
 */
class Snackbar @JvmOverloads constructor(
    context: Context, attrs: AttributeSet?, defStyleAttr: Int = 0
) : AbstractFloatingView(context, attrs, defStyleAttr) {

    private val mLauncher: Launcher = Launcher.getLauncher(context)
    private var mOnDismissed: Runnable? = null

    init {
        inflate(context, R.layout.snackbar, this)
    }

    override fun handleClose(animate: Boolean) {
        if (mIsOpen) {
            if (animate) {
                animate().alpha(0f)
                    .withLayer()
                    .setStartDelay(0)
                    .setDuration(HIDE_DURATION_MS)
                    .setInterpolator(Interpolators.ACCEL)
                    .withEndAction { onClosed() }
                    .start()
            } else {
                animate().cancel()
                onClosed()
            }
            mIsOpen = false
        }
    }

    private fun onClosed() {
        mLauncher.dragLayer.removeView(this)
        mOnDismissed?.run()
    }

    override fun isOfType(type: Int): Boolean = (type and TYPE_SNACKBAR) != 0

    override fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            val dl = mLauncher.dragLayer
            if (!dl.isEventOverView(this, ev)) {
                close(true)
            }
        }
        return false
    }

    companion object {
        private const val SHOW_DURATION_MS: Long = 180
        private const val HIDE_DURATION_MS: Long = 180
        private const val TIMEOUT_DURATION_MS = 4000

        @JvmStatic
        fun show(
            launcher: Launcher, labelStringResId: Int, actionStringResId: Int,
            onDismissed: Runnable?, onActionClicked: Runnable?
        ) {
            AbstractFloatingView.closeOpenViews(launcher, true,
                AbstractFloatingView.TYPE_SNACKBAR)
            val snackbar = Snackbar(launcher, null)
            // Set some properties here since inflated xml only contains the children.
            snackbar.orientation = android.widget.LinearLayout.HORIZONTAL
            snackbar.gravity = Gravity.CENTER_VERTICAL
            val res = launcher.resources
            snackbar.elevation = res.getDimension(R.dimen.snackbar_elevation)
            val padding = res.getDimensionPixelSize(R.dimen.snackbar_padding)
            snackbar.setPadding(padding, padding, padding, padding)
            snackbar.setBackgroundResource(R.drawable.round_rect_primary)

            snackbar.mIsOpen = true
            val dragLayer = launcher.dragLayer
            dragLayer.addView(snackbar)

            val params = snackbar.layoutParams as BaseDragLayer.LayoutParams
            params.gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
            params.height = res.getDimensionPixelSize(R.dimen.snackbar_height)
            val maxMarginLeftRight =
                res.getDimensionPixelSize(R.dimen.snackbar_max_margin_left_right)
            val minMarginLeftRight =
                res.getDimensionPixelSize(R.dimen.snackbar_min_margin_left_right)
            val marginBottom = res.getDimensionPixelSize(R.dimen.snackbar_margin_bottom)
            val insets = launcher.deviceProfile.insets
            val maxWidth = dragLayer.width - minMarginLeftRight * 2 - insets.left - insets.right
            val minWidth = dragLayer.width - maxMarginLeftRight * 2 - insets.left - insets.right
            params.width = minWidth
            params.setMargins(0, 0, 0, marginBottom + insets.bottom)

            val labelView = snackbar.findViewById<TextView>(R.id.label)
            val actionView = snackbar.findViewById<TextView>(R.id.action)
            val labelText = res.getString(labelStringResId)
            val actionText = res.getString(actionStringResId)
            val totalContentWidth = (labelView.paint.measureText(labelText) +
                    actionView.paint.measureText(actionText)).toInt() +
                    labelView.paddingRight + labelView.paddingLeft +
                    actionView.paddingRight + actionView.paddingLeft +
                    padding * 2
            if (totalContentWidth > params.width) {
                // The text doesn't fit in our standard width so update width to accommodate.
                if (totalContentWidth <= maxWidth) {
                    params.width = totalContentWidth
                } else {
                    // One line will be cut off, fallback to 2 lines and smaller font. (This should
                    // only happen in some languages if system display and font size are set to
                    // largest.)
                    val textHeight = res.getDimensionPixelSize(R.dimen.snackbar_content_height)
                    val textSizePx = res.getDimension(R.dimen.snackbar_min_text_size)
                    labelView.setLines(2)
                    labelView.layoutParams.height = textHeight * 2
                    actionView.layoutParams.height = textHeight * 2
                    labelView.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSizePx)
                    actionView.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSizePx)
                    params.height += textHeight
                    params.width = maxWidth
                }
            }
            labelView.text = labelText
            actionView.text = actionText
            actionView.setOnClickListener {
                onActionClicked?.run()
                snackbar.mOnDismissed = null
                snackbar.close(true)
            }
            snackbar.mOnDismissed = onDismissed

            snackbar.alpha = 0f
            snackbar.scaleX = 0.8f
            snackbar.scaleY = 0.8f
            snackbar.animate()
                .alpha(1f)
                .withLayer()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(SHOW_DURATION_MS)
                .setInterpolator(Interpolators.ACCEL_DEACCEL)
                .start()
            val timeout = AccessibilityManagerCompat.getRecommendedTimeoutMillis(launcher,
                TIMEOUT_DURATION_MS, FLAG_CONTENT_TEXT or FLAG_CONTENT_CONTROLS)
            snackbar.postDelayed({ snackbar.close(true) }, timeout.toLong())
        }
    }
}
