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
package com.android.launcher3.settings;


import android.content.Context;
import android.util.AttributeSet;

import com.android.launcher3.R;
import com.android.launcher3.util.SecureSettingsObserver;



/**
 * A preference for indicating notification dots status.
 * Also has utility methods for updating UI based on dots status changes.
 */
public class NotificationDotsPreference extends GearPreference
        implements SecureSettingsObserver.OnChangeListener {

    public NotificationDotsPreference(
            Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public NotificationDotsPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public NotificationDotsPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public NotificationDotsPreference(Context context) {
        super(context);
    }

    @Override
    public void onSettingsChanged(boolean enabled) {
        // Dots need two system switches: "Notification dot on app icon" and Shade's
        // notification access (a restricted setting for apps not from the Play Store).
        // The entry always opens its sub page; the summary tells whether something is missing.
        boolean ready = enabled
                && PermissionGuideFragment.isNotificationAccessGranted(getContext());
        getExtras().putString(PermissionGuideFragment.ARG_TYPE,
                PermissionGuideFragment.TYPE_DOTS);
        if (ready) {
            setSummary(R.string.notification_dots_desc_on);
        } else {
            setSummary(PermissionGuideFragment.missingPermissionSummary(getContext()));
        }
    }
}
