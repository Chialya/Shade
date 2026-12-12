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

import java.util.Arrays
import java.util.StringTokenizer

/**
 * Copy of the platform hidden implementation of android.util.IntArray.
 * Implements a growing array of int primitives.
 */
open class IntArray : Cloneable {

    @JvmField
    internal var mValues: kotlin.IntArray

    @JvmField
    internal var mSize: Int

    private constructor(array: kotlin.IntArray, size: Int) {
        mValues = array
        mSize = size
    }

    /**
     * Creates an empty IntArray with the default initial capacity.
     */
    constructor() : this(10)

    /**
     * Creates an empty IntArray with the specified initial capacity.
     */
    constructor(initialCapacity: Int) {
        mValues = if (initialCapacity == 0) EMPTY_INT else kotlin.IntArray(initialCapacity)
        mSize = 0
    }

    /**
     * Appends the specified value to the end of this array.
     */
    fun add(value: Int) {
        add(mSize, value)
    }

    /**
     * Inserts a value at the specified position in this array. If the specified index is equal to
     * the length of the array, the value is added at the end.
     *
     * @throws IndexOutOfBoundsException when index &lt; 0 || index &gt; size()
     */
    fun add(index: Int, value: Int) {
        ensureCapacity(1)
        val rightSegment = mSize - index
        mSize++
        checkBounds(mSize, index)

        if (rightSegment != 0) {
            // Move by 1 all values from the right of 'index'
            System.arraycopy(mValues, index, mValues, index + 1, rightSegment)
        }

        mValues[index] = value
    }

    /**
     * Adds the values in the specified array to this array.
     */
    fun addAll(values: IntArray) {
        val count = values.mSize
        ensureCapacity(count)

        System.arraycopy(values.mValues, 0, mValues, mSize, count)
        mSize += count
    }

    /**
     * Sets the array to be same as {@param other}
     */
    fun copyFrom(other: IntArray) {
        clear()
        addAll(other)
    }

    /**
     * Ensures capacity to append at least `count` values.
     */
    private fun ensureCapacity(count: Int) {
        val currentSize = mSize
        val minCapacity = currentSize + count
        if (minCapacity >= mValues.size) {
            val targetCap = currentSize + if (currentSize < MIN_CAPACITY_INCREMENT / 2)
                MIN_CAPACITY_INCREMENT else currentSize shr 1
            val newCapacity = if (targetCap > minCapacity) targetCap else minCapacity
            val newValues = kotlin.IntArray(newCapacity)
            System.arraycopy(mValues, 0, newValues, 0, currentSize)
            mValues = newValues
        }
    }

    /**
     * Removes all values from this array.
     */
    fun clear() {
        mSize = 0
    }

    public override fun clone(): IntArray = wrap(*toArray())

    override fun equals(other: Any?): Boolean {
        if (other === this) {
            return true
        }
        if (other is IntArray) {
            if (mSize == other.mSize) {
                for (i in 0 until mSize) {
                    if (other.mValues[i] != mValues[i]) {
                        return false
                    }
                }
                return true
            }
        }
        return false
    }

    override fun hashCode(): Int = super.hashCode()

    /**
     * Returns the value at the specified position in this array.
     */
    operator fun get(index: Int): Int {
        checkBounds(mSize, index)
        return mValues[index]
    }

    /**
     * Sets the value at the specified position in this array.
     */
    operator fun set(index: Int, value: Int) {
        checkBounds(mSize, index)
        mValues[index] = value
    }

    /**
     * Returns the index of the first occurrence of the specified value in this
     * array, or -1 if this array does not contain the value.
     */
    fun indexOf(value: Int): Int {
        val n = mSize
        for (i in 0 until n) {
            if (mValues[i] == value) {
                return i
            }
        }
        return -1
    }

    operator fun contains(value: Int): Boolean = indexOf(value) >= 0

    fun isEmpty(): Boolean = mSize == 0

    /**
     * Removes the value at the specified index from this array.
     */
    fun removeIndex(index: Int) {
        checkBounds(mSize, index)
        System.arraycopy(mValues, index + 1, mValues, index, mSize - index - 1)
        mSize--
    }

    /**
     * Removes the values if it exists
     */
    fun removeValue(value: Int) {
        val index = indexOf(value)
        if (index >= 0) {
            removeIndex(index)
        }
    }

    /**
     * Removes the values if it exists
     */
    fun removeAllValues(values: IntArray) {
        for (i in 0 until values.mSize) {
            removeValue(values.mValues[i])
        }
    }

    /**
     * Returns the number of values in this array.
     */
    fun size(): Int = mSize

    /**
     * Returns a new array with the contents of this IntArray.
     */
    fun toArray(): kotlin.IntArray = if (mSize == 0) EMPTY_INT else Arrays.copyOf(mValues, mSize)

    /**
     * Returns a comma separate list of all values.
     */
    fun toConcatString(): String {
        val b = StringBuilder()
        for (i in 0 until mSize) {
            if (i > 0) {
                b.append(", ")
            }
            b.append(mValues[i])
        }
        return b.toString()
    }

    companion object {
        private const val MIN_CAPACITY_INCREMENT = 12
        private val EMPTY_INT = kotlin.IntArray(0)

        /**
         * Creates an IntArray wrapping the given primitive int array.
         */
        @JvmStatic
        fun wrap(vararg array: Int): IntArray = IntArray(array, array.size)

        @JvmStatic
        fun fromConcatString(concatString: String): IntArray {
            val tokenizer = StringTokenizer(concatString, ",")
            val array = kotlin.IntArray(tokenizer.countTokens())
            var count = 0
            while (tokenizer.hasMoreTokens()) {
                array[count] = tokenizer.nextToken().trim().toInt()
                count++
            }
            return IntArray(array, array.size)
        }

        /**
         * Throws [ArrayIndexOutOfBoundsException] if the index is out of bounds.
         *
         * @param len length of the array. Must be non-negative
         * @param index the index to check
         * @throws ArrayIndexOutOfBoundsException if the `index` is out of bounds of the array
         */
        private fun checkBounds(len: Int, index: Int) {
            if (index < 0 || len <= index) {
                throw ArrayIndexOutOfBoundsException("length=$len; index=$index")
            }
        }
    }
}
