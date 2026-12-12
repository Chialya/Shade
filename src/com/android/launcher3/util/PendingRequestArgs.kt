/*
 * Copyright (C) 2016 The Android Open Source Project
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
package com.android.launcher3.util

import android.content.ContentValues
import android.content.Intent
import android.os.Parcel
import android.os.Parcelable
import android.os.UserHandle
import com.android.launcher3.ItemInfo
import com.android.launcher3.widget.WidgetAddFlowHandler

/**
 * Utility class to store information regarding a pending request made by launcher. This information
 * can be saved across launcher instances.
 */
open class PendingRequestArgs : ItemInfo, Parcelable {

    private val mArg1: Int
    private val mObjectType: Int
    private val mObject: Parcelable?

    constructor(info: ItemInfo) {
        mArg1 = 0
        mObjectType = TYPE_NONE
        mObject = null

        copyFrom(info)
    }

    private constructor(arg1: Int, objectType: Int, obj: Parcelable?) {
        mArg1 = arg1
        mObjectType = objectType
        mObject = obj
    }

    constructor(parcel: Parcel) {
        readFromValues(ContentValues.CREATOR.createFromParcel(parcel))
        user = parcel.readParcelable(null, UserHandle::class.java)!!

        mArg1 = parcel.readInt()
        mObjectType = parcel.readInt()
        mObject = parcel.readParcelable(javaClass.classLoader, Parcelable::class.java)
    }

    override fun describeContents(): Int = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        val itemValues = ContentValues()
        writeToValues(ContentWriter(itemValues, null))
        itemValues.writeToParcel(dest, flags)
        dest.writeParcelable(user, flags)

        dest.writeInt(mArg1)
        dest.writeInt(mObjectType)
        dest.writeParcelable(mObject, flags)
    }

    val widgetHandler: WidgetAddFlowHandler?
        get() = if (mObjectType == TYPE_APP_WIDGET) mObject as WidgetAddFlowHandler? else null

    val widgetId: Int
        get() = if (mObjectType == TYPE_APP_WIDGET) mArg1 else 0

    val pendingIntent: Intent?
        get() = if (mObjectType == TYPE_INTENT) mObject as Intent? else null

    val requestCode: Int
        get() = if (mObjectType == TYPE_INTENT) mArg1 else 0

    companion object {
        private const val TYPE_NONE = 0
        private const val TYPE_INTENT = 1
        private const val TYPE_APP_WIDGET = 2

        @JvmStatic
        fun forWidgetInfo(
            appWidgetId: Int, widgetHandler: WidgetAddFlowHandler?, info: ItemInfo
        ): PendingRequestArgs {
            val args = PendingRequestArgs(appWidgetId, TYPE_APP_WIDGET, widgetHandler)
            args.copyFrom(info)
            return args
        }

        @JvmStatic
        fun forIntent(requestCode: Int, intent: Intent?, info: ItemInfo): PendingRequestArgs {
            val args = PendingRequestArgs(requestCode, TYPE_INTENT, intent)
            args.copyFrom(info)
            return args
        }

        @JvmField
        val CREATOR: Parcelable.Creator<PendingRequestArgs> =
            object : Parcelable.Creator<PendingRequestArgs> {
                override fun createFromParcel(source: Parcel): PendingRequestArgs {
                    return PendingRequestArgs(source)
                }

                override fun newArray(size: Int): Array<PendingRequestArgs?> {
                    return arrayOfNulls(size)
                }
            }
    }
}
