package amirz.shade.customization

import android.content.Context
import com.android.launcher3.Utilities

/** Einzelne Startbildschirm-Gesten ein-/ausschalten (Standard: alle an). */
object GesturePrefs {
    const val DOUBLE_TAP = "pref_gesture_double_tap"
    const val SWIPE_DOWN = "pref_gesture_swipe_down"
    const val SWIPE_HOLD = "pref_gesture_swipe_hold"

    fun isOn(context: Context, key: String): Boolean =
        Utilities.getPrefs(context).getBoolean(key, true)

    fun set(context: Context, key: String, on: Boolean) {
        Utilities.getPrefs(context).edit().putBoolean(key, on).apply()
    }
}
