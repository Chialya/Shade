package amirz.shade.util;

import android.annotation.TargetApi;
import android.content.Context;

import com.android.launcher3.util.VibratorWrapper;

import static com.android.launcher3.util.VibratorWrapper.OVERVIEW_HAPTIC;

@TargetApi(27)
public class HapticFeedback {
    public static void vibrate(Context context) {
        VibratorWrapper.INSTANCE.get(context).vibrate(OVERVIEW_HAPTIC);
    }
}
