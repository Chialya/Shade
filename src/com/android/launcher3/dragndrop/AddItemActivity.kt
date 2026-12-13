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
package com.android.launcher3.dragndrop

import android.app.ActivityOptions
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.Intent
import android.content.pm.LauncherApps.PinItemRequest
import android.graphics.Canvas
import android.graphics.Point
import android.graphics.PointF
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.View.DragShadowBuilder
import android.view.View.OnLongClickListener
import android.view.View.OnTouchListener
import com.android.launcher3.BaseActivity
import com.android.launcher3.InstallShortcutReceiver
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherAppWidgetHost
import com.android.launcher3.LauncherAppWidgetProviderInfo
import com.android.launcher3.R
import com.android.launcher3.compat.AppWidgetManagerCompat
import com.android.launcher3.compat.LauncherAppsCompatVO
import com.android.launcher3.model.WidgetItem
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.views.BaseDragLayer
import com.android.launcher3.widget.PendingAddShortcutInfo
import com.android.launcher3.widget.PendingAddWidgetInfo
import com.android.launcher3.widget.WidgetHostViewLoader
import java.util.function.Supplier
import kotlin.math.min

open class AddItemActivity : BaseActivity(), OnLongClickListener, OnTouchListener {

    private val mLastTouchPos = PointF()

    private lateinit var mRequest: PinItemRequest
    private lateinit var mApp: LauncherAppState
    private lateinit var mIdp: InvariantDeviceProfile

    private lateinit var mWidgetCell: LivePreviewWidgetCell

    // Widget request specific options.
    private var mAppWidgetHost: LauncherAppWidgetHost? = null
    private var mAppWidgetManager: AppWidgetManagerCompat? = null
    private var mPendingBindWidgetId = 0
    private var mWidgetOptions: Bundle? = null

    private var mFinishOnPause = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val request = LauncherAppsCompatVO.getPinItemRequest(intent)
        if (request == null) {
            finish()
            return
        }
        mRequest = request

        mApp = LauncherAppState.getInstance(this)
        mIdp = mApp.invariantDeviceProfile

        // Use the application context to get the device profile, as in multiwindow-mode, the
        // confirmation activity might be rotated.
        mDeviceProfile = mIdp.getDeviceProfile(applicationContext)

        setContentView(R.layout.add_item_confirmation_activity)
        mWidgetCell = findViewById(R.id.widget_cell)

        if (mRequest.requestType == PinItemRequest.REQUEST_TYPE_SHORTCUT) {
            setupShortcut()
        } else {
            if (!setupWidget()) {
                finish()
            }
        }

