package amirz.shade.services;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

/**
 * Accessibility service for double tap to sleep and opening recents.
 * Runs in the launcher process, so the launcher calls it directly.
 */
public class GlobalActionService extends AccessibilityService {
    private static GlobalActionService sInstance;

    public static boolean isRunning() {
        return sInstance != null;
    }

    /** Turns the screen off. Returns false if the service is not enabled. */
    public static boolean lockScreen() {
        return sInstance != null
                && sInstance.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
    }

    /** Opens recent apps. Returns false if the service is not enabled. */
    public static boolean openRecents() {
        return sInstance != null
                && sInstance.performGlobalAction(GLOBAL_ACTION_RECENTS);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        sInstance = this;
    }

    @Override
    public void onDestroy() {
        if (sInstance == this) {
            sInstance = null;
        }
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }
}
