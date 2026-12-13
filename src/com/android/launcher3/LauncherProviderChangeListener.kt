package com.android.launcher3

/**
 * This class is a listener for [LauncherProvider] changes. It gets notified in the
 * sendNotify method. This listener is needed because by default the Launcher suppresses
 * standard data change callbacks.
 */
interface LauncherProviderChangeListener {

    fun onLauncherProviderChanged()

    fun onAppWidgetHostReset()
}
