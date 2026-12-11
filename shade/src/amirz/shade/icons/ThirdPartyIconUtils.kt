package amirz.shade.icons

import android.content.Context
import android.graphics.drawable.Drawable
import com.android.launcher3.util.ComponentKey
import amirz.shade.icons.calendar.DynamicCalendar
import amirz.shade.icons.clock.DynamicClock

internal object ThirdPartyIconUtils {
    fun getByKey(context: Context, key: ComponentKey, iconDpi: Int): Drawable? {
        // Google Clock.
        if (key.componentName == DynamicClock.DESK_CLOCK) {
            return DynamicClock.getClock(context, iconDpi)
        }

        // Google Calendar.
        if (key.componentName.packageName == DynamicCalendar.CALENDAR) {
            return DynamicCalendar.load(context, key.componentName, iconDpi)
        }

        return null
    }
}
