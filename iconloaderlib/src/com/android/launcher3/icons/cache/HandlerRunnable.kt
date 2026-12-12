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

package com.android.launcher3.icons.cache

import android.os.Handler

/**
 * A runnable that can be posted to a [Handler] which can be canceled.
 */
abstract class HandlerRunnable(
    private val mHandler: Handler,
    private val mEndRunnable: Runnable?
) : Runnable {

    private var mEnded = false
    private var mCanceled = false

    /**
     * Cancels this runnable from being run, only if it has not already run.
     */
    open fun cancel() {
        mHandler.removeCallbacks(this)
        // TODO: This can actually cause onEnd to be called twice if the handler is already running
        //       this runnable
        // NOTE: This is currently run on whichever thread the caller is run on.
        mCanceled = true
        onEnd()
    }

    /**
     * @return whether this runnable was canceled.
     */
    protected open fun isCanceled(): Boolean = mCanceled

    /**
     * To be called by the implemention of this runnable. The end callback is done on whichever
     * thread the caller is calling from.
     */
    open fun onEnd() {
        if (!mEnded) {
            mEnded = true
            mEndRunnable?.run()
        }
    }
}
