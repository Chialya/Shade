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
package com.android.launcher3.allapps

import android.content.Context
import android.os.Process
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.Switch
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.THREAD_POOL_EXECUTOR
import java.lang.ref.WeakReference

class WorkModeSwitch : Switch {

    constructor(context: Context) : super(context)

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)

    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) :
            super(context, attrs, defStyleAttr)

    override fun setChecked(checked: Boolean) {
        // No-op, do not change the checked state until broadcast is received.
    }

    override fun toggle() {
        trySetQuietModeEnabledToAllProfilesAsync(isChecked)
    }

    private fun setCheckedInternal(checked: Boolean) {
        super.setChecked(checked)
    }

    fun refresh() {
        val userManager = UserManagerCompat.getInstance(context)
        setCheckedInternal(!userManager.isAnyProfileQuietModeEnabled())
        isEnabled = true
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        return ev.actionMasked == MotionEvent.ACTION_MOVE || super.onTouchEvent(ev)
    }

    private fun trySetQuietModeEnabledToAllProfilesAsync(enabled: Boolean) {
        isEnabled = false
        val context = context.applicationContext
        val switchRef = WeakReference(this)
        THREAD_POOL_EXECUTOR.execute {
            val userManager = UserManagerCompat.getInstance(context)
            var showConfirm = false
            for (userProfile in userManager.userProfiles) {
                if (Process.myUserHandle() == userProfile) {
                    continue
                }
                showConfirm = showConfirm or !userManager.requestQuietModeEnabled(enabled,
                    userProfile)
            }
            if (showConfirm) {
                MAIN_EXECUTOR.execute {
                    switchRef.get()?.isEnabled = true
                }
            }
        }
    }
}
