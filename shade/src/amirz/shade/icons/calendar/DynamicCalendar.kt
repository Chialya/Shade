package amirz.shade.icons.calendar

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.os.Bundle
import java.util.Calendar

object DynamicCalendar {
    const val CALENDAR = "com.google.android.calendar"

    @JvmStatic
    fun load(context: Context, component: ComponentName, iconDpi: Int): Drawable? {
        try {
            val pm = context.packageManager
            val metaData = pm.getActivityInfo(component,
                PackageManager.GET_META_DATA or PackageManager.MATCH_UNINSTALLED_PACKAGES).metaData
            val resourcesForApplication = pm.getResourcesForApplication(CALENDAR)
            val dayResId = getDayResId(metaData, resourcesForApplication)
            if (dayResId != 0) {
                return resourcesForApplication.getDrawableForDensity(dayResId, iconDpi, null)
            }
        } catch (ignored: PackageManager.NameNotFoundException) {
        }
        return null
    }

    @JvmStatic
    fun getDayResId(bundle: Bundle?, resources: Resources): Int {
        if (bundle != null) {
            val dateArrayId = bundle.getInt("$CALENDAR.dynamic_icons_nexus_round", 0)
            if (dateArrayId != 0) {
                try {
                    val dateIds = resources.obtainTypedArray(dateArrayId)
                    val dateId = dateIds.getResourceId(getDayOfMonth(), 0)
                    dateIds.recycle()
                    return dateId
                } catch (ex: Resources.NotFoundException) {
                }
            }
        }
        return 0
    }

    @JvmStatic
    fun getDayOfMonth(): Int = Calendar.getInstance().get(Calendar.DAY_OF_MONTH) - 1
}
