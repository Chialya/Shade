package com.android.launcher3

import android.content.pm.LauncherActivityInfo
import android.graphics.drawable.Drawable
import com.android.launcher3.util.MainThreadInitializedObject
import com.android.launcher3.util.MainThreadInitializedObject.Companion.forOverride
import com.android.launcher3.util.ResourceBasedOverride

open class IconProvider : ResourceBasedOverride {

    open fun getSystemStateForPackage(systemState: String?, packageName: String?): String? {
        return systemState
    }

    /**
     * @param flattenDrawable true if the caller does not care about the specification of the
     *                        original icon as long as the flattened version looks the same.
     */
    open fun getIcon(info: LauncherActivityInfo, iconDpi: Int, flattenDrawable: Boolean): Drawable? {
        return info.getIcon(iconDpi)
    }

    companion object {
        @JvmField
        var INSTANCE: MainThreadInitializedObject<IconProvider> =
            forOverride(IconProvider::class.java, R.string.icon_provider_class)
    }
}