        mWidgetCell.setOnTouchListener(this)
        mWidgetCell.setOnLongClickListener(this)
    }

    override fun onTouch(view: View, motionEvent: MotionEvent): Boolean {
        mLastTouchPos.set(motionEvent.x, motionEvent.y)
        return false
    }

    override fun onLongClick(view: View): Boolean {
        // Find the position of the preview relative to the touch location.
        val img = mWidgetCell.widgetView

        // If the ImageView doesn't have a drawable yet, the widget preview hasn't been loaded and
        // we abort the drag.
        val bitmap = img.bitmap ?: return false

        val bounds = img.bitmapBounds
        bounds.offset(img.left - mLastTouchPos.x.toInt(), img.top - mLastTouchPos.y.toInt())

        // Start home and pass the draw request params
        val listener = PinItemDragListener(mRequest, bounds, bitmap.width, img.width)

        // Start a system drag and drop. We use a transparent bitmap as preview for system drag
        // as the preview is handled internally by launcher.
        val description = ClipDescription("", arrayOf(listener.mimeType))
        val data = ClipData(description, ClipData.Item(""))
        view.startDragAndDrop(data, object : DragShadowBuilder(view) {

            override fun onDrawShadow(canvas: Canvas) {}

            override fun onProvideShadowMetrics(outShadowSize: Point,
                    outShadowTouchPoint: Point) {
                outShadowSize.set(SHADOW_SIZE, SHADOW_SIZE)
                outShadowTouchPoint.set(SHADOW_SIZE / 2, SHADOW_SIZE / 2)
            }
        }, null, View.DRAG_FLAG_GLOBAL)

        val homeIntent = listener.addToIntent(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .setPackage(packageName)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

        listener.initWhenReady()
        startActivity(homeIntent,
            ActivityOptions.makeCustomAnimation(this, 0, android.R.anim.fade_out).toBundle())
        mFinishOnPause = true
        return false
    }

    override fun onPause() {
        super.onPause()
        if (mFinishOnPause) {
            finish()
        }
    }

    private fun setupShortcut() {
        val shortcutInfo = PinShortcutRequestActivityInfo(mRequest, this)
        mWidgetCell.widgetView.tag = PendingAddShortcutInfo(shortcutInfo)
        applyWidgetItemAsync {
            WidgetItem(shortcutInfo, mApp.iconCache, packageManager)
        }
    }

    private fun setupWidget(): Boolean {
        val widgetInfo = LauncherAppWidgetProviderInfo
            .fromProviderInfo(this, mRequest.getAppWidgetProviderInfo(this))
        if (widgetInfo.minSpanX > mIdp.numColumns || widgetInfo.minSpanY > mIdp.numRows) {
            // Cannot add widget
            return false
        }
        mWidgetCell.setPreview(PinItemDragListener.getPreview(mRequest))

        mAppWidgetManager = AppWidgetManagerCompat.getInstance(this)
        mAppWidgetHost = LauncherAppWidgetHost(this)

        val pendingInfo = PendingAddWidgetInfo(widgetInfo)
        pendingInfo.spanX = min(mIdp.numColumns, widgetInfo.spanX)
        pendingInfo.spanY = min(mIdp.numRows, widgetInfo.spanY)
        mWidgetOptions = WidgetHostViewLoader.getDefaultOptionsForWidget(this, pendingInfo)
        mWidgetCell.widgetView.tag = pendingInfo

        applyWidgetItemAsync { WidgetItem(widgetInfo, mIdp, mApp.iconCache) }
        return true
    }

    private fun applyWidgetItemAsync(itemProvider: Supplier<WidgetItem>) {
        MODEL_EXECUTOR.execute {
            val item = itemProvider.get()
            MAIN_EXECUTOR.execute {
                mWidgetCell.applyFromCellItem(item, mApp.widgetCache)
                mWidgetCell.ensurePreview()
            }
        }
    }

    /**
     * Called when the cancel button is clicked.
     */
    fun onCancelClick(@Suppress("UNUSED_PARAMETER") v: View?) {
        finish()
    }

    /**
     * Called when place-automatically button is clicked.
     */
    fun onPlaceAutomaticallyClick(@Suppress("UNUSED_PARAMETER") v: View?) {
        if (mRequest.requestType == PinItemRequest.REQUEST_TYPE_SHORTCUT) {
            InstallShortcutReceiver.queueShortcut(mRequest.shortcutInfo!!, this)
            mRequest.accept()
            finish()
            return
        }

        val appWidgetHost = mAppWidgetHost!!
        mPendingBindWidgetId = appWidgetHost.allocateAppWidgetId()
        val success = mAppWidgetManager!!.bindAppWidgetIdIfAllowed(
            mPendingBindWidgetId, mRequest.getAppWidgetProviderInfo(this)!!, mWidgetOptions)
        if (success) {
            acceptWidget(mPendingBindWidgetId)
            return
        }

        // request bind widget
        appWidgetHost.startBindFlow(this, mPendingBindWidgetId,
            mRequest.getAppWidgetProviderInfo(this)!!, REQUEST_BIND_APPWIDGET)
    }

    private fun acceptWidget(widgetId: Int) {
        InstallShortcutReceiver.queueWidget(mRequest.getAppWidgetProviderInfo(this)!!, widgetId,
            this)
        val widgetOptions = mWidgetOptions!!
        widgetOptions.putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        mRequest.accept(widgetOptions)
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_BIND_APPWIDGET) {
            val widgetId = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                mPendingBindWidgetId) ?: mPendingBindWidgetId
            if (resultCode == RESULT_OK) {
                acceptWidget(widgetId)
            } else {
                // Simply wait it out.
                mAppWidgetHost!!.deleteAppWidgetId(widgetId)
                mPendingBindWidgetId = -1
            }
            return
        }
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_EXTRA_WIDGET_ID, mPendingBindWidgetId)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        mPendingBindWidgetId = savedInstanceState
            .getInt(STATE_EXTRA_WIDGET_ID, mPendingBindWidgetId)
    }

    override val dragLayer: BaseDragLayer<*>
        get() = throw UnsupportedOperationException()

    companion object {
        private const val SHADOW_SIZE = 10

        private const val REQUEST_BIND_APPWIDGET = 1
        private const val STATE_EXTRA_WIDGET_ID = "state.widget.id"
    }
}
