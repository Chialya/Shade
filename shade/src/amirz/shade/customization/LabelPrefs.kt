package amirz.shade.customization

import android.content.Context
import com.android.launcher3.Utilities

/** Anzeige der App-Namen: zweizeilig in der Schublade, ausblendbar auf dem Startbildschirm. */
object LabelPrefs {
    const val KEY_DRAWER_TWO_LINES = "pref_drawer_two_lines"
    const val KEY_HOME_LABELS = "pref_home_labels"

    fun drawerTwoLines(context: Context): Boolean =
        Utilities.getPrefs(context).getBoolean(KEY_DRAWER_TWO_LINES, false)

    fun homeLabels(context: Context): Boolean =
        Utilities.getPrefs(context).getBoolean(KEY_HOME_LABELS, true)
}
