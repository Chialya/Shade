package amirz.shade.util

import android.content.Context
import com.android.launcher3.util.VibratorWrapper
import com.android.launcher3.util.VibratorWrapper.Companion.OVERVIEW_HAPTIC

object HapticFeedback {
    @JvmStatic
    fun vibrate(context: Context) {
        VibratorWrapper.INSTANCE.get(context).vibrate(OVERVIEW_HAPTIC)
    }
}
