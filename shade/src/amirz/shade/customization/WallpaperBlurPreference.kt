package amirz.shade.customization

import android.content.Context
import android.util.AttributeSet
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.android.launcher3.R
import com.google.android.material.slider.Slider

/** Regler 0–100 % in 10er-Schritten. Meldet den neuen Wert erst nach dem Loslassen. */
class WallpaperBlurPreference(context: Context, attrs: AttributeSet?) : Preference(context, attrs) {

    init {
        layoutResource = R.layout.preference_wallpaper_blur
    }

    val value: Int get() = getPersistedInt(0)

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val slider = holder.findViewById(R.id.blur_slider) as Slider
        slider.clearOnSliderTouchListeners()
        slider.value = value.toFloat()
        slider.isEnabled = isEnabled
        slider.setLabelFormatter { "${it.toInt()} %" }
        slider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}

            override fun onStopTrackingTouch(slider: Slider) {
                val v = slider.value.toInt()
                if (callChangeListener(v)) persistInt(v)
            }
        })
    }
}
