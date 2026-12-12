/*
 * Copyright (C) 2019 The Android Open Source Project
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
package com.android.launcher3.testing

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.android.launcher3.Utilities

open class TestInformationProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        return true
    }

    override fun update(uri: Uri, contentValues: ContentValues?, s: String?,
            strings: Array<String>?): Int {
        return 0
    }

    override fun delete(uri: Uri, s: String?, strings: Array<String>?): Int {
        return 0
    }

    override fun insert(uri: Uri, contentValues: ContentValues?): Uri? {
        return null
    }

    override fun getType(uri: Uri): String? {
        return null
    }

    override fun query(uri: Uri, strings: Array<String>?, s: String?, strings1: Array<String>?,
            s1: String?): Cursor? {
        return null
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (Utilities.IS_RUNNING_IN_TEST_HARNESS) {
            val handler = TestInformationHandler.newInstance(context!!)
            handler.init(context)
            return handler.call(method)
        }
        return null
    }
}
