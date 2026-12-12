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
package com.android.launcher3.settings

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Property
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.ItemDecoration
import com.android.launcher3.icons.GraphicsUtils.setColorAlphaBound
import com.android.launcher3.util.Themes

/**
 * Utility class for highlighting a preference
 */
class PreferenceHighlighter(
    private val mRv: RecyclerView,
    private val mIndex: Int
) : ItemDecoration(), Runnable {

    private val mPaint = Paint()

    private var mHighLightStarted = false
    private var mHighlightColor = END_COLOR

    override fun run() {
        mRv.addItemDecoration(this)
        mRv.smoothScrollToPosition(mIndex)
    }

    override fun onDrawOver(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val holder = parent.findViewHolderForAdapterPosition(mIndex) ?: return
        if (!mHighLightStarted && state.remainingScrollVertical != 0) {
            // Wait until scrolling stopped
            return
        }

        if (!mHighLightStarted) {
            // Start highlight
            val colorTo = setColorAlphaBound(Themes.getColorAccent(mRv.context), 66)
            val anim = ObjectAnimator.ofArgb(this, HIGHLIGHT_COLOR, END_COLOR, colorTo)
            anim.duration = HIGHLIGHT_FADE_IN_DURATION
            anim.repeatMode = ValueAnimator.REVERSE
            anim.repeatCount = 4
            anim.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    removeHighlight()
                }
            })
            anim.start()
            mHighLightStarted = true
        }

        val view = holder.itemView
        mPaint.color = mHighlightColor
        c.drawRect(0f, view.y, parent.width.toFloat(), view.y + view.height, mPaint)
    }

    private fun removeHighlight() {
        val anim = ObjectAnimator.ofArgb(
            this, HIGHLIGHT_COLOR, mHighlightColor, END_COLOR
        )
        anim.duration = HIGHLIGHT_FADE_OUT_DURATION
        anim.startDelay = HIGHLIGHT_DURATION
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                mRv.removeItemDecoration(this@PreferenceHighlighter)
            }
        })
        anim.start()
    }

    companion object {
        private val HIGHLIGHT_COLOR: Property<PreferenceHighlighter, Int> =
            object : Property<PreferenceHighlighter, Int>(Integer.TYPE, "highlightColor") {
                override fun get(highlighter: PreferenceHighlighter): Int {
                    return highlighter.mHighlightColor
                }

                override fun set(highlighter: PreferenceHighlighter, value: Int) {
                    highlighter.mHighlightColor = value
                    highlighter.mRv.invalidateItemDecorations()
                }
            }

        private const val HIGHLIGHT_DURATION = 15000L
        private const val HIGHLIGHT_FADE_OUT_DURATION = 500L
        private const val HIGHLIGHT_FADE_IN_DURATION = 200L
        private val END_COLOR = setColorAlphaBound(Color.WHITE, 0)
    }
}
