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
package com.android.launcher3.util

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.createPredefined
import android.os.Vibrator
import com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR

/**
 * Wrapper around [Vibrator] to easily perform haptic feedback where necessary.
 * Vibrations use [VibrationAttributes.USAGE_TOUCH], so the system applies the user's
 * touch feedback setting.
 */
open class VibratorWrapper(context: Context) {

    private val mVibrator: Vibrator = context.getSystemService(Vibrator::class.java)
    private val mHasVibrator: Boolean = mVibrator.hasVibrator()

    /** Vibrates with the given effect if haptic feedback is available.  */
    fun vibrate(vibrationEffect: VibrationEffect) {
        if (mHasVibrator) {
            UI_HELPER_EXECUTOR.execute { mVibrator.vibrate(vibrationEffect, TOUCH_ATTRIBUTES) }
        }
    }

    companion object {
        @JvmField
        val INSTANCE = MainThreadInitializedObject { context -> VibratorWrapper(context) }

        private val EFFECT_CLICK: VibrationEffect = createPredefined(VibrationEffect.EFFECT_CLICK)

        private val TOUCH_ATTRIBUTES: VibrationAttributes =
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)

        /**
         * Haptic when entering overview.
         */
        @JvmField
        val OVERVIEW_HAPTIC: VibrationEffect = EFFECT_CLICK
    }
}
