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

package com.android.launcher3.icons.cache

import android.content.ComponentName
import android.content.Context
import android.os.LocaleList
import android.os.UserHandle
import com.android.launcher3.icons.BitmapInfo

interface CachingLogic<T> {

    fun getComponent(`object`: T): ComponentName

    fun getUser(`object`: T): UserHandle

    fun getLabel(`object`: T): CharSequence?

    fun loadIcon(context: Context, `object`: T, target: BitmapInfo)

    /**
     * Provides a option list of keywords to associate with this object
     */
    fun getKeywords(`object`: T, localeList: LocaleList): String? = null

    /**
     * Returns true the object should be added to mem cache; otherwise returns false.
     */
    fun addToMemCache(): Boolean = true
}
