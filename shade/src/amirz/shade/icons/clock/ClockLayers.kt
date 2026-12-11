package amirz.shade.icons.clock

import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import java.util.Calendar
import java.util.TimeZone

internal class ClockLayers {
    var mDrawable: AdaptiveIconDrawable? = null
    var mLayerDrawable: LayerDrawable? = null
    private val mCurrentTime: Calendar = Calendar.getInstance()
    var mHourIndex = 0
    var mMinuteIndex = 0
    var mSecondIndex = 0
    var mDefaultHour = 0
    var mDefaultMinute = 0
    var mDefaultSecond = 0
    var scale = 0f
    var offset = 0f
    var bitmap: Bitmap? = null

    fun setDrawable(drawable: Drawable) {
        val adaptive = drawable as AdaptiveIconDrawable
        mDrawable = adaptive
        mLayerDrawable = adaptive.foreground as LayerDrawable
    }

    fun copy(): ClockLayers? {
        val drawable = mDrawable ?: return null
        val clone = ClockLayers()
        clone.scale = scale
        clone.offset = offset
        clone.mHourIndex = mHourIndex
        clone.mMinuteIndex = mMinuteIndex
        clone.mSecondIndex = mSecondIndex
        clone.mDefaultHour = mDefaultHour
        clone.mDefaultMinute = mDefaultMinute
        clone.mDefaultSecond = mDefaultSecond
        clone.setDrawable(drawable.constantState!!.newDrawable())
        clone.bitmap = bitmap
        return if (clone.mLayerDrawable != null) clone else null
    }

    fun updateAngles(): Boolean {
        mCurrentTime.timeInMillis = System.currentTimeMillis()

        val hour = (mCurrentTime.get(Calendar.HOUR) + (12 - mDefaultHour)) % 12
        val minute = (mCurrentTime.get(Calendar.MINUTE) + (60 - mDefaultMinute)) % 60
        val second = (mCurrentTime.get(Calendar.SECOND) + (60 - mDefaultSecond)) % 60

        val layers = mLayerDrawable!!
        var hasChanged = false
        if (mHourIndex != -1 && layers.getDrawable(mHourIndex)
                .setLevel(hour * 60 + mCurrentTime.get(Calendar.MINUTE))) {
            hasChanged = true
        }
        if (mMinuteIndex != -1 && layers.getDrawable(mMinuteIndex)
                .setLevel(minute + mCurrentTime.get(Calendar.HOUR) * 60)) {
            hasChanged = true
        }
        if (mSecondIndex != -1 && layers.getDrawable(mSecondIndex).setLevel(second * 10)) {
            hasChanged = true
        }
        return hasChanged
    }

    fun setTimeZone(timeZone: TimeZone) {
        mCurrentTime.timeZone = timeZone
    }
}
