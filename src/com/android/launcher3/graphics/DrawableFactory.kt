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

package com.android.launcher3.graphics

import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserHandle
import android.util.ArrayMap
import androidx.annotation.UiThread
import com.android.launcher3.FastBitmapDrawable
import com.android.launcher3.ItemInfoWithIcon
import com.android.launcher3.R
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.util.MainThreadInitializedObject
import com.android.launcher3.util.ResourceBasedOverride

/**
 * Factory for creating new drawables.
 */
open class DrawableFactory : ResourceBasedOverride {

    @JvmField
    protected val mMyUser: UserHandle = Process.myUserHandle()
    @JvmField
    protected val mUserBadges = ArrayMap<UserHandle, Bitmap>()

    /**
     * Returns a FastBitmapDrawable with the icon.
     */
    open fun newIcon(context: Context, info: ItemInfoWithIcon): FastBitmapDrawable {
        val drawable = if (info.usingLowResIcon())
            PlaceHolderIconDrawable(info, IconShape.getShapePath(), context)
        else
            FastBitmapDrawable(info)
        drawable.setIsDisabled(info.isDisabled)
        return drawable
    }

    open fun newIcon(context: Context, info: BitmapInfo, target: ActivityInfo?): FastBitmapDrawable {
        return if (info.isLowRes())
            PlaceHolderIconDrawable(info, IconShape.getShapePath(), context)
        else
            FastBitmapDrawable(info)
    }

    /**
     * Returns a FastBitmapDrawable with the icon.
     */
    open fun newPendingIcon(context: Context, info: ItemInfoWithIcon): PreloadIconDrawable {
        return PreloadIconDrawable(info, IconShape.getShapePath(), context)
    }

    /**
     * Returns a drawable that can be used as a badge for the user or null.
     */
    @UiThread
    open fun getBadgeForUser(user: UserHandle?, context: Context, badgeSize: Int): Drawable? {
        if (mMyUser == user) {
            return null
        }

        val badgeBitmap = getUserBadge(user, context, badgeSize)
        val d = FastBitmapDrawable(badgeBitmap)
        d.isFilterBitmap = true
        d.setBounds(0, 0, badgeBitmap.width, badgeBitmap.height)
        return d
    }

    @Synchronized
    protected open fun getUserBadge(user: UserHandle?, context: Context, badgeSize: Int): Bitmap {
        var badgeBitmap = mUserBadges[user]
        if (badgeBitmap != null) {
            return badgeBitmap
        }

        val res = context.applicationContext.resources
        badgeBitmap = Bitmap.createBitmap(badgeSize, badgeSize, Bitmap.Config.ARGB_8888)

        val drawable = context.packageManager.getUserBadgedDrawableForDensity(
            BitmapDrawable(res, badgeBitmap), user!!, Rect(0, 0, badgeSize, badgeSize),
            0)
        if (drawable is BitmapDrawable) {
            badgeBitmap = drawable.bitmap
        } else {
            badgeBitmap.eraseColor(Color.TRANSPARENT)
            val c = Canvas(badgeBitmap)
            drawable.setBounds(0, 0, badgeSize, badgeSize)
            drawable.draw(c)
            c.setBitmap(null)
        }

        mUserBadges[user] = badgeBitmap
        return badgeBitmap!!
    }

    companion object {
        @JvmField
        val INSTANCE: MainThreadInitializedObject<DrawableFactory> =
            MainThreadInitializedObject.forOverride(
                DrawableFactory::class.java, R.string.drawable_factory_class)
    }
}
