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
package com.android.launcher3.graphics

import android.app.Fragment
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.AttributeSet
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.makeMeasureSpec
import android.view.View.VISIBLE
import android.view.ViewGroup
import android.widget.TextClock
import com.android.launcher3.BubbleTextView
import com.android.launcher3.CellLayout
import com.android.launcher3.DeviceProfile
import com.android.launcher3.Hotseat
import com.android.launcher3.InsettableFrameLayout
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.WorkspaceLayoutManager
import com.android.launcher3.allapps.SearchUiManager
import com.android.launcher3.config.FeatureFlags
import com.android.launcher3.icons.BaseIconFactory
import com.android.launcher3.icons.BitmapRenderer
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.BaseDragLayer
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch

/**
 * Utility class for generating the preview of Launcher for a given InvariantDeviceProfile.
 * Steps:
 * 1) Create a dummy icon info with just white icon
 * 2) Inflate a strip down layout definition for Launcher
 * 3) Place appropriate elements like icons and first-page qsb
 * 4) Measure and draw the view on a canvas
 */
open class LauncherPreviewRenderer(
    private val mContext: Context,
    private val mIdp: InvariantDeviceProfile
) : Callable<Bitmap> {

    private val mUiHandler = Handler(Looper.getMainLooper())
    private val mDp: DeviceProfile = mIdp.portraitProfile.copy(mContext)
    private val mInsets = Rect()

    private val mWorkspaceItemInfo: WorkspaceItemInfo

    init {
        // TODO: get correct insets once display cutout API is available.
        mInsets.left = (mDp.widthPx - mDp.availableWidthPx) / 2
        mInsets.right = mInsets.left
        mInsets.top = (mDp.heightPx - mDp.availableHeightPx) / 2
        mInsets.bottom = mInsets.top
        mDp.updateInsets(mInsets)

        val iconFactory =
            object : BaseIconFactory(mContext, mIdp.fillResIconDpi, mIdp.iconBitmapSize) {}
        val iconInfo = iconFactory.createBadgedIconBitmap(AdaptiveIconDrawable(
            ColorDrawable(Color.WHITE), ColorDrawable(Color.WHITE)),
            Process.myUserHandle(),
            Build.VERSION.SDK_INT)

        mWorkspaceItemInfo = WorkspaceItemInfo()
        mWorkspaceItemInfo.applyFrom(iconInfo)
        mWorkspaceItemInfo.intent = Intent()
        mWorkspaceItemInfo.title = mContext.getString(R.string.label_application)
        mWorkspaceItemInfo.contentDescription = mWorkspaceItemInfo.title
    }

    override fun call(): Bitmap {
        return BitmapRenderer.createHardwareBitmap(mDp.widthPx, mDp.heightPx) { c ->
            if (Looper.myLooper() == Looper.getMainLooper()) {
                MainThreadRenderer(mContext).renderScreenShot(c)
            } else {
                val latch = CountDownLatch(1)
                Utilities.postAsyncCallback(mUiHandler) {
                    MainThreadRenderer(mContext).renderScreenShot(c)
                    latch.countDown()
                }

                try {
                    latch.await()
                } catch (e: Exception) {
                    Log.e(TAG, "Error drawing on main thread", e)
                }
            }
        }
    }

    private inner class MainThreadRenderer(context: Context) :
        ContextThemeWrapper(context, R.style.AppTheme),
        ActivityContext, WorkspaceLayoutManager, LayoutInflater.Factory2 {

        private val mHomeElementInflater: LayoutInflater
        private val mRootView: InsettableFrameLayout

        private val mHotseat: Hotseat
        private val mWorkspace: CellLayout

        init {
            mHomeElementInflater = LayoutInflater.from(
                ContextThemeWrapper(this, R.style.HomeScreenElementTheme))
            mHomeElementInflater.factory2 = this

            mRootView = mHomeElementInflater.inflate(
                R.layout.launcher_preview_layout, null, false) as InsettableFrameLayout
            mRootView.setInsets(mInsets)
            measureView(mRootView, mDp.widthPx, mDp.heightPx)

            mHotseat = mRootView.findViewById(R.id.hotseat)
            mHotseat.resetLayout(false)

            mWorkspace = mRootView.findViewById(R.id.workspace)
            mWorkspace.setPadding(mDp.workspacePadding.left + mDp.cellLayoutPaddingLeftRightPx,
                mDp.workspacePadding.top,
                mDp.workspacePadding.right + mDp.cellLayoutPaddingLeftRightPx,
                mDp.workspacePadding.bottom)
        }

        override fun onCreateView(
            parent: View?, name: String, context: Context, attrs: AttributeSet
        ): View? {
            if ("TextClock" == name) {
                // Workaround for TextClock accessing handler for unregistering ticker.
                return object : TextClock(context, attrs) {
                    override fun getHandler(): Handler = mUiHandler
                }
            } else if ("fragment" != name) {
                return null
            }

            val ta = context.obtainStyledAttributes(attrs, R.styleable.PreviewFragment)
            @Suppress("DEPRECATION")
            val f = Fragment.instantiate(
                context, ta.getString(R.styleable.PreviewFragment_android_name)) as FragmentWithPreview
            f.enterPreviewMode(context)
            f.onInit(null)

            @Suppress("DEPRECATION")
            val view = f.onCreateView(LayoutInflater.from(context), parent as ViewGroup?, null)
            view!!.id = ta.getInt(R.styleable.PreviewFragment_android_id, View.NO_ID)
            return view
        }

        override fun onCreateView(name: String, context: Context, attrs: AttributeSet): View? =
            onCreateView(null, name, context, attrs)

        override fun getDragLayer(): BaseDragLayer<*> = throw UnsupportedOperationException()

        override fun getDeviceProfile(): DeviceProfile = mDp

        override fun getHotseat(): Hotseat = mHotseat

        override fun getScreenWithId(screenId: Int): CellLayout = mWorkspace

        private fun inflateAndAddIcon(info: WorkspaceItemInfo) {
            val icon = mHomeElementInflater.inflate(
                R.layout.app_icon, mWorkspace, false) as BubbleTextView
            icon.applyFromWorkspaceItem(info)
            addInScreenFromBind(icon, info)
        }

        private fun dispatchVisibilityAggregated(view: View, visible: Boolean) {
            var isVisible = visible
            // Similar to View.dispatchVisibilityAggregated implementation.
            val thisVisible = view.visibility == VISIBLE
            if (thisVisible || !isVisible) {
                view.onVisibilityAggregated(isVisible)
            }

            if (view is ViewGroup) {
                isVisible = thisVisible && isVisible
                val count = view.childCount

                for (i in 0 until count) {
                    dispatchVisibilityAggregated(view.getChildAt(i), isVisible)
                }
            }
        }

        fun renderScreenShot(canvas: Canvas) {
            // Add hotseat icons
            for (i in 0 until mIdp.numHotseatIcons) {
                val info = WorkspaceItemInfo(mWorkspaceItemInfo)
                info.container = Favorites.CONTAINER_HOTSEAT
                info.screenId = i
                inflateAndAddIcon(info)
            }

            // Add workspace icons
            for (i in 0 until mIdp.numColumns) {
                val info = WorkspaceItemInfo(mWorkspaceItemInfo)
                info.container = Favorites.CONTAINER_DESKTOP
                info.screenId = 0
                info.cellX = i
                info.cellY = mIdp.numRows - 1
                inflateAndAddIcon(info)
            }

            // Add first page QSB
            if (FeatureFlags.QSB_ON_FIRST_SCREEN) {
                val qsb = mHomeElementInflater.inflate(
                    R.layout.search_container_workspace, mWorkspace, false)
                val lp = CellLayout.LayoutParams(0, 0, mWorkspace.countX, 1)
                lp.canReorder = false
                mWorkspace.addViewToCellLayout(qsb, 0, R.id.search_container_workspace, lp, true)
            }

            // Setup search view
            val searchUiManager: SearchUiManager =
                mRootView.findViewById<View>(R.id.search_container_all_apps) as SearchUiManager
            mRootView.findViewById<View>(R.id.apps_view).translationY =
                mDp.heightPx - searchUiManager.getScrollRangeDelta(mInsets)

            measureView(mRootView, mDp.widthPx, mDp.heightPx)
            dispatchVisibilityAggregated(mRootView, true)
            measureView(mRootView, mDp.widthPx, mDp.heightPx)
            // Additional measure for views which use auto text size API
            measureView(mRootView, mDp.widthPx, mDp.heightPx)

            mRootView.draw(canvas)
            dispatchVisibilityAggregated(mRootView, false)
        }
    }

    companion object {
        private const val TAG = "LauncherPreviewRenderer"

        private fun measureView(view: View, width: Int, height: Int) {
            view.measure(makeMeasureSpec(width, EXACTLY), makeMeasureSpec(height, EXACTLY))
            view.layout(0, 0, width, height)
        }
    }
}
