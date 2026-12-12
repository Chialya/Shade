package com.android.launcher3.model

import android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER
import android.content.Context
import android.os.Process
import android.os.UserHandle
import android.util.Log
import com.android.launcher3.AppFilter
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherAppWidgetProviderInfo
import com.android.launcher3.Utilities
import com.android.launcher3.compat.AlphabeticIndexCompat
import com.android.launcher3.compat.AppWidgetManagerCompat
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.icons.ComponentWithLabel
import com.android.launcher3.util.MultiHashMap
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.util.Preconditions
import com.android.launcher3.widget.WidgetItemComparator
import com.android.launcher3.widget.WidgetListRowEntry
import kotlin.math.min

/**
 * Widgets data model that is used by the adapters of the widget views and controllers.
 *
 * The widgets and shortcuts are organized using package name as its index.
 */
class WidgetsModel {

    /* Map of widgets and shortcuts that are tracked per package. */
    private val mWidgetsList = MultiHashMap<PackageItemInfo, WidgetItem>()

    private var mAppFilter: AppFilter? = null

    /**
     * Returns a list of [WidgetListRowEntry]. All [WidgetItem] in a single row
     * are sorted (based on label and user), but the overall list of [WidgetListRowEntry]s
     * is not sorted. This list is sorted at the UI when using
     * [com.android.launcher3.widget.WidgetsDiffReporter]
     *
     * @see com.android.launcher3.widget.WidgetsListAdapter.setWidgets
     */
    @Synchronized
    fun getWidgetsList(context: Context): ArrayList<WidgetListRowEntry> {
        val result = ArrayList<WidgetListRowEntry>()
        val indexer = AlphabeticIndexCompat(context)

        val widgetComparator = WidgetItemComparator()
        for ((key, value) in mWidgetsList) {
            val row = WidgetListRowEntry(key, value)
            row.titleSectionName = if (row.pkgItem.title == null) "" else
                    indexer.computeSectionName(row.pkgItem.title)
            row.widgets.sortWith(widgetComparator)
            result.add(row)
        }
        return result
    }

    /**
     * @param packageUser If null, all widgets and shortcuts are updated and returned, otherwise
     *                    only widgets and shortcuts associated with the package/user are.
     */
    fun update(app: LauncherAppState, packageUser: PackageUserKey?): List<ComponentWithLabel> {
        Preconditions.assertWorkerThread()

        val context = app.context
        val widgetsAndShortcuts = ArrayList<WidgetItem>()
        val updatedItems = ArrayList<ComponentWithLabel>()
        try {
            val idp = app.invariantDeviceProfile
            val pm = app.context.packageManager

            // Widgets
            val widgetManager = AppWidgetManagerCompat.getInstance(context)
            for (widgetInfo in widgetManager.getAllProviders(packageUser)) {
                val launcherWidgetInfo =
                        LauncherAppWidgetProviderInfo.fromProviderInfo(context, widgetInfo)

                widgetsAndShortcuts.add(WidgetItem(
                        launcherWidgetInfo, idp, app.iconCache))
                updatedItems.add(launcherWidgetInfo)
            }

            // Shortcuts
            for (info in LauncherAppsCompat.getInstance(context)
                    .getCustomShortcutActivityList(packageUser)) {
                widgetsAndShortcuts.add(WidgetItem(info, app.iconCache, pm))
                updatedItems.add(info)
            }
            setWidgetsAndShortcuts(widgetsAndShortcuts, app, packageUser)
        } catch (e: Exception) {
            if (!BaseFlags.IS_DOGFOOD_BUILD && Utilities.isBinderSizeError(e)) {
                // the returned value may be incomplete and will not be refreshed until the next
                // time Launcher starts.
                // TODO: after figuring out a repro step, introduce a dirty bit to check when
                // onResume is called to refresh the widget provider list.
            } else {
                throw e
            }
        }

        app.widgetCache.removeObsoletePreviews(widgetsAndShortcuts, packageUser)
        return updatedItems
    }

