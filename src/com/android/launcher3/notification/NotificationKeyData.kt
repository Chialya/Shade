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

package com.android.launcher3.notification

import android.app.Person
import android.service.notification.StatusBarNotification
import com.android.launcher3.Utilities

/**
 * The key data associated with the notification, used to determine what to include
 * in dots and dummy popup views before they are populated.
 *
 * @see NotificationInfo for the full data used when populating the dummy views.
 */
open class NotificationKeyData private constructor(
    @JvmField val notificationKey: String,
    @JvmField val shortcutId: String?,
    count: Int,
    @JvmField val personKeysFromNotification: Array<String>
) {
    @JvmField
    var count: Int = Math.max(1, count)

    override fun equals(other: Any?): Boolean {
        if (other !is NotificationKeyData) {
            return false
        }
        // Only compare the keys.
        return other.notificationKey == notificationKey
    }

    @Suppress("RedundantOverride")
    override fun hashCode(): Int = super.hashCode()

    companion object {
        private const val EXTRA_PEOPLE_LIST = "android.people.list"

        @JvmStatic
        fun fromNotification(sbn: StatusBarNotification): NotificationKeyData {
            val notif = sbn.notification
            return NotificationKeyData(sbn.key,
                notif.shortcutId, notif.number,
                extractPersonKeyOnly(notif.extras.getParcelableArrayList(
                    EXTRA_PEOPLE_LIST, Person::class.java)))
        }

        @JvmStatic
        fun extractKeysOnly(notificationKeys: List<NotificationKeyData>): List<String> {
            val keysOnly: MutableList<String> = ArrayList(notificationKeys.size)
            for (notificationKeyData in notificationKeys) {
                keysOnly.add(notificationKeyData.notificationKey)
            }
            return keysOnly
        }

        private fun extractPersonKeyOnly(people: ArrayList<Person>?): Array<String> {
            if (people == null || people.isEmpty()) {
                return Utilities.EMPTY_STRING_ARRAY
            }
            return people.mapNotNull { it.key }.sorted().toTypedArray()
        }
    }
}
