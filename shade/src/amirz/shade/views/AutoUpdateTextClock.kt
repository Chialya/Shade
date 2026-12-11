package amirz.shade.views

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.text.format.DateUtils.FORMAT_ABBREV_MONTH
import android.text.format.DateUtils.FORMAT_SHOW_DATE
import android.text.format.DateUtils.FORMAT_SHOW_WEEKDAY
import java.util.Calendar

class AutoUpdateTextClock(
    private val mTarget: DoubleShadowTextView,
    private val mFormat: CharSequence?
) {
    private var mTime: Calendar? = null
    private var mRegistered = false

    private val mIntentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (Intent.ACTION_TIMEZONE_CHANGED == intent.action) {
                loadCalendarTimeZone()
            }
            onTimeChanged()
        }
    }

    private fun loadCalendarTimeZone() {
        mTime = Calendar.getInstance()
    }

    private fun onTimeChanged() {
        if (mFormat == null) {
            mTarget.updateText(DateUtils.formatDateTime(
                mTarget.context, System.currentTimeMillis(),
                FORMAT_SHOW_WEEKDAY or FORMAT_SHOW_DATE or FORMAT_ABBREV_MONTH))
        } else {
            val time = mTime!!
            time.timeInMillis = System.currentTimeMillis()
            mTarget.updateText(DateFormat.format(mFormat, time))
        }
    }

    fun registerReceiver() {
        if (!mRegistered) {
            mRegistered = true
            val filter = IntentFilter()
            filter.addAction(Intent.ACTION_TIME_TICK)
            filter.addAction(Intent.ACTION_TIME_CHANGED)
            filter.addAction(Intent.ACTION_TIMEZONE_CHANGED)
            mTarget.context.registerReceiver(mIntentReceiver, filter)

            loadCalendarTimeZone()
            onTimeChanged()
        }
    }

    fun unregisterReceiver() {
        if (mRegistered) {
            mRegistered = false
            mTarget.context.unregisterReceiver(mIntentReceiver)
        }
    }
}
