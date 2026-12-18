/*
 * Copyright (C) 2018 The Android Open Source Project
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

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.InsetDrawable
import android.os.UserHandle
import com.android.launcher3.IconProvider
import com.android.launcher3.R
import com.android.launcher3.icons.cache.CachingLogic
import com.android.launcher3.util.ResourceBasedOverride

/**
 * Caching logic for LauncherActivityInfo.
 */
open class LauncherActivityCachingLogic : CachingLogic<LauncherActivityInfo>, ResourceBasedOverride {

    override fun getComponent(`object`: LauncherActivityInfo): ComponentName = `object`.componentName

    override fun getUser(`object`: LauncherActivityInfo): UserHandle = `object`.user

    override fun getLabel(`object`: LauncherActivityInfo): CharSequence? = `object`.label

    override fun loadIcon(context: Context, `object`: LauncherActivityInfo, target: BitmapInfo) {
        val li = LauncherIcons.obtain(context)
        var icon = IconProvider.INSTANCE.get(context)
            .getIcon(`object`, li.fillResIconDpi, true /* flattenDrawable */)
        if (icon != null && icon !is AdaptiveIconDrawable && `object`.applicationInfo.isArchived) {
            // Archiv-Symbol von Android ohne adaptives Format: randlos füllen statt
            // verkleinert auf weißem Kreis (wie die adaptiven Archiv-Symbole).
            icon = AdaptiveIconDrawable(InsetDrawable(icon, 1f / 6f), null)
        }
        li.createBadgedIconBitmap(
            icon,
            `object`.user, `object`.applicationInfo.targetSdkVersion).applyTo(target)
        li.recycle()
    }

    companion object {
        /**
         * Creates and returns a new instance
         */
        @JvmStatic
        fun newInstance(context: Context): LauncherActivityCachingLogic =
            ResourceBasedOverride.Overrides.getObject(LauncherActivityCachingLogic::class.java,
                context, R.string.launcher_activity_logic_class)
    }
}
