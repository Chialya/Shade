package com.android.launcher3

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Point
import android.os.Parcel
import android.os.UserHandle
import com.android.launcher3.icons.ComponentWithLabel

/**
 * This class is a thin wrapper around the framework AppWidgetProviderInfo class. This class affords
 * a common object for describing both framework provided AppWidgets as well as custom widgets
 * (who's implementation is owned by the launcher). This object represents a widget type / class,
 * as opposed to a widget instance, and so should not be confused with [LauncherAppWidgetInfo]
 */
open class LauncherAppWidgetProviderInfo : AppWidgetProviderInfo, ComponentWithLabel {

    @JvmField var spanX = 0
    @JvmField var spanY = 0
    @JvmField var minSpanX = 0
    @JvmField var minSpanY = 0

    protected constructor() : super()

    protected constructor(`in`: Parcel) : super(`in`)

    fun initSpans(context: Context) {
        val idp = LauncherAppState.getIDP(context)

        val landCellSize = idp.landscapeProfile!!.cellSize
        val portCellSize = idp.portraitProfile!!.cellSize

        // Always assume we're working with the smallest span to make sure we
        // reserve enough space in both orientations.
        val smallestCellWidth = Math.min(landCellSize.x, portCellSize.x).toFloat()
        val smallestCellHeight = Math.min(landCellSize.y, portCellSize.y).toFloat()

        // We want to account for the extra amount of padding that we are adding to the widget
        // to ensure that it gets the full amount of space that it has requested.
        @Suppress("DEPRECATION")
        val widgetPadding = AppWidgetHostView.getDefaultPaddingForWidget(
            context, provider, null
        )
        spanX = Math.max(1, Math.ceil(
            ((minWidth + widgetPadding.left + widgetPadding.right) / smallestCellWidth).toDouble()
        ).toInt())
        spanY = Math.max(1, Math.ceil(
            ((minHeight + widgetPadding.top + widgetPadding.bottom) / smallestCellHeight).toDouble()
        ).toInt())

        minSpanX = Math.max(1, Math.ceil(
            ((minResizeWidth + widgetPadding.left + widgetPadding.right) /
                    smallestCellWidth).toDouble()
        ).toInt())
        minSpanY = Math.max(1, Math.ceil(
            ((minResizeHeight + widgetPadding.top + widgetPadding.bottom) /
                    smallestCellHeight).toDouble()
        ).toInt())
    }

    override fun getLabel(pm: PackageManager): String {
        return super.loadLabel(pm)
    }

    val minSpans: Point
        get() = Point(
            if ((resizeMode and RESIZE_HORIZONTAL) != 0) minSpanX else -1,
            if ((resizeMode and RESIZE_VERTICAL) != 0) minSpanY else -1
        )

    val isCustomWidget: Boolean
        get() = provider.className.startsWith(CLS_CUSTOM_WIDGET_PREFIX)

    final override val component: ComponentName
        get() = provider

    final override val user: UserHandle
        get() = profile

    companion object {
        const val CLS_CUSTOM_WIDGET_PREFIX = "#custom-widget-"

        @JvmStatic
        fun fromProviderInfo(
            context: Context,
            info: AppWidgetProviderInfo?
        ): LauncherAppWidgetProviderInfo {
            val launcherInfo: LauncherAppWidgetProviderInfo
            if (info is LauncherAppWidgetProviderInfo) {
                launcherInfo = info
            } else {
                // In lieu of a public super copy constructor, we first write the AppWidgetProviderInfo
                // into a parcel, and then construct a new LauncherAppWidgetProvider info from the
                // associated super parcel constructor. This allows us to copy non-public members without
                // using reflection.
                val p = Parcel.obtain()
                info!!.writeToParcel(p, 0)
                p.setDataPosition(0)
                launcherInfo = LauncherAppWidgetProviderInfo(p)
                p.recycle()
            }
            launcherInfo.initSpans(context)
            return launcherInfo
        }
    }
}
