package amirz.shade.icons;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;

import com.android.launcher3.icons.AdaptiveIconCompat;
import com.android.launcher3.util.ComponentKey;

import amirz.shade.hidden.HiddenAppsDatabase;
import amirz.shade.icons.calendar.DynamicCalendar;

import static com.android.launcher3.icons.BaseIconFactory.CONFIG_HINT_NO_WRAP;

@SuppressWarnings("unused")
public class ThirdPartyIconProvider extends RoundIconProvider {
    private final Context mContext;

    public ThirdPartyIconProvider(Context context) {
        super(context);
        mContext = context;
    }

    @Override
    public String getSystemStateForPackage(String systemState, String packageName) {
        String state = super.getSystemStateForPackage(systemState, packageName);
        if (DynamicCalendar.CALENDAR.equals(packageName)) {
            // Invalidate the cached calendar icon when the day changes.
            return state + "," + DynamicCalendar.getDayOfMonth();
        }
        return state;
    }

    @SuppressLint("WrongConstant")
    @Override
    public Drawable getIcon(LauncherActivityInfo launcherActivityInfo, int iconDpi, boolean flattenDrawable) {
        ComponentKey key = new ComponentKey(
                launcherActivityInfo.getComponentName(), launcherActivityInfo.getUser());

        Drawable icon = ThirdPartyIconUtils.getByKey(mContext, key, iconDpi);
        if (icon == null) {
            icon = super.getIcon(launcherActivityInfo, iconDpi, flattenDrawable);
        } else {
            icon.setChangingConfigurations(
                    icon.getChangingConfigurations() | CONFIG_HINT_NO_WRAP);
        }
        return icon instanceof AdaptiveIconDrawable
                    ? AdaptiveIconCompat.wrap((AdaptiveIconDrawable) icon)
                    : icon;
    }
}
