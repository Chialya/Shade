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
package com.android.launcher3.settings

import android.content.Context
import android.util.AttributeSet
import com.android.launcher3.R
import com.android.launcher3.util.SecureSettingsObserver

/**
 * A preference for indicating notification dots status.
 * Also has utility methods for updating UI based on dots status changes.
 */
class NotificationDotsPreference : GearPreference, SecureSettingsObserver.OnChangeListener {

    constructor(
        context: Context, attrs: AttributeSet?, defStyleAttr: Int, defStyleRes: Int
    ) : super(context, attrs, defStyleAttr, defStyleRes)

    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) :
            super(context, attrs, defStyleAttr)

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)

    constructor(context: Context) : super(context)

    override fun onSettingsChanged(isEnabled: Boolean) {
        // Dots need two system switches: "Notification dot on app icon" and Shade's
        // notification access (a restricted setting for apps not from the Play Store).
        // The entry always opens its sub page; the summary tells whether something is missing.
        val ready = isEnabled
                && PermissionGuideFragment.isNotificationAccessGranted(context)
        extras.putString(
            PermissionGuideFragment.ARG_TYPE,
            PermissionGuideFragment.TYPE_DOTS
        )
        if (ready) {
            setSummary(R.string.notification_dots_desc_on)
        } else {
            summary = PermissionGuideFragment.missingPermissionSummary(context)
        }
    }
}
