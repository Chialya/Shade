package amirz.shade.customization

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.preference.ListPreference
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Farbauswahl als Palette (Farbfelder mit Name und Hex-Wert) statt einfacher Textliste. */
object DotColorDialog {

    fun show(context: Context, pref: ListPreference) {
        val values = pref.entryValues
        val names = pref.entries
        val current = pref.value ?: DotColorPref.AUTO

        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val primary = MaterialColors.getColor(
            context, androidx.appcompat.R.attr.colorPrimary, Color.DKGRAY)
        val onSurface = MaterialColors.getColor(
            context, com.google.android.material.R.attr.colorOnSurface, Color.BLACK)
        val onSurfaceVariant = MaterialColors.getColor(
            context, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.DKGRAY)
        val outline = MaterialColors.getColor(
            context, com.google.android.material.R.attr.colorOutlineVariant, Color.LTGRAY)
        val tileBg = MaterialColors.getColor(
            context, com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.LTGRAY)

        lateinit var dialog: androidx.appcompat.app.AlertDialog
        val choose = { value: String ->
            pref.value = value
            dialog.dismiss()
        }

        fun box(fill: Int, selected: Boolean, outlined: Boolean) = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(fill)
            if (selected) setStroke(dp(3), primary)
            else if (outlined) setStroke(dp(1), outline)
        }

        fun label(text: CharSequence, sp: Float, color: Int, bold: Boolean) = TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }

        // „Automatisch“: breite Kachel oben.
        val autoTile = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = box(tileBg, current == DotColorPref.AUTO, false)
            addView(label(names[0], 15f, onSurface, true))
            addView(label(context.getString(com.android.launcher3.R.string.dot_color_auto_desc),
                12f, onSurfaceVariant, false))
            setOnClickListener { choose(DotColorPref.AUTO) }
        }
        root.addView(autoTile, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(14)
        })

        val grid = GridLayout(context).apply { columnCount = 3 }
        for (i in 1 until values.size) {
            val value = values[i].toString()
            val color = Color.parseColor("#$value")
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(4), dp(4), dp(10))
                val swatch = View(context).apply {
                    background = box(color, current == value, true)
                }
                addView(swatch, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(64)))
                addView(label(names[i], 14f, onSurface, true).apply {
                    gravity = Gravity.START
                    setPadding(dp(2), dp(6), 0, 0)
                })
                addView(label("#" + value.uppercase(), 12f, onSurfaceVariant, false).apply {
                    setPadding(dp(2), 0, 0, 0)
                })
                setOnClickListener { choose(value) }
            }
            grid.addView(cell, GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply { width = 0 })
        }
        root.addView(grid)

        dialog = MaterialAlertDialogBuilder(context)
            .setTitle(pref.title)
            .setView(ScrollView(context).apply { addView(root) })
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
