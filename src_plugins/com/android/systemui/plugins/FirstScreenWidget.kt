package com.android.systemui.plugins

import android.view.ViewGroup
import com.android.systemui.plugins.annotations.ProvidesInterface

/**
 * Implement this interface to wrap the widget on the first home screen, e.g. to add new content.
 */
@ProvidesInterface(action = FirstScreenWidget.ACTION, version = FirstScreenWidget.VERSION)
interface FirstScreenWidget : Plugin {

    fun onWidgetUpdated(widgetView: ViewGroup)

    companion object {
        const val ACTION = "com.android.systemui.action.PLUGIN_FIRST_SCREEN_WIDGET"
        const val VERSION = 1
    }
}
