package com.android.systemui.plugins

import android.view.View
import android.view.ViewGroup
import com.android.systemui.plugins.annotations.ProvidesInterface

/**
 * Implement this plugin interface to add a sub-view in the Hotseat.
 */
@ProvidesInterface(action = HotseatPlugin.ACTION, version = HotseatPlugin.VERSION)
interface HotseatPlugin : Plugin {

    /**
     * Creates a plugin view which will be added to the Hotseat.
     */
    fun createView(parent: ViewGroup): View

    companion object {
        const val ACTION = "com.android.systemui.action.PLUGIN_HOTSEAT"
        const val VERSION = 1
    }
}
