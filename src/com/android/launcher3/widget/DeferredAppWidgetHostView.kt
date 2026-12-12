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

package com.android.launcher3.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.widget.RemoteViews
import com.android.launcher3.R

/**
 * A widget host views created while the host has not bind to the system service.
 */
class DeferredAppWidgetHostView(context: Context) : LauncherAppWidgetHostView(context) {

    private val mPaint: TextPaint
    private var mSetupTextLayout: Layout? = null

    init {
        setWillNotDraw(false)

        mPaint = TextPaint()
        mPaint.color = Color.WHITE
        mPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_PX,
            mLauncher.deviceProfile.fullScreenProfile.iconTextSizePx.toFloat(),
            resources.displayMetrics)
        setBackgroundResource(R.drawable.bg_deferred_app_widget)
    }

    override fun updateAppWidget(remoteViews: RemoteViews?) {
        // Not allowed
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)

        val info = appWidgetInfo
        val label: CharSequence? = info?.loadLabel(context.packageManager)
        if (label == null || TextUtils.isEmpty(label)) {
            return
        }

        // Use double padding so that there is extra space between background and text
        val availableWidth = measuredWidth - 2 * (paddingLeft + paddingRight)
        val layout = mSetupTextLayout
        if (layout != null && layout.text == label && layout.width == availableWidth) {
            return
        }
        mSetupTextLayout = StaticLayout.Builder
            .obtain(label, 0, label.length, mPaint, availableWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .build()
    }

    override fun onDraw(canvas: Canvas) {
        val layout = mSetupTextLayout
        if (layout != null) {
            canvas.translate((paddingLeft * 2).toFloat(),
                ((height - layout.height) / 2).toFloat())
            layout.draw(canvas)
        }
    }
}
