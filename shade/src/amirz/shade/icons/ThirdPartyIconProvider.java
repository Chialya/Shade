package amirz.shade.icons;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;

import com.android.launcher3.IconProvider;
import com.android.launcher3.icons.AdaptiveIconCompat;
import com.android.launcher3.util.ComponentKey;

import amirz.shade.hidden.HiddenAppsDatabase;

import static com.android.launcher3.icons.BaseIconFactory.CONFIG_HINT_NO_WRAP;

@SuppressWarnings("unused")
public class ThirdPartyIconProvider extends IconProvider {
    private final Context mContext;

    // Changing this marker invalidates cached icons once (switch to original app icons).
    private static final String ICON_STATE_MARKER = ",original-icons";

    public ThirdPartyIconProvider(Context context) {
        mContext = context;
    }

    @Override
    public String getSystemStateForPackage(String systemState, String packageName) {
        return super.getSystemStateForPackage(systemState, packageName) + ICON_STATE_MARKER;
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
