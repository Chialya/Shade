package amirz.shade.customization

import android.content.Context
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import com.android.launcher3.Utilities

/** Farbe der Benachrichtigungspunkte: "auto" (aus dem Icon abgeleitet) oder feste Farbe als Hex. */
object DotColorPref {
    const val KEY = "pref_dot_color"
    const val AUTO = "auto"

    /** Feste Farbe oder null bei „Automatisch“. */
    fun override(context: Context): Int? {
        val v = Utilities.getPrefs(context).getString(KEY, AUTO) ?: AUTO
        if (v == AUTO) return null
        return try {
            Color.parseColor("#$v")
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    /** Zeichnet alle Ansichten neu, damit zwischengespeicherte Punkte die neue Farbe zeigen. */
    fun invalidateTree(view: View) {
        view.invalidate()
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) invalidateTree(view.getChildAt(i))
        }
    }
}
