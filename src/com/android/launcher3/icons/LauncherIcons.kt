/*
 * Copyright (C) 2016 The Android Open Source Project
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

package com.android.launcher3.icons

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.os.Process
import com.android.launcher3.AppInfo
import com.android.launcher3.FastBitmapDrawable
import com.android.launcher3.ItemInfoWithIcon
import com.android.launcher3.LauncherAppState
import com.android.launcher3.R
import com.android.launcher3.graphics.IconShape
import com.android.launcher3.model.PackageItemInfo
import com.android.launcher3.shortcuts.DeepShortcutManager
import com.android.launcher3.util.Themes
import java.util.function.Supplier

/**
 * Wrapper class to provide access to [BaseIconFactory] and also to provide pool of this class
 * that are threadsafe.
 */
class LauncherIcons private constructor(
    context: Context, fillResIconDpi: Int, iconBitmapSize: Int,
    private val mPoolId: Int, shapeDetection: Boolean
) : BaseIconFactory(context, fillResIconDpi, iconBitmapSize, shapeDetection), AutoCloseable {

    private var next: LauncherIcons? = null

    /** Density used for full resolution icons. */
    val fillResIconDpi: Int
        get() = mFillResIconDpi

    /**
     * Recycles a LauncherIcons that may be in-use.
     */
    fun recycle() {
        synchronized(sPoolSync) {
            if (sPoolId != mPoolId) {
                return
            }
            // Clear any temporary state variables
            clear()

            next = sPool
            sPool = this
        }
    }

    override fun close() {
        recycle()
    }

    // below methods should also migrate to BaseIconFactory

    @JvmOverloads
    fun createShortcutIcon(
        shortcutInfo: ShortcutInfo, badged: Boolean = true,
        fallbackIconProvider: Supplier<ItemInfoWithIcon?>? = null
    ): BitmapInfo {
        val unbadgedDrawable = DeepShortcutManager.getInstance(mContext)
            .getShortcutIconDrawable(shortcutInfo, mFillResIconDpi)
        val cache = LauncherAppState.getInstance(mContext).iconCache

        val unbadgedBitmap: Bitmap?
        if (unbadgedDrawable != null) {
            unbadgedBitmap = createScaledBitmapWithoutShadow(unbadgedDrawable, 0)
        } else {
            if (fallbackIconProvider != null) {
                // Fallback icons are already badged and with appropriate shadow
                val fullIcon = fallbackIconProvider.get()
                if (fullIcon != null && fullIcon.iconBitmap != null) {
                    val result = BitmapInfo()
                    result.icon = fullIcon.iconBitmap
                    result.color = fullIcon.iconColor
                    return result
                }
            }
            unbadgedBitmap = cache.getDefaultIcon(Process.myUserHandle()).icon
        }

        val result = BitmapInfo()
        if (!badged) {
            result.color = Themes.getColorAccent(mContext)
            result.icon = unbadgedBitmap
            return result
        }

        val unbadgedfinal = unbadgedBitmap!!
        val badge = getShortcutInfoBadge(shortcutInfo, cache)

        result.color = badge.iconColor
        result.icon = BitmapRenderer.createHardwareBitmap(mIconBitmapSize, mIconBitmapSize) { c ->
            getShadowGenerator().recreateIcon(unbadgedfinal, c)
            badgeWithDrawable(c, FastBitmapDrawable(badge))
        }
        return result
    }

    fun getShortcutInfoBadge(shortcutInfo: ShortcutInfo, cache: IconCache): ItemInfoWithIcon {
        val cn = shortcutInfo.activity
        val badgePkg = getBadgePackage(shortcutInfo)
        val hasBadgePkgSet = badgePkg != shortcutInfo.getPackage()
        return if (cn != null && !hasBadgePkgSet) {
            // Get the app info for the source activity.
            val appInfo = AppInfo()
            appInfo.user = shortcutInfo.userHandle
            appInfo.componentName = cn
            appInfo.intent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(cn)
            cache.getTitleAndIcon(appInfo, false)
            appInfo
        } else {
            val pkgInfo = PackageItemInfo(badgePkg)
            cache.getTitleAndIconForApp(pkgInfo, false)
            pkgInfo
        }
    }

    private fun getBadgePackage(si: ShortcutInfo): String {
        val whitelistedPkg = mContext.getString(R.string.shortcutinfo_badgepkg_whitelist)
        val extras = si.extras
        if (whitelistedPkg == si.getPackage() && extras != null
            && extras.containsKey(EXTRA_BADGEPKG)) {
            return extras.getString(EXTRA_BADGEPKG)!!
        }
        return si.getPackage()
    }

    companion object {
        private const val EXTRA_BADGEPKG = "badge_package"

        private val sPoolSync = Any()
        private var sPool: LauncherIcons? = null
        private var sPoolId = 0

        @JvmStatic
        fun obtain(context: Context): LauncherIcons =
            obtain(context, IconShape.getShape().enableShapeDetection())

        /**
         * Return a new Message instance from the global pool. Allows us to
         * avoid allocating new objects in many cases.
         */
        @JvmStatic
        fun obtain(context: Context, shapeDetection: Boolean): LauncherIcons {
            val poolId: Int
            synchronized(sPoolSync) {
                val m = sPool
                if (m != null) {
                    sPool = m.next
                    m.next = null
                    return m
                }
                poolId = sPoolId
            }

            val idp = LauncherAppState.getIDP(context)
            return LauncherIcons(context, idp.fillResIconDpi, idp.iconBitmapSize, poolId,
                shapeDetection)
        }

        @JvmStatic
        fun clearPool() {
            synchronized(sPoolSync) {
                sPool = null
                sPoolId++
            }
        }
    }
}
