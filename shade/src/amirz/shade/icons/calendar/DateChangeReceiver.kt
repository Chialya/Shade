package amirz.shade.icons.calendar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.Executors
import amirz.shade.util.AppReloader

/**
 * Listens for date change events and uses the IconReloader to reload all loaded calendar icons
 * when the date has changed.
 */
class DateChangeReceiver(context: Context) : BroadcastReceiver() {
    private val mDynamicCalendars: MutableSet<ComponentKey> = HashSet()

    init {
        val filter = IntentFilter(Intent.ACTION_DATE_CHANGED)
        filter.addAction(Intent.ACTION_TIME_CHANGED)
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED)
        val handler = Handler(Executors.MODEL_EXECUTOR.looper)
        context.registerReceiver(this, filter, null, handler)
    }

    fun setIsDynamic(key: ComponentKey, calendar: Boolean) {
        if (calendar) {
            mDynamicCalendars.add(key)
        } else {
            mDynamicCalendars.remove(key)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        AppReloader.get(context).reload(mDynamicCalendars)
    }
}
