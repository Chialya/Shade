package amirz.shade.customization

import android.content.Context
import android.util.AttributeSet
import androidx.preference.ListPreference

/** Auswahlliste, die statt des Standarddialogs die Farbpalette zeigt. */
class DotColorPreference(context: Context, attrs: AttributeSet?) : ListPreference(context, attrs) {
    override fun onClick() {
        DotColorDialog.show(context, this)
    }
}
