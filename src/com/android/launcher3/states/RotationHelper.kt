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
package com.android.launcher3.states

import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_NOSENSOR
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
import android.content.res.Resources
import android.util.DisplayMetrics.DENSITY_DEVICE_STABLE
import android.view.WindowManager
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.util.UiThreadHelper

/**
 * Utility class to manage launcher rotation
 */
open class RotationHelper(private val mLauncher: Launcher) : OnSharedPreferenceChangeListener {

    private val mPrefs: SharedPreferences?

    private var mIgnoreAutoRotateSettings: Boolean
    private var mAutoRotateEnabled = false

    /**
     * Rotation request made by [InternalStateHandler]. This supersedes any other request.
     */
    private var mStateHandlerRequest = REQUEST_NONE
    /**
     * Rotation request made by an app transition
     */
    private var mCurrentTransitionRequest = REQUEST_NONE
    /**
     * Rotation request made by a Launcher State
     */
    private var mCurrentStateRequest = REQUEST_NONE

    // This is used to defer setting rotation flags until the activity is being created
    private var mInitialized = false
    private var mDestroyed = false
    private var mRotationHasDifferentUI = false

    private var mLastActivityFlags = -1

    init {
        // On large devices we do not handle auto-rotate differently.
        mIgnoreAutoRotateSettings = mLauncher.resources.getBoolean(R.bool.allow_rotation)
        if (!mIgnoreAutoRotateSettings) {
            val prefs = Utilities.getPrefs(mLauncher)
            mPrefs = prefs
            prefs.registerOnSharedPreferenceChangeListener(this)
            mAutoRotateEnabled = prefs.getBoolean(ALLOW_ROTATION_PREFERENCE_KEY,
                getAllowRotationDefaultValue())
        } else {
            mPrefs = null
        }
    }

    fun setRotationHadDifferentUI(rotationHasDifferentUI: Boolean) {
        mRotationHasDifferentUI = rotationHasDifferentUI
    }

    fun homeScreenCanRotate(): Boolean {
        return mRotationHasDifferentUI || mIgnoreAutoRotateSettings || mAutoRotateEnabled
            || mStateHandlerRequest != REQUEST_NONE
            || mLauncher.deviceProfile.isMultiWindowMode
    }

    fun updateRotationAnimation() {
        if (BaseFlags.FAKE_LANDSCAPE_UI.get()) {
            val lp = mLauncher.window.attributes
            val oldAnim = lp.rotationAnimation
            lp.rotationAnimation = if (homeScreenCanRotate())
                WindowManager.LayoutParams.ROTATION_ANIMATION_ROTATE
            else
                WindowManager.LayoutParams.ROTATION_ANIMATION_SEAMLESS
            if (oldAnim != lp.rotationAnimation) {
                mLauncher.window.attributes = lp
            }
        }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, s: String?) {
        val wasRotationEnabled = mAutoRotateEnabled
        mAutoRotateEnabled = mPrefs!!.getBoolean(ALLOW_ROTATION_PREFERENCE_KEY,
            getAllowRotationDefaultValue())
        if (mAutoRotateEnabled != wasRotationEnabled) {

            notifyChange()
            updateRotationAnimation()
            mLauncher.reapplyUi()
        }
    }

    fun setStateHandlerRequest(request: Int) {
        if (mStateHandlerRequest != request) {
            mStateHandlerRequest = request
            updateRotationAnimation()
            notifyChange()
        }
    }

    fun setCurrentTransitionRequest(request: Int) {
        if (mCurrentTransitionRequest != request) {
            mCurrentTransitionRequest = request
            notifyChange()
        }
    }

    fun setCurrentStateRequest(request: Int) {
        if (mCurrentStateRequest != request) {
            mCurrentStateRequest = request
            notifyChange()
        }
    }

    // Used by tests only.
    fun forceAllowRotationForTesting(allowRotation: Boolean) {
        mIgnoreAutoRotateSettings =
            allowRotation || mLauncher.resources.getBoolean(R.bool.allow_rotation)
        notifyChange()
    }

    fun initialize() {
        if (!mInitialized) {
            mInitialized = true
            notifyChange()
            updateRotationAnimation()
        }
    }

    fun destroy() {
        if (!mDestroyed) {
            mDestroyed = true
            mPrefs?.unregisterOnSharedPreferenceChangeListener(this)
        }
    }

    private fun notifyChange() {
        if (!mInitialized || mDestroyed) {
            return
        }

        val activityFlags: Int = if (mStateHandlerRequest != REQUEST_NONE) {
            if (mStateHandlerRequest == REQUEST_LOCK)
                SCREEN_ORIENTATION_LOCKED else SCREEN_ORIENTATION_UNSPECIFIED
        } else if (mCurrentTransitionRequest != REQUEST_NONE) {
            if (mCurrentTransitionRequest == REQUEST_LOCK)
                SCREEN_ORIENTATION_LOCKED else SCREEN_ORIENTATION_UNSPECIFIED
        } else if (mCurrentStateRequest == REQUEST_LOCK) {
            SCREEN_ORIENTATION_LOCKED
        } else if (mIgnoreAutoRotateSettings || mCurrentStateRequest == REQUEST_ROTATE
            || mAutoRotateEnabled) {
            SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            // If auto rotation is off, allow rotation on the activity, in case the user is using
            // forced rotation.
            SCREEN_ORIENTATION_NOSENSOR
        }
        if (activityFlags != mLastActivityFlags) {
            mLastActivityFlags = activityFlags
            UiThreadHelper.setOrientationAsync(mLauncher, activityFlags)
        }
    }

    override fun toString(): String {
        return String.format("[mStateHandlerRequest=%d, mCurrentStateRequest=%d," +
            " mLastActivityFlags=%d, mIgnoreAutoRotateSettings=%b, mAutoRotateEnabled=%b]",
            mStateHandlerRequest, mCurrentStateRequest, mLastActivityFlags,
            mIgnoreAutoRotateSettings, mAutoRotateEnabled)
    }

    companion object {
        const val ALLOW_ROTATION_PREFERENCE_KEY = "pref_allowRotation"

        @JvmStatic
        fun getAllowRotationDefaultValue(): Boolean {
            // If the device was scaled, used the original dimensions to determine if rotation
            // is allowed of not.
            val res = Resources.getSystem()
            val originalSmallestWidth = res.configuration.smallestScreenWidthDp *
                res.displayMetrics.densityDpi / DENSITY_DEVICE_STABLE
            return originalSmallestWidth >= 600
        }

        const val REQUEST_NONE = 0
        const val REQUEST_ROTATE = 1
        const val REQUEST_LOCK = 2
    }
}
