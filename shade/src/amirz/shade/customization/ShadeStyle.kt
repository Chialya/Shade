package amirz.shade.customization

import android.app.Activity
import com.android.launcher3.R

object ShadeStyle {
    /** Applies Shade's base attributes; the accent follows the Android system colours. */
    @JvmStatic
    fun override(activity: Activity) {
        activity.theme.applyStyle(R.style.ShadeOverride, true)
    }

    @JvmStatic
    fun overrideShape(activity: Activity) {
        val curveTheme = IconShapeOverride.curveTheme(activity)
        activity.theme.applyStyle(curveTheme, true)
    }
}
