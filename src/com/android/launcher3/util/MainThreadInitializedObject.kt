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
package com.android.launcher3.util

import android.content.Context
import android.os.Looper
import androidx.annotation.VisibleForTesting
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.ResourceBasedOverride.Overrides
import java.util.concurrent.ExecutionException

/**
 * Utility class for defining singletons which are initiated on main thread.
 */
open class MainThreadInitializedObject<T : Any>(private val mProvider: ObjectProvider<T>) {

    private var mValue: T? = null

    fun get(context: Context?): T {
        val value = mValue
        if (value != null) {
            return value
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            val created = mProvider.get(context!!.applicationContext)
            mValue = created
            return created
        }
        try {
            return MAIN_EXECUTOR.submit<T> { get(context) }.get()
        } catch (e: InterruptedException) {
            throw RuntimeException(e)
        } catch (e: ExecutionException) {
            throw RuntimeException(e)
        }
    }

    val noCreate: T?
        get() = mValue

    @VisibleForTesting
    fun initializeForTesting(value: T?) {
        mValue = value
    }

    fun interface ObjectProvider<T> {
        fun get(context: Context): T
    }

    companion object {
        /**
         * Initializes a provider based on resource overrides
         */
        @JvmStatic
        fun <T : ResourceBasedOverride> forOverride(
            clazz: Class<T>, resourceId: Int
        ): MainThreadInitializedObject<T> {
            return MainThreadInitializedObject { c -> Overrides.getObject(clazz, c, resourceId) }
        }
    }
}
