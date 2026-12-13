/*
 * Copyright (C) 2009 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.launcher3

import android.appwidget.AppWidgetHostView
import android.content.ComponentName
import android.content.Intent
import android.os.Process
import com.android.launcher3.model.PackageItemInfo
import com.android.launcher3.util.ContentWriter

/**
 * Represents a widget (either instantiated or about to be) in the Launcher.
 */
open class LauncherAppWidgetInfo : ItemInfo {

    /**
     * Identifier for this widget when talking with
     * [android.appwidget.AppWidgetManager] for updates.
     */
    @JvmField var appWidgetId = NO_ID

    @JvmField var providerName: ComponentName? = null

    /**
     * Indicates the restore status of the widget.
     */
    @JvmField var restoreStatus = 0

    /**
     * Indicates the installation progress of the widget provider
     */
    @JvmField var installProgress = -1

    /**
     * Optional extras sent during widget bind. See [FLAG_DIRECT_CONFIG].
     */
    @JvmField var bindOptions: Intent? = null

    /**
     * Widget options
     */
    @JvmField var options = 0

    /**
     * Nonnull for pending widgets. We use this to get the icon and title for the widget.
     */
    @JvmField var pendingItemInfo: PackageItemInfo? = null

    private var mHasNotifiedInitialWidgetSizeChanged = false

    constructor(appWidgetId: Int, providerName: ComponentName?) {
        this.appWidgetId = appWidgetId
        this.providerName = providerName

        itemType = if (isCustomWidget) {
            LauncherSettings.Favorites.ITEM_TYPE_CUSTOM_APPWIDGET
        } else {
            LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET
        }

        // Since the widget isn't instantiated yet, we don't know these values. Set them to -1
        // to indicate that they should be calculated based on the layout and minWidth/minHeight
        spanX = -1
        spanY = -1
        // We only support app widgets on current user.
        user = Process.myUserHandle()
        restoreStatus = RESTORE_COMPLETED
    }

    /** Used for testing  */
    constructor() {
        itemType = LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET
    }

    val isCustomWidget: Boolean
        get() = appWidgetId <= CUSTOM_WIDGET_ID

    override fun onAddToDatabase(writer: ContentWriter) {
        super.onAddToDatabase(writer)
        writer.put(LauncherSettings.Favorites.APPWIDGET_ID, appWidgetId)
            .put(LauncherSettings.Favorites.APPWIDGET_PROVIDER, providerName!!.flattenToString())
            .put(LauncherSettings.Favorites.RESTORED, restoreStatus)
            .put(LauncherSettings.Favorites.OPTIONS, options)
            .put(LauncherSettings.Favorites.INTENT, bindOptions)
    }

    /**
     * When we bind the widget, we should notify the widget that the size has changed if we have not
     * done so already (only really for default workspace widgets).
     */
    fun onBindAppWidget(launcher: Launcher, hostView: AppWidgetHostView) {
        if (!mHasNotifiedInitialWidgetSizeChanged) {
            AppWidgetResizeFrame.updateWidgetSizeRanges(hostView, launcher, spanX, spanY)
            mHasNotifiedInitialWidgetSizeChanged = true
        }
    }

    override fun dumpProperties(): String {
        return super.dumpProperties() + " appWidgetId=" + appWidgetId
    }

    val isWidgetIdAllocated: Boolean
        get() = (restoreStatus and FLAG_ID_NOT_VALID) == 0 ||
                (restoreStatus and FLAG_ID_ALLOCATED) == FLAG_ID_ALLOCATED

    fun hasRestoreFlag(flag: Int): Boolean {
        return (restoreStatus and flag) == flag
    }

    /**
     * returns if widget options include an option or not
     * @param option
     * @return
     */
    fun hasOptionFlag(option: Int): Boolean {
        return (options and option) != 0
    }

    companion object {
        const val OPTION_SEARCH_WIDGET = 1

        const val RESTORE_COMPLETED = 0

        /**
         * This is set during the package backup creation.
         */
        const val FLAG_ID_NOT_VALID = 1

        /**
         * Indicates that the provider is not available yet.
         */
        const val FLAG_PROVIDER_NOT_READY = 2

        /**
         * Indicates that the widget UI is not yet ready, and user needs to set it up again.
         */
        const val FLAG_UI_NOT_READY = 4

        /**
         * Indicates that the widget restore has started.
         */
        const val FLAG_RESTORE_STARTED = 8

        /**
         * Indicates that the widget has been allocated an Id. The id is still not valid, as it has
         * not been bound yet.
         */
        const val FLAG_ID_ALLOCATED = 16

        /**
         * Indicates that the widget does not need to show config activity, even if it has a
         * configuration screen. It can also optionally have some extras which are sent during bind.
         */
        const val FLAG_DIRECT_CONFIG = 32

        /**
         * Indicates that the widget hasn't been instantiated yet.
         */
        const val NO_ID = -1

        /**
         * Indicates that this is a locally defined widget and hence has no system allocated id.
         */
        const val CUSTOM_WIDGET_ID = -100
    }
}
