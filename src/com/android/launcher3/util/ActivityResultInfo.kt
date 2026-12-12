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

import android.content.Intent
import android.os.Parcel
import android.os.Parcelable

/**
 * Utility class which stores information from onActivityResult
 */
open class ActivityResultInfo(
    @JvmField val requestCode: Int,
    @JvmField val resultCode: Int,
    @JvmField val data: Intent?
) : Parcelable {

    private constructor(parcel: Parcel) : this(
        parcel.readInt(),
        parcel.readInt(),
        if (parcel.readInt() != 0) Intent.CREATOR.createFromParcel(parcel) else null
    )

    override fun describeContents(): Int = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeInt(requestCode)
        dest.writeInt(resultCode)
        if (data != null) {
            dest.writeInt(1)
            data.writeToParcel(dest, flags)
        } else {
            dest.writeInt(0)
        }
    }

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<ActivityResultInfo> =
            object : Parcelable.Creator<ActivityResultInfo> {
                override fun createFromParcel(source: Parcel): ActivityResultInfo {
                    return ActivityResultInfo(source)
                }

                override fun newArray(size: Int): Array<ActivityResultInfo?> {
                    return arrayOfNulls(size)
                }
            }
    }
}
