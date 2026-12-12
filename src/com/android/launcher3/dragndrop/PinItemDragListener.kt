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

import android.appwidget.AppWidgetManager
import android.content.pm.LauncherApps.PinItemRequest
import android.graphics.Rect
import android.os.CancellationSignal
import android.view.DragEvent
import android.view.View
import android.widget.RemoteViews
import com.android.launcher3.DragSource
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAppWidgetProviderInfo
import com.android.launcher3.PendingAddItemInfo
import com.android.launcher3.uioverrides.UiFactory
import com.android.launcher3.widget.PendingAddShortcutInfo
import com.android.launcher3.widget.PendingAddWidgetInfo
import com.android.launcher3.widget.PendingItemDragHelper
import com.android.launcher3.widget.WidgetAddFlowHandler

/**
 * [DragSource] for handling drop from a different window. This object is initialized
 * in the source window and is passed on to the Launcher activity as an Intent extra.
 */
class PinItemDragListener(
    private val mRequest: PinItemRequest,
    previewRect: Rect,
    previewBitmapWidth: Int,
    previewViewWidth: Int
) : BaseItemDragListener(previewRect, previewBitmapWidth, previewViewWidth) {

    private val mCancelSignal = CancellationSignal()

    override fun onDragStart(event: DragEvent): Boolean {
        if (!mRequest.isValid) {
            return false
        }
        return super.onDragStart(event)
    }

    override fun init(launcher: Launcher, alreadyOnHome: Boolean): Boolean {
        super.init(launcher, alreadyOnHome)
        if (!alreadyOnHome) {
            UiFactory.useFadeOutAnimationForLauncherStart(launcher, mCancelSignal)
        }
        return false
    }

    override fun createDragHelper(): PendingItemDragHelper {
        val launcher = mLauncher!!
        val item: PendingAddItemInfo
        if (mRequest.requestType == PinItemRequest.REQUEST_TYPE_SHORTCUT) {
            item = PendingAddShortcutInfo(
                PinShortcutRequestActivityInfo(mRequest, launcher))
        } else {
            // mRequest.getRequestType() == PinItemRequest.REQUEST_TYPE_APPWIDGET
            val providerInfo = LauncherAppWidgetProviderInfo.fromProviderInfo(
                launcher, mRequest.getAppWidgetProviderInfo(launcher))
            val flowHandler = PinWidgetFlowHandler(providerInfo, mRequest)
            item = object : PendingAddWidgetInfo(providerInfo) {
                override fun getHandler(): WidgetAddFlowHandler = flowHandler
            }
        }
        val view = View(launcher)
        view.tag = item

        val dragHelper = PendingItemDragHelper(view)
        if (mRequest.requestType == PinItemRequest.REQUEST_TYPE_APPWIDGET) {
            dragHelper.setPreview(getPreview(mRequest))
        }
        return dragHelper
    }

    override fun postCleanup() {
        super.postCleanup()
        mCancelSignal.cancel()
    }

    companion object {
        @JvmStatic
        fun getPreview(request: PinItemRequest): RemoteViews? {
            val extras = request.extras
            if (extras != null) {
                return extras.getParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW,
                    RemoteViews::class.java)
            }
            return null
        }
    }
}
