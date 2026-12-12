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

package com.android.launcher3.icons

import android.content.Context

/**
 * Wrapper class to provide access to [BaseIconFactory] and also to provide pool of this class
 * that are threadsafe.
 */
class IconFactory private constructor(
    context: Context, fillResIconDpi: Int, iconBitmapSize: Int,
    private val mPoolId: Int
) : BaseIconFactory(context, fillResIconDpi, iconBitmapSize) {

    private var next: IconFactory? = null

    /**
     * Recycles a LauncherIcons that may be in-use.
     */
    fun recycle() {
        synchronized(sPoolSync) {
            if (sPoolId != mPoolId) {
                return
            }
            // Clear any temporary state variables
            clear()

            next = sPool
            sPool = this
        }
    }

    override fun close() {
        recycle()
    }

    companion object {
        private val sPoolSync = Any()
        private var sPool: IconFactory? = null
        private var sPoolId = 0

        /**
         * Return a new Message instance from the global pool. Allows us to
         * avoid allocating new objects in many cases.
         */
        @JvmStatic
        fun obtain(context: Context): IconFactory {
            val poolId: Int
            synchronized(sPoolSync) {
                val m = sPool
                if (m != null) {
                    sPool = m.next
                    m.next = null
                    return m
                }
                poolId = sPoolId
            }

            return IconFactory(context,
                    context.resources.configuration.densityDpi,
                    context.resources.getDimensionPixelSize(R.dimen.default_icon_bitmap_size),
                    poolId)
        }

        @JvmStatic
        fun clearPool() {
            synchronized(sPoolSync) {
                sPool = null
                sPoolId++
            }
        }
    }
}
