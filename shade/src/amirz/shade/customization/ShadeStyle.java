package amirz.shade.customization;

import android.app.Activity;

import com.android.launcher3.R;

public class ShadeStyle {
    /** Applies Shade's base attributes; the accent follows the Android system colours. */
    public static void override(Activity activity) {
        activity.getTheme().applyStyle(R.style.ShadeOverride, true);
    }

    public static void overrideShape(Activity activity) {
        int curveTheme = IconShapeOverride.curveTheme(activity);
        activity.getTheme().applyStyle(curveTheme, true);
    }
}
