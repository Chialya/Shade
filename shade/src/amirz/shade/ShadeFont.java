package amirz.shade;

import android.content.Context;
import android.text.TextUtils;

import com.android.launcher3.R;
import com.android.launcher3.Utilities;

/**
 * Applies the font selected in the Shade settings through a theme overlay. The font files are
 * regular font resources (res/font); layouts reference ?attr/shadeFontRegular and
 * ?attr/shadeFontMedium, TextViews without own font use the theme's android:fontFamily.
 */
public class ShadeFont {
    public static final String KEY_FONT = "pref_font";
    public static final String DEFAULT_FONT = "google_sans";

    public static void override(Context context) {
        int style = TextUtils.isEmpty(getFont(context))
                ? R.style.ShadeFont
                : R.style.ShadeFont_GoogleSans;
        context.getTheme().applyStyle(style, true);
    }

    public static String getFont(Context context) {
        return Utilities.getPrefs(context).getString(KEY_FONT, DEFAULT_FONT);
    }
}
