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

import android.util.Property
import android.view.View

/**
 * Utility class to handle separating a single value as a factor of multiple values
 */
open class MultiValueAlpha(private val mView: View, size: Int) {

    private val mMyProperties: Array<AlphaProperty>
    private var mValidMask = 0

    init {
        mMyProperties = Array(size) { i ->
            val myMask = 1 shl i
            mValidMask = mValidMask or myMask
            AlphaProperty(myMask)
        }
    }

    override fun toString(): String = mMyProperties.contentToString()

    fun getProperty(index: Int): AlphaProperty = mMyProperties[index]

    inner class AlphaProperty internal constructor(private val mMyMask: Int) {

        private var mValue = 1f

        // Factor of all other alpha channels, only valid if mMyMask is present in mValidMask.
        private var mOthers = 1f

        var value: Float
            get() = mValue
            set(value) {
                if (mValue == value) {
                    return
                }

                if (mValidMask and mMyMask == 0) {
                    // Our cache value is not correct, recompute it.
                    mOthers = 1f
                    for (prop in mMyProperties) {
                        if (prop !== this) {
                            mOthers *= prop.mValue
                        }
                    }
                }

                // Since we have changed our value, all other caches except our own need to be
                // recomputed. Change mValidMask to indicate the new valid caches (only our own).
                mValidMask = mMyMask
                mValue = value

                mView.alpha = mOthers * mValue
            }

        override fun toString(): String = mValue.toString()
    }

    companion object {
        @JvmField
        val VALUE: Property<AlphaProperty, Float> =
            object : Property<AlphaProperty, Float>(java.lang.Float.TYPE, "value") {
                override fun get(alphaProperty: AlphaProperty): Float = alphaProperty.value

                override fun set(obj: AlphaProperty, value: Float) {
                    obj.value = value
                }
            }
    }
}
