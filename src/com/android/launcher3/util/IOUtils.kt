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

import android.content.Context
import android.util.Log
import com.android.launcher3.config.BaseFlags
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Supports various IO utility functions
 */
object IOUtils {

    private const val BUF_SIZE = 0x1000 // 4K
    private const val TAG = "IOUtils"

    @JvmStatic
    @Throws(IOException::class)
    fun toByteArray(file: File): ByteArray {
        FileInputStream(file).use { input -> return toByteArray(input) }
    }

    @JvmStatic
    @Throws(IOException::class)
    fun toByteArray(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        copy(input, out)
        return out.toByteArray()
    }

    @JvmStatic
    @Throws(IOException::class)
    fun copy(from: InputStream, to: OutputStream): Long {
        val buf = ByteArray(BUF_SIZE)
        var total: Long = 0
        var r: Int
        while (from.read(buf).also { r = it } != -1) {
            to.write(buf, 0, r)
            total += r.toLong()
        }
        return total
    }

    /**
     * Utility method to debug binary data
     */
    @JvmStatic
    fun createTempFile(context: Context, data: ByteArray): String {
        check(BaseFlags.IS_DOGFOOD_BUILD) { "Method only allowed in development mode" }

        val name = UUID.randomUUID().toString()
        val file = File(context.cacheDir, name)
        try {
            FileOutputStream(file).use { fo ->
                fo.write(data)
                fo.flush()
            }
        } catch (e: Exception) {
            throw RuntimeException(e)
        }
        return file.absolutePath
    }

    @JvmStatic
    fun closeSilently(c: Closeable?) {
        if (c != null) {
            try {
                c.close()
            } catch (e: IOException) {
                if (BaseFlags.IS_DOGFOOD_BUILD) {
                    Log.d(TAG, "Error closing", e)
                }
            }
        }
    }
}
