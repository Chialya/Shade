/*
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

import android.util.SparseArray

/**
 * Extension of [SparseArray] with some utility methods.
 */
open class IntSparseArrayMap<E> : SparseArray<E>(), Iterable<E> {

    fun containsKey(key: Int): Boolean = indexOfKey(key) >= 0

    fun isEmpty(): Boolean = size() <= 0

    @Suppress("UNCHECKED_CAST")
    override fun clone(): IntSparseArrayMap<E> = super.clone() as IntSparseArrayMap<E>

    override fun iterator(): MutableIterator<E> = ValueIterator()

    @Thunk
    internal inner class ValueIterator : MutableIterator<E> {

        private var mNextIndex = 0

        override fun hasNext(): Boolean = mNextIndex < size()

        override fun next(): E = valueAt(mNextIndex++)

        override fun remove() {
            throw UnsupportedOperationException()
        }
    }
}
