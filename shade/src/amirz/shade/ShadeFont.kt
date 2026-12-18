package amirz.shade

import android.content.Context
import com.android.launcher3.R
import com.android.launcher3.Utilities

/**
 * Applies the font selected in the Shade settings through a theme overlay. The font files are
 * regular font resources (res/font); TextViews without their own fontFamily use the theme's
 * android:fontFamily, medium text uses android:textFontWeight="500".
 */
object ShadeFont {
    const val KEY_FONT = "pref_font"
    const val DEFAULT_FONT = "google_sans"

    @JvmStatic
    fun override(context: Context) {
        when (getFont(context)) {
            "google_sans" -> context.theme.applyStyle(R.style.ShadeFontGoogleSans, true)
            "poppins" -> context.theme.applyStyle(R.style.ShadeFontPoppins, true)
        }
    }

    @JvmStatic
    fun getFont(context: Context): String? =
        Utilities.getPrefs(context).getString(KEY_FONT, DEFAULT_FONT)
}
