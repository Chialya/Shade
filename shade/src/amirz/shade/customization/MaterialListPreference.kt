package amirz.shade.customization

import android.content.Context
import android.util.AttributeSet
import androidx.preference.ListPreference
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Auswahlliste mit Material-3-Fenster statt des alten Standarddialogs. */
class MaterialListPreference(context: Context, attrs: AttributeSet?) : ListPreference(context, attrs) {
    override fun onClick() {
        val entries = entries ?: return
        val values = entryValues ?: return
        MaterialAlertDialogBuilder(context)
            .setTitle(dialogTitle ?: title)
            .setSingleChoiceItems(entries, findIndexOfValue(value)) { dialog, which ->
                val newValue = values[which].toString()
                if (callChangeListener(newValue)) value = newValue
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
