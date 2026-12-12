/**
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
package com.android.launcher3.util

import android.os.Parcel
import android.os.Parcelable
import android.util.SparseArray

open class ParcelableSparseArray : SparseArray<Parcelable>(), Parcelable {

    override fun describeContents(): Int = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        val count = size()
        dest.writeInt(count)
        for (i in 0 until count) {
            dest.writeInt(keyAt(i))
            dest.writeParcelable(valueAt(i), 0)
        }
    }

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<ParcelableSparseArray> =
            object : Parcelable.Creator<ParcelableSparseArray> {
                override fun createFromParcel(source: Parcel): ParcelableSparseArray {
                    val array = ParcelableSparseArray()
                    val loader = array.javaClass.classLoader
                    val count = source.readInt()
                    for (i in 0 until count) {
                        array.put(source.readInt(),
                            source.readParcelable(loader, Parcelable::class.java))
                    }
                    return array
                }

                override fun newArray(size: Int): Array<ParcelableSparseArray?> {
                    return arrayOfNulls(size)
                }
            }
    }
}
