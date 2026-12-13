package com.android.launcher3

/**
 * Central list of files the Launcher writes to the application data directory.
 *
 * To add a new Launcher file, create a String constant referring to the filename, and add it to
 * ALL_FILES, as shown below.
 */
object LauncherFiles {

    private const val XML = ".xml"

    const val LAUNCHER_DB = "launcher.db"
    const val SHARED_PREFERENCES_KEY = "com.android.launcher3.prefs"
    const val MANAGED_USER_PREFERENCES_KEY = "com.android.launcher3.managedusers.prefs"
    // This preference file is not backed up to cloud.
    const val DEVICE_PREFERENCES_KEY = "com.android.launcher3.device.prefs"

    const val WIDGET_PREVIEWS_DB = "widgetpreviews.db"
    const val APP_ICONS_DB = "app_icons.db"

    @JvmField
    val ALL_FILES: List<String> = listOf(
        LAUNCHER_DB,
        SHARED_PREFERENCES_KEY + XML,
        WIDGET_PREVIEWS_DB,
        MANAGED_USER_PREFERENCES_KEY + XML,
        DEVICE_PREFERENCES_KEY + XML,
        APP_ICONS_DB
    )
}