    @Synchronized
    private fun setWidgetsAndShortcuts(
        rawWidgetsShortcuts: ArrayList<WidgetItem>,
        app: LauncherAppState, packageUser: PackageUserKey?
    ) {
        if (DEBUG) {
            Log.d(TAG, "addWidgetsAndShortcuts, widgetsShortcuts#=" + rawWidgetsShortcuts.size)
        }

        // Temporary list for PackageItemInfos to avoid having to go through
        // mPackageItemInfos to locate the key to be used for mWidgetsList
        val tmpPackageItemInfos = HashMap<String, PackageItemInfo>()

        // clear the lists.
        if (packageUser == null) {
            mWidgetsList.clear()
        } else {
            // Only clear the widgets for the given package/user.
            val packageItem = mWidgetsList.keys.firstOrNull {
                it.packageName == packageUser.mPackageName
            }
            if (packageItem != null) {
                // We want to preserve the user that was on the packageItem previously,
                // so add it to tmpPackageItemInfos here to avoid creating a new entry.
                tmpPackageItemInfos[packageItem.packageName] = packageItem

                val widgetItemIterator = mWidgetsList[packageItem]!!.iterator()
                while (widgetItemIterator.hasNext()) {
                    val nextWidget = widgetItemIterator.next()
                    if (nextWidget.componentName.packageName == packageUser.mPackageName &&
                            nextWidget.user == packageUser.mUser) {
                        widgetItemIterator.remove()
                    }
                }
            }
        }

        val idp = app.invariantDeviceProfile
        val myUser = Process.myUserHandle()

        // add and update.
        for (item in rawWidgetsShortcuts) {
            val widgetInfo = item.widgetInfo
            if (widgetInfo != null) {
                if ((widgetInfo.widgetFeatures and WIDGET_FEATURE_HIDE_FROM_PICKER) != 0) {
                    // Widget is hidden from picker
                    continue
                }

                // Ensure that all widgets we show can be added on a workspace of this size
                val minSpanX = min(widgetInfo.spanX, widgetInfo.minSpanX)
                val minSpanY = min(widgetInfo.spanY, widgetInfo.minSpanY)
                if (minSpanX > idp.numColumns || minSpanY > idp.numRows) {
                    if (DEBUG) {
                        Log.d(TAG, String.format(
                                "Widget %s : (%d X %d) can't fit on this device",
                                item.componentName, minSpanX, minSpanY))
                    }
                    continue
                }
            }

            val appFilter = mAppFilter ?: AppFilter.newInstance(app.context).also {
                mAppFilter = it
            }
            if (!appFilter.shouldShowApp(item.componentName, item.user)) {
                if (DEBUG) {
                    Log.d(TAG, String.format("%s is filtered and not added to the widget tray.",
                            item.componentName))
                }
                continue
            }

            val packageName = item.componentName.packageName
            var pInfo = tmpPackageItemInfos[packageName]
            if (pInfo == null) {
                pInfo = PackageItemInfo(packageName)
                pInfo.user = item.user
                tmpPackageItemInfos[packageName] = pInfo
            } else if (myUser != pInfo.user) {
                // Keep updating the user, until we get the primary user.
                pInfo.user = item.user
            }
            mWidgetsList.addToList(pInfo, item)
        }

        // Update each package entry
        val iconCache = app.iconCache
        for (p in tmpPackageItemInfos.values) {
            iconCache.getTitleAndIconForApp(p, true /* userLowResIcon */)
        }
    }

    fun onPackageIconsUpdated(packageNames: Set<String>, user: UserHandle, app: LauncherAppState) {
        for ((key, items) in mWidgetsList) {
            if (packageNames.contains(key.packageName)) {
                for (i in items.indices) {
                    val item = items[i]
                    if (item.user == user) {
                        if (item.activityInfo != null) {
                            items[i] = WidgetItem(item.activityInfo, app.iconCache,
                                    app.context.packageManager)
                        } else {
                            items[i] = WidgetItem(item.widgetInfo!!,
                                    app.invariantDeviceProfile, app.iconCache)
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "WidgetsModel"
        private const val DEBUG = false
    }
}
