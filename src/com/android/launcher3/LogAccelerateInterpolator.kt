package com.android.launcher3

import android.animation.TimeInterpolator

open class LogAccelerateInterpolator(base: Int, drift: Int) : TimeInterpolator {

    @JvmField var mBase: Int = base
    @JvmField var mDrift: Int = drift
    @JvmField val mLogScale: Float = 1f / computeLog(1f, mBase, mDrift)

    override fun getInterpolation(t: Float): Float {
        // Due to rounding issues, the interpolation doesn't quite reach 1 even though it should.
        // To account for this, we short-circuit to return 1 if the input is 1.
        return if (t.compareTo(1f) == 0) 1f else 1 - computeLog(1 - t, mBase, mDrift) * mLogScale
    }

    companion object {
        @JvmStatic
        fun computeLog(t: Float, base: Int, drift: Int): Float {
            return -Math.pow(base.toDouble(), -t.toDouble()).toFloat() + 1 + (drift * t)
        }
    }
}
