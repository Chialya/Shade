package com.android.launcher3.model

import android.content.pm.PackageManager
import android.os.Process
import android.os.UserHandle
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherAppWidgetProviderInfo
import com.android.launcher3.Utilities
import com.android.launcher3.compat.ShortcutConfigActivityInfo
import com.android.launcher3.icons.IconCache
import com.android.launcher3.util.ComponentKey
import java.text.Collator
import kotlin.math.min

/**
 * An wrapper over various items displayed in a widget picker,
 * [LauncherAppWidgetProviderInfo] & [android.content.pm.ActivityInfo]. This provides easier
 * access to common attributes like spanX and spanY.
 */
open class WidgetItem : ComponentKey, Comparable<WidgetItem> {

    @JvmField
    val widgetInfo: LauncherAppWidgetProviderInfo?
    @JvmField
    val activityInfo: ShortcutConfigActivityInfo?

    @JvmField
    val label: String?
    @JvmField
    val spanX: Int
    @JvmField
    val spanY: Int

    constructor(
        info: LauncherAppWidgetProviderInfo,
        idp: InvariantDeviceProfile, iconCache: IconCache
    ) : super(info.provider, info.profile) {
        label = iconCache.getTitleNoCache(info)
        widgetInfo = info
        activityInfo = null

        spanX = min(info.spanX, idp.numColumns)
        spanY = min(info.spanY, idp.numRows)
    }

    constructor(info: ShortcutConfigActivityInfo, iconCache: IconCache, pm: PackageManager) :
            super(info.component, info.user) {
        label = if (info.isPersistable) iconCache.getTitleNoCache(info)
        else Utilities.trim(info.getLabel(pm))
        widgetInfo = null
        activityInfo = info
        spanX = 1
        spanY = 1
    }

    override fun compareTo(other: WidgetItem): Int {
        if (sMyUserHandle == null) {
            // Delay these object creation until required.
            sMyUserHandle = Process.myUserHandle()
            sCollator = Collator.getInstance()
        }

        // Independent of how the labels compare, if only one of the two widget info belongs to
        // work profile, put that one in the back.
        val thisWorkProfile = sMyUserHandle != user
        val otherWorkProfile = sMyUserHandle != other.user
        if (thisWorkProfile xor otherWorkProfile) {
            return if (thisWorkProfile) 1 else -1
        }

        val labelCompare = sCollator!!.compare(label, other.label)
        if (labelCompare != 0) {
            return labelCompare
        }

        // If the label is same, put the smaller widget before the larger widget. If the area is
        // also same, put the widget with smaller height before.
        val thisArea = spanX * spanY
        val otherArea = other.spanX * other.spanY
        return if (thisArea == otherArea)
            spanY.compareTo(other.spanY)
        else
            thisArea.compareTo(otherArea)
    }

    companion object {
        private var sMyUserHandle: UserHandle? = null
        private var sCollator: Collator? = null
    }
}
