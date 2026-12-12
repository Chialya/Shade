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
package com.android.launcher3.util

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings

/**
 * Utility class to listen for secure settings changes
 */
open class SecureSettingsObserver(
    private val mResolver: ContentResolver,
    private val mOnChangeListener: OnChangeListener,
    private val mKeySetting: String,
    private val mDefaultValue: Int
) : ContentObserver(Handler(Looper.getMainLooper())) {

    override fun onChange(selfChange: Boolean) {
        mOnChangeListener.onSettingsChanged(value)
    }

    val value: Boolean
        get() = Settings.Secure.getInt(mResolver, mKeySetting, mDefaultValue) == 1

    fun register() {
        mResolver.registerContentObserver(Settings.Secure.getUriFor(mKeySetting), false, this)
    }

    val resolver: ContentResolver
        get() = mResolver

    fun dispatchOnChange() {
        onChange(true)
    }

    fun unregister() {
        mResolver.unregisterContentObserver(this)
    }

    fun interface OnChangeListener {
        fun onSettingsChanged(isEnabled: Boolean)
    }

    companion object {
        /** Hidden field Settings.Secure.NOTIFICATION_BADGING  */
        const val NOTIFICATION_BADGING = "notification_badging"

        @JvmStatic
        fun newNotificationSettingsObserver(
            context: Context, listener: OnChangeListener
        ): SecureSettingsObserver {
            return SecureSettingsObserver(
                context.contentResolver, listener, NOTIFICATION_BADGING, 1)
        }
    }
}
