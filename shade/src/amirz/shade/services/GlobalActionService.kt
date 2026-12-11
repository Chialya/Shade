package amirz.shade.services

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Accessibility service for home screen gestures: double tap to sleep, opening recents and
 * pulling down the notification shade (official replacement for the hidden StatusBarManager API).
 * Runs in the launcher process, so the launcher calls it directly.
 */
class GlobalActionService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        sInstance = this
    }

    override fun onDestroy() {
        if (sInstance === this) {
            sInstance = null
        }
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    companion object {
        private var sInstance: GlobalActionService? = null

        @JvmStatic
        fun isRunning(): Boolean = sInstance != null

        /** Turns the screen off. Returns false if the service is not enabled. */
        @JvmStatic
        fun lockScreen(): Boolean =
            sInstance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true

        /** Opens recent apps. Returns false if the service is not enabled. */
        @JvmStatic
        fun openRecents(): Boolean =
            sInstance?.performGlobalAction(GLOBAL_ACTION_RECENTS) == true

        /** Opens the notification shade. Returns false if the service is not enabled. */
        @JvmStatic
        fun openNotifications(): Boolean =
            sInstance?.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) == true
    }
}
