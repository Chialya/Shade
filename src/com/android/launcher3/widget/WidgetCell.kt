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

package com.android.launcher3.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Build
import com.android.launcher3.util.Executors
import com.android.launcher3.dragndrop.LivePreviewWidgetCell
import android.graphics.Bitmap
import android.os.CancellationSignal
import android.util.AttributeSet
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.View.OnLayoutChangeListener
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import com.android.launcher3.BaseActivity
import com.android.launcher3.DeviceProfile
import com.android.launcher3.R
import com.android.launcher3.SimpleOnStylusPressListener
import com.android.launcher3.StylusEventHelper
import com.android.launcher3.WidgetPreviewLoader
import com.android.launcher3.graphics.DrawableFactory
import com.android.launcher3.icons.BaseIconFactory
import com.android.launcher3.model.WidgetItem

open class WidgetCell @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : LinearLayout(context, attrs, defStyle), OnLayoutChangeListener {

    @JvmField
    protected var mPresetPreviewSize = 0
    private var mCellSize = 0

    private lateinit var mWidgetImage: WidgetImageView
    private lateinit var mWidgetName: TextView
    private lateinit var mWidgetDims: TextView

    protected lateinit var mItem: WidgetItem

    private var mWidgetPreviewLoader: WidgetPreviewLoader? = null
    private val mStylusEventHelper: StylusEventHelper

    @JvmField
    protected var mActiveRequest: CancellationSignal? = null
    private var mAnimatePreview = true

    private var mApplyBitmapDeferred = false
    private var mDeferredBitmap: Bitmap? = null

    @JvmField
    protected val mActivity: BaseActivity = BaseActivity.fromContext(context)
    @JvmField
    protected var mDeviceProfile: DeviceProfile = mActivity.deviceProfile

    init {
        mStylusEventHelper = StylusEventHelper(SimpleOnStylusPressListener(this), this)

        setContainerWidth()
        setWillNotDraw(false)
        clipToPadding = false
        accessibilityDelegate = mActivity.accessibilityDelegate
    }

    private fun setContainerWidth() {
        mCellSize = (mDeviceProfile.allAppsCellWidthPx * WIDTH_SCALE).toInt()
        mPresetPreviewSize = (mCellSize * PREVIEW_SCALE).toInt()
    }

    override fun onFinishInflate() {
        super.onFinishInflate()

        mWidgetImage = findViewById(R.id.widget_preview)
        mWidgetName = findViewById(R.id.widget_name)
        mWidgetDims = findViewById(R.id.widget_dims)
    }

    /**
     * Called to clear the view and free attached resources. (e.g., [Bitmap]
     */
    fun clear() {
        if (DEBUG) {
            Log.d(TAG, "reset called on:" + mWidgetName.text)
        }
        mWidgetImage.animate().cancel()
        mWidgetImage.setBitmap(null, null)
        mWidgetName.text = null
        mWidgetDims.text = null

        val request = mActiveRequest
        if (request != null) {
            request.cancel()
            mActiveRequest = null
        }
    }

    fun applyFromCellItem(item: WidgetItem, loader: WidgetPreviewLoader) {
        mItem = item
        mWidgetName.text = item.label
        mWidgetDims.text = context.getString(R.string.widget_dims_format,
            item.spanX, item.spanY)
        mWidgetDims.contentDescription = context.getString(
            R.string.widget_accessible_dims_format, item.spanX, item.spanY)
        mWidgetPreviewLoader = loader

        val activityInfo = item.activityInfo
        tag = if (activityInfo != null) {
            PendingAddShortcutInfo(activityInfo)
        } else {
            PendingAddWidgetInfo(item.widgetInfo!!)
        }
    }

    val widgetView: WidgetImageView
        get() = mWidgetImage

    /**
     * Sets if applying bitmap preview should be deferred. The UI will still load the bitmap, but
     * will not cause invalidate, so that when deferring is disabled later, all the bitmaps are
     * ready.
     * This prevents invalidates while the animation is running.
     */
    fun setApplyBitmapDeferred(isDeferred: Boolean) {
        if (mApplyBitmapDeferred != isDeferred) {
            mApplyBitmapDeferred = isDeferred
            val deferred = mDeferredBitmap
            if (!mApplyBitmapDeferred && deferred != null) {
                applyPreview(deferred)
                mDeferredBitmap = null
            }
        }
    }

