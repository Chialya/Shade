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
package com.android.launcher3.graphics

import android.content.Context
import android.os.Bundle
import androidx.fragment.app.Fragment

/**
 * Extension of fragment, with support for preview mode.
 */
open class FragmentWithPreview : Fragment() {

    private var mPreviewContext: Context? = null

    final override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onInit(savedInstanceState)
    }

    open fun onInit(savedInstanceState: Bundle?) {}

    override fun getContext(): Context? = mPreviewContext ?: activity

    internal fun enterPreviewMode(context: Context) {
        mPreviewContext = context
    }

    val isInPreviewMode: Boolean
        get() = mPreviewContext != null
}
