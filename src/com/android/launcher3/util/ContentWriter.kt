/**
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
package com.android.launcher3.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.UserHandle
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherSettings
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.icons.GraphicsUtils

/**
 * A wrapper around [ContentValues] with some utility methods.
 */
open class ContentWriter(private val mValues: ContentValues, private val mContext: Context?) {

    private var mCommitParams: CommitParams? = null
    private var mIcon: Bitmap? = null
    private var mUser: UserHandle? = null

    constructor(context: Context?, commitParams: CommitParams?) : this(context) {
        mCommitParams = commitParams
    }

    constructor(context: Context?) : this(ContentValues(), context)

    fun put(key: String, value: Int?): ContentWriter {
        mValues.put(key, value)
        return this
    }

    fun put(key: String, value: Long?): ContentWriter {
        mValues.put(key, value)
        return this
    }

    fun put(key: String, value: String?): ContentWriter {
        mValues.put(key, value)
        return this
    }

    fun put(key: String, value: CharSequence?): ContentWriter {
        mValues.put(key, value?.toString())
        return this
    }

    fun put(key: String, value: Intent?): ContentWriter {
        mValues.put(key, value?.toUri(0))
        return this
    }

    fun putIcon(value: Bitmap?, user: UserHandle?): ContentWriter {
        mIcon = value
        mUser = user
        return this
    }

    fun put(key: String, user: UserHandle?): ContentWriter {
        return put(key, UserManagerCompat.getInstance(mContext).getSerialNumberForUser(user))
    }

    /**
     * Commits any pending validation and returns the final values.
     * Must not be called on UI thread.
     */
    fun getValues(context: Context?): ContentValues {
        Preconditions.assertNonUiThread()
        val icon = mIcon
        if (icon != null && !LauncherAppState.getInstance(context).getIconCache()
                .isDefaultIcon(icon, mUser!!)) {
            mValues.put(LauncherSettings.Favorites.ICON, GraphicsUtils.flattenBitmap(icon))
            mIcon = null
        }
        return mValues
    }

    fun commit(): Int {
        val params = mCommitParams
        if (params != null) {
            return mContext!!.contentResolver.update(params.mUri, getValues(mContext),
                params.mWhere, params.mSelectionArgs)
        }
        return 0
    }

    class CommitParams(
        @JvmField internal var mWhere: String?,
        @JvmField internal var mSelectionArgs: Array<String>?
    ) {
        @JvmField
        internal val mUri = LauncherSettings.Favorites.CONTENT_URI
    }
}
