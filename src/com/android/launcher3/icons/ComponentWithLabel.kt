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
import android.content.pm.PackageManager
import android.os.UserHandle
import com.android.launcher3.icons.cache.CachingLogic

interface ComponentWithLabel {

    val component: ComponentName

    val user: UserHandle

    fun getLabel(pm: PackageManager): CharSequence?

    class ComponentCachingLogic(context: Context, private val mAddToMemCache: Boolean) :
        CachingLogic<ComponentWithLabel> {

        private val mPackageManager: PackageManager = context.packageManager

        override fun getComponent(`object`: ComponentWithLabel): ComponentName = `object`.component

        override fun getUser(`object`: ComponentWithLabel): UserHandle = `object`.user

        override fun getLabel(`object`: ComponentWithLabel): CharSequence? =
            `object`.getLabel(mPackageManager)

        override fun loadIcon(context: Context, `object`: ComponentWithLabel, target: BitmapInfo) {
            // Do not load icon.
            target.icon = BitmapInfo.LOW_RES_ICON
        }

        override fun addToMemCache(): Boolean = mAddToMemCache
    }
}
