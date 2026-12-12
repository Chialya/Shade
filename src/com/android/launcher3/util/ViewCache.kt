/*
 * Copyright (C) 2019 The Android Open Source Project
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

import android.content.Context
import android.util.SparseArray
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup

/**
 * Utility class to cache views at an activity level
 */
open class ViewCache {

    @JvmField
    protected val mCache = SparseArray<CacheEntry>()

    fun setCacheSize(layoutId: Int, size: Int) {
        mCache.put(layoutId, CacheEntry(size))
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : View> getView(layoutId: Int, context: Context, parent: ViewGroup?): T {
        var entry = mCache.get(layoutId)
        if (entry == null) {
            entry = CacheEntry(1)
            mCache.put(layoutId, entry)
        }

        if (entry.mCurrentSize > 0) {
            entry.mCurrentSize--
            val result = entry.mViews[entry.mCurrentSize] as T
            entry.mViews[entry.mCurrentSize] = null
            return result
        }

        return LayoutInflater.from(context).inflate(layoutId, parent, false) as T
    }

    fun recycleView(layoutId: Int, view: View?) {
        val entry = mCache.get(layoutId)
        if (entry != null && entry.mCurrentSize < entry.mMaxSize) {
            entry.mViews[entry.mCurrentSize] = view
            entry.mCurrentSize++
        }
    }

    protected class CacheEntry(@JvmField val mMaxSize: Int) {
        @JvmField
        val mViews: Array<View?> = arrayOfNulls(mMaxSize)
        @JvmField
        var mCurrentSize = 0
    }
}
