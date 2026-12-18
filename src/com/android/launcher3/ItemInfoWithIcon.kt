/*
 * Copyright (C) 2017 The Android Open Source Project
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

import android.graphics.Bitmap
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.icons.BitmapInfo.Companion.LOW_RES_ICON

/**
 * Represents an ItemInfo which also holds an icon.
 */
abstract class ItemInfoWithIcon : ItemInfo {

    /**
     * A bitmap version of the application icon.
     */
    @JvmField var iconBitmap: Bitmap? = null

    /**
     * Dominant color in the [iconBitmap].
     */
    @JvmField var iconColor = 0

    /**
     * Status associated with the system state of the underlying item. This is calculated every
     * time a new info is created and not persisted on the disk.
     */
    @JvmField var runtimeStatusFlags = 0

    protected constructor()

    protected constructor(info: ItemInfoWithIcon) : super(info) {
        iconBitmap = info.iconBitmap
        iconColor = info.iconColor
        runtimeStatusFlags = info.runtimeStatusFlags
    }

    val isArchived: Boolean
        get() = (runtimeStatusFlags and FLAG_ARCHIVED) != 0

    override val isDisabled: Boolean
        get() = (runtimeStatusFlags and FLAG_DISABLED_MASK) != 0

    /**
     * Indicates whether we're using a low res icon
     */
    fun usingLowResIcon(): Boolean {
        return iconBitmap === LOW_RES_ICON
    }

    open fun applyFrom(info: BitmapInfo) {
        iconBitmap = info.icon
        iconColor = info.color
    }

    /**
     * @return a copy of this
     */
    abstract fun clone(): ItemInfoWithIcon

    companion object {
        const val TAG = "ItemInfoDebug"

        /**
         * Indicates that the icon is disabled due to safe mode restrictions.
         */
        const val FLAG_DISABLED_SAFEMODE = 1 shl 0

        /**
         * Indicates that the icon is disabled as the app is not available.
         */
        const val FLAG_DISABLED_NOT_AVAILABLE = 1 shl 1

        /**
         * Indicates that the icon is disabled as the app is suspended
         */
        const val FLAG_DISABLED_SUSPENDED = 1 shl 2

        /**
         * Indicates that the icon is disabled as the user is in quiet mode.
         */
        const val FLAG_DISABLED_QUIET_USER = 1 shl 3

        /**
         * Indicates that the icon is disabled as the publisher has disabled the actual shortcut.
         */
        const val FLAG_DISABLED_BY_PUBLISHER = 1 shl 4

        /**
         * Indicates that the icon is disabled as the user partition is currently locked.
         */
        const val FLAG_DISABLED_LOCKED_USER = 1 shl 5

        const val FLAG_DISABLED_MASK = FLAG_DISABLED_SAFEMODE or
                FLAG_DISABLED_NOT_AVAILABLE or FLAG_DISABLED_SUSPENDED or
                FLAG_DISABLED_QUIET_USER or FLAG_DISABLED_BY_PUBLISHER or FLAG_DISABLED_LOCKED_USER

        /**
         * The item points to a system app.
         */
        const val FLAG_SYSTEM_YES = 1 shl 6

        /**
         * The item points to a non system app.
         */
        const val FLAG_SYSTEM_NO = 1 shl 7

        const val FLAG_SYSTEM_MASK = FLAG_SYSTEM_YES or FLAG_SYSTEM_NO

        /**
         * Flag indicating that the icon is an [android.graphics.drawable.AdaptiveIconDrawable]
         * that can be optimized in various way.
         */
        const val FLAG_ADAPTIVE_ICON = 1 shl 8

        /**
         * Flag indicating that the icon is badged.
         */
        const val FLAG_ICON_BADGED = 1 shl 9

        /**
         * Die App ist archiviert (deinstalliert, Symbol und Daten bleiben; Android lädt sie beim Öffnen neu).
         */
        const val FLAG_ARCHIVED = 1 shl 10
    }
}
