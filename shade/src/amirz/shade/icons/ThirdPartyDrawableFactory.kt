package amirz.shade.icons

import android.content.Context
import com.android.launcher3.FastBitmapDrawable
import com.android.launcher3.ItemInfoWithIcon
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.graphics.DrawableFactory
import com.android.launcher3.util.ComponentKey
import amirz.shade.hidden.HiddenAppsDatabase
import amirz.shade.icons.calendar.DateChangeReceiver
import amirz.shade.icons.calendar.DynamicCalendar
import amirz.shade.icons.clock.DynamicClock

@Suppress("unused")
class ThirdPartyDrawableFactory(context: Context) : DrawableFactory() {
    private val mDynamicClockDrawer = DynamicClock(context)
    private val mCalendars = DateChangeReceiver(context)

    override fun newIcon(context: Context, info: ItemInfoWithIcon?): FastBitmapDrawable {
        val component = info?.targetComponent
        if (info != null && component != null && info.itemType == ITEM_TYPE_APPLICATION) {
            val key = ComponentKey(component, info.user)
            mCalendars.setIsDynamic(key, component.packageName == DynamicCalendar.CALENDAR)

            if (!HiddenAppsDatabase.isHidden(context, key.componentName, key.user)) {
                if (component == DynamicClock.DESK_CLOCK) {
                    return mDynamicClockDrawer.drawIcon(info)
                }
            }
        }
        return super.newIcon(context, info)
    }
}
