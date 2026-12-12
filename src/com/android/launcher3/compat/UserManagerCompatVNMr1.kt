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

package com.android.launcher3.compat

import android.annotation.TargetApi
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.ArrayMap
import android.util.LongSparseArray

@TargetApi(Build.VERSION_CODES.N_MR1)
open class UserManagerCompatVNMr1 internal constructor(context: Context) : UserManagerCompat() {

    @JvmField
    protected val mUserManager: UserManager =
        context.getSystemService(Context.USER_SERVICE) as UserManager

    @JvmField
    protected var mUsers: LongSparseArray<UserHandle>? = null
    // Create a separate reverse map as LongSparseArray.indexOfValue checks if objects are same
    // and not {@link Object#equals}
    @JvmField
    protected var mUserToSerialMap: ArrayMap<UserHandle, Long>? = null

    override fun isQuietModeEnabled(user: UserHandle?): Boolean {
        return try {
            mUserManager.isQuietModeEnabled(user!!)
        } catch (ex: SecurityException) {
            false
        }
    }

    override fun isUserUnlocked(user: UserHandle?): Boolean {
        return try {
            mUserManager.isUserUnlocked(user)
        } catch (ex: SecurityException) {
            false
        }
    }

    override fun isAnyProfileQuietModeEnabled(): Boolean {
        val userProfiles = userProfiles
        for (userProfile in userProfiles) {
            if (Process.myUserHandle() == userProfile) {
                continue
            }
            if (isQuietModeEnabled(userProfile)) {
                return true
            }
        }
        return false
    }

    override fun getSerialNumberForUser(user: UserHandle?): Long {
        synchronized(this) {
            val map = mUserToSerialMap
            if (map != null) {
                val serial = map[user]
                return serial ?: 0
            }
        }
        return mUserManager.getSerialNumberForUser(user)
    }

    override fun getUserForSerialNumber(serialNumber: Long): UserHandle? {
        synchronized(this) {
            val users = mUsers
            if (users != null) {
                return users.get(serialNumber)
            }
        }
        return mUserManager.getUserForSerialNumber(serialNumber)
    }

    override fun isDemoUser(): Boolean = mUserManager.isDemoUser

    override fun requestQuietModeEnabled(enableQuietMode: Boolean, user: UserHandle?): Boolean =
        false

    override fun enableAndResetCache() {
        synchronized(this) {
            val usersArray = LongSparseArray<UserHandle>()
            val serialMap = ArrayMap<UserHandle, Long>()
            mUsers = usersArray
            mUserToSerialMap = serialMap
            val users: List<UserHandle>? = mUserManager.userProfiles
            if (users != null) {
                for (user in users) {
                    val serial = mUserManager.getSerialNumberForUser(user)
                    usersArray.put(serial, user)
                    serialMap[user] = serial
                }
            }
        }
    }

    override val userProfiles: List<UserHandle>
        get() {
            synchronized(this) {
                if (mUsers != null) {
                    return ArrayList(mUserToSerialMap!!.keys)
                }
            }

            val users: List<UserHandle>? = mUserManager.userProfiles
            return users ?: emptyList()
        }

    override fun hasWorkProfile(): Boolean {
        synchronized(this) {
            val users = mUsers
            if (users != null) {
                return users.size() > 1
            }
        }
        return userProfiles.size > 1
    }
}
