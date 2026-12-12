package amirz.shade.icons

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import com.android.launcher3.icons.AdaptiveIconCompat
import com.android.launcher3.icons.BaseIconFactory.Companion.CONFIG_HINT_NO_WRAP
import com.android.launcher3.util.ComponentKey
import amirz.shade.icons.calendar.DynamicCalendar

@Suppress("unused")
class ThirdPartyIconProvider(private val mContext: Context) : RoundIconProvider(mContext) {

    override fun getSystemStateForPackage(systemState: String?, packageName: String?): String? {
        val state = super.getSystemStateForPackage(systemState, packageName)
        if (DynamicCalendar.CALENDAR == packageName) {
            // Invalidate the cached calendar icon when the day changes.
            return state + "," + DynamicCalendar.getDayOfMonth()
        }
        return state
    }

    @SuppressLint("WrongConstant")
    override fun getIcon(
        launcherActivityInfo: LauncherActivityInfo,
        iconDpi: Int,
        flattenDrawable: Boolean
    ): Drawable? {
        val key = ComponentKey(launcherActivityInfo.componentName, launcherActivityInfo.user)
        var icon = ThirdPartyIconUtils.getByKey(mContext, key, iconDpi)
        if (icon == null) {
            icon = super.getIcon(launcherActivityInfo, iconDpi, flattenDrawable)
        } else {
            icon.changingConfigurations = icon.changingConfigurations or CONFIG_HINT_NO_WRAP
        }
        return if (icon is AdaptiveIconDrawable) AdaptiveIconCompat.wrap(icon) else icon
    }
}