    fun setAnimatePreview(shouldAnimate: Boolean) {
        mAnimatePreview = shouldAnimate
    }

    fun applyPreview(bitmap: Bitmap?) {
        if (mApplyBitmapDeferred) {
            mDeferredBitmap = bitmap
            return
        }
        if (bitmap != null) {
            mWidgetImage.setBitmap(bitmap,
                DrawableFactory.INSTANCE.get(context).getBadgeForUser(mItem.user,
                    context, BaseIconFactory.getBadgeSizeForIconSize(
                        mDeviceProfile.allAppsIconSizePx)))
            if (mAnimatePreview) {
                mWidgetImage.alpha = 0f
                val anim = mWidgetImage.animate()
                anim.alpha(1.0f).duration = FADE_IN_DURATION_MS.toLong()
            } else {
                mWidgetImage.alpha = 1f
            }
        }
    }

    open fun ensurePreview() {
        if (mActiveRequest != null) {
            return
        }
        val info = mItem.widgetInfo
        if (Build.VERSION.SDK_INT >= 35 && info != null) {
            // Android 15+: Widget liefert selbst eine Live-Vorschau; sonst festes Vorschaubild.
            val signal = CancellationSignal()
            mActiveRequest = signal
            val appContext = context.applicationContext
            Executors.THREAD_POOL_EXECUTOR.execute {
                val views = try {
                    AppWidgetManager.getInstance(appContext).getWidgetPreview(
                        info.provider, info.profile, AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)
                } catch (e: Exception) {
                    Log.w(TAG, "Live-Vorschau nicht verfügbar", e)
                    null
                }
                Executors.MAIN_EXECUTOR.execute {
                    if (signal.isCanceled) return@execute
                    val bitmap = if (views != null) {
                        try {
                            LivePreviewWidgetCell.generateFromRemoteViews(
                                mActivity, views, info, mPresetPreviewSize, IntArray(1))
                        } catch (e: Exception) {
                            Log.w(TAG, "Live-Vorschau fehlgeschlagen", e)
                            null
                        }
                    } else null
                    if (bitmap != null) {
                        applyPreview(bitmap)
                    } else {
                        mActiveRequest = mWidgetPreviewLoader!!.getPreview(
                            mItem, mPresetPreviewSize, mPresetPreviewSize, this)
                    }
                }
            }
            return
        }
        mActiveRequest = mWidgetPreviewLoader!!.getPreview(
            mItem, mPresetPreviewSize, mPresetPreviewSize, this)
    }

    override fun onLayoutChange(
        v: View, left: Int, top: Int, right: Int, bottom: Int, oldLeft: Int,
        oldTop: Int, oldRight: Int, oldBottom: Int
    ) {
        removeOnLayoutChangeListener(this)
        ensurePreview()
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val handled = super.onTouchEvent(ev)
        if (mStylusEventHelper.onMotionEvent(ev)) {
            return true
        }
        return handled
    }

    /**
     * Helper method to get the string info of the tag.
     */
    private fun getTagToString(): String {
        val t = tag
        if (t is PendingAddWidgetInfo || t is PendingAddShortcutInfo) {
            return t.toString()
        }
        return ""
    }

    override fun setLayoutParams(params: ViewGroup.LayoutParams) {
        params.height = mCellSize
        params.width = params.height
        super.setLayoutParams(params)
    }

    override fun getAccessibilityClassName(): CharSequence = WidgetCell::class.java.name

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
    }

    private companion object {
        const val TAG = "WidgetCell"
        const val DEBUG = false

        const val FADE_IN_DURATION_MS = 90

        /** Widget cell width is calculated by multiplying this factor to grid cell width.  */
        const val WIDTH_SCALE = 2.6f

        /** Widget preview width is calculated by multiplying this factor to the widget cell
         * width.  */
        const val PREVIEW_SCALE = 0.8f
    }
}
