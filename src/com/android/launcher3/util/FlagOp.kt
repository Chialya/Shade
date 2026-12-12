
package com.android.launcher3.util

fun interface FlagOp {

    fun apply(flags: Int): Int

    companion object {
        @JvmField
        val NO_OP = FlagOp { i -> i }

        @JvmStatic
        fun addFlag(flag: Int): FlagOp = FlagOp { i -> i or flag }

        @JvmStatic
        fun removeFlag(flag: Int): FlagOp = FlagOp { i -> i and flag.inv() }
    }
}
