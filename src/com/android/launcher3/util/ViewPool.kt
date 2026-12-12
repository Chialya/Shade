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
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.AnyThread
import androidx.annotation.UiThread

/**
 * Utility class to maintain a pool of reusable views.
 * During initialization, views are inflated on the background thread.
 */
open class ViewPool<T>(
    context: Context,
    private val mParent: ViewGroup?,
    private val mLayoutId: Int,
    maxSize: Int,
    initialSize: Int
) where T : View, T : ViewPool.Reusable {

    private val mPool: Array<Any?> = arrayOfNulls(maxSize)
    private val mInflater: LayoutInflater = LayoutInflater.from(context)

    private var mCurrentSize = 0

    init {
        if (initialSize > 0) {
            initPool(initialSize)
        }
    }

    @UiThread
    private fun initPool(initialSize: Int) {
        Preconditions.assertUIThread()
        val handler = Handler(Looper.getMainLooper())

        // LayoutInflater is not thread save as it maintains a global variable 'mConstructorArgs'.
        // Create a different copy to use on the background thread.
        val inflater = mInflater.cloneInContext(mInflater.context)

        // Inflate views on a non looper thread. This allows us to catch errors like calling
        // "new Handler()" in constructor easily.
        Thread({
            for (i in 0 until initialSize) {
                val view = inflateNewView(inflater)
                handler.post { addToPool(view) }
            }
        }, "ViewPool-init").start()
    }

    @UiThread
    fun recycle(view: T) {
        Preconditions.assertUIThread()
        view.onRecycle()
        addToPool(view)
    }

    @UiThread
    private fun addToPool(view: T) {
        Preconditions.assertUIThread()
        if (mCurrentSize >= mPool.size) {
            // pool is full
            return
        }

        mPool[mCurrentSize] = view
        mCurrentSize++
    }

    @UiThread
    @Suppress("UNCHECKED_CAST")
    fun getView(): T {
        Preconditions.assertUIThread()
        if (mCurrentSize > 0) {
            mCurrentSize--
            return mPool[mCurrentSize] as T
        }
        return inflateNewView(mInflater)
    }

    @AnyThread
    @Suppress("UNCHECKED_CAST")
    private fun inflateNewView(inflater: LayoutInflater): T {
        return inflater.inflate(mLayoutId, mParent, false) as T
    }

    /**
     * Interface to indicate that a view is reusable
     */
    interface Reusable {
        /**
         * Called when a view is recycled / added back to the pool
         */
        fun onRecycle()
    }
}
