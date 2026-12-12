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

package com.android.launcher3.dot

import com.android.launcher3.notification.NotificationInfo
import com.android.launcher3.notification.NotificationKeyData

/**
 * Contains data to be used for a notification dot.
 */
open class DotInfo {

    /**
     * The keys of the notifications that this dot represents. These keys can later be
     * used to retrieve [NotificationInfo]'s.
     */
    private val mNotificationKeys: MutableList<NotificationKeyData> = ArrayList()

    /**
     * The current sum of the counts in [mNotificationKeys],
     * updated whenever a key is added or removed.
     */
    private var mTotalCount = 0

    /**
     * Returns whether the notification was added or its count changed.
     */
    fun addOrUpdateNotificationKey(notificationKey: NotificationKeyData): Boolean {
        val indexOfPrevKey = mNotificationKeys.indexOf(notificationKey)
        val prevKey = if (indexOfPrevKey == -1) null else mNotificationKeys[indexOfPrevKey]
        if (prevKey != null) {
            if (prevKey.count == notificationKey.count) {
                return false
            }
            // Notification was updated with a new count.
            mTotalCount -= prevKey.count
            mTotalCount += notificationKey.count
            prevKey.count = notificationKey.count
            return true
        }
        val added = mNotificationKeys.add(notificationKey)
        if (added) {
            mTotalCount += notificationKey.count
        }
        return added
    }

    /**
     * Returns whether the notification was removed (false if it didn't exist).
     */
    fun removeNotificationKey(notificationKey: NotificationKeyData): Boolean {
        val removed = mNotificationKeys.remove(notificationKey)
        if (removed) {
            mTotalCount -= notificationKey.count
        }
        return removed
    }

    val notificationKeys: List<NotificationKeyData>
        get() = mNotificationKeys

    open val notificationCount: Int
        get() = Math.min(mTotalCount, MAX_COUNT)

    companion object {
        const val MAX_COUNT = 999
    }
}
