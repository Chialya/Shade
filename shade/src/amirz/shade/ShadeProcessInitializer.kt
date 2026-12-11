package amirz.shade

import android.content.Context
import com.android.launcher3.MainProcessInitializer
import com.android.launcher3.Utilities
import com.android.launcher3.config.FeatureFlags
import amirz.shade.customization.IconShapeOverride
import com.android.searchlauncher.SmartspaceQsbWidget.Companion.KEY_SMARTSPACE

@Suppress("unused")
class ShadeProcessInitializer(context: Context) : MainProcessInitializer() {
    init {
        FeatureFlags.QSB_ON_FIRST_SCREEN =
            Utilities.getPrefs(context).getBoolean(KEY_SMARTSPACE, true)
        IconShapeOverride.apply(context)
    }
}
