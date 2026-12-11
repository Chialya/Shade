package amirz.unread.calendar

import android.content.Intent
import android.content.IntentFilter
import amirz.unread.AutoRegisterReceiver

class DateBroadcastReceiver(onReceive: Runnable) : AutoRegisterReceiver(onReceive) {
    override fun getFilter(): IntentFilter = IntentFilter().apply {
        addAction(Intent.ACTION_TIME_TICK)
        addAction(Intent.ACTION_TIME_CHANGED)
        addAction(Intent.ACTION_TIMEZONE_CHANGED)
        addAction(Intent.ACTION_DATE_CHANGED)
    }
}
