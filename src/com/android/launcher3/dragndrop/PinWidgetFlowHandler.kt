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
import android.appwidget.AppWidgetProviderInfo
import android.content.pm.LauncherApps.PinItemRequest
import android.os.Bundle
import android.os.Parcel
import android.os.Parcelable
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.widget.WidgetAddFlowHandler

/**
 * Extension of WidgetAddFlowHandler to handle pin item request behavior.
 *
 * No config activity is shown even if it is defined in widget config. And a callback is sent when
 * the widget is bound.
 */
class PinWidgetFlowHandler : WidgetAddFlowHandler, Parcelable {

    private val mRequest: PinItemRequest

    constructor(providerInfo: AppWidgetProviderInfo, request: PinItemRequest) :
            super(providerInfo) {
        mRequest = request
    }

    private constructor(parcel: Parcel) : super(parcel) {
        mRequest = PinItemRequest.CREATOR.createFromParcel(parcel)
    }

    override fun writeToParcel(parcel: Parcel, i: Int) {
        super.writeToParcel(parcel, i)
        mRequest.writeToParcel(parcel, i)
    }

    override fun startConfigActivity(launcher: Launcher, appWidgetId: Int, info: ItemInfo,
            requestCode: Int): Boolean {
        val extras = Bundle()
        extras.putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        mRequest.accept(extras)
        return false
    }

    override fun needsConfigure(): Boolean = false

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<PinWidgetFlowHandler> =
            object : Parcelable.Creator<PinWidgetFlowHandler> {
                override fun createFromParcel(source: Parcel): PinWidgetFlowHandler {
                    return PinWidgetFlowHandler(source)
                }

                override fun newArray(size: Int): Array<PinWidgetFlowHandler?> {
                    return arrayOfNulls(size)
                }
            }
    }
}
