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

package com.android.launcher3

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.annotation.IntDef
import androidx.fragment.app.FragmentActivity
import com.android.launcher3.DeviceProfile.OnDeviceProfileChangeListener
import com.android.launcher3.uioverrides.UiFactory
import com.android.launcher3.util.SystemUiController
import com.android.launcher3.util.SystemUiController.Companion.UI_STATE_OVERVIEW
import com.android.launcher3.util.ViewCache
import com.android.launcher3.views.ActivityContext
import java.io.FileDescriptor
import java.io.PrintWriter

abstract class BaseActivity : FragmentActivity(), ActivityContext {

    @Retention(AnnotationRetention.SOURCE)
    @IntDef(
        flag = true,
        value = [INVISIBLE_BY_STATE_HANDLER, INVISIBLE_BY_APP_TRANSITIONS,
            INVISIBLE_BY_PENDING_FLAGS, PENDING_INVISIBLE_BY_WALLPAPER_ANIMATION]
    )
    annotation class InvisibilityFlags

    @Retention(AnnotationRetention.SOURCE)
    @IntDef(
        flag = true,
        value = [ACTIVITY_STATE_STARTED, ACTIVITY_STATE_RESUMED, ACTIVITY_STATE_USER_ACTIVE]
    )
    annotation class ActivityFlags

    private val mDPChangeListeners = ArrayList<OnDeviceProfileChangeListener>()
    private val mMultiWindowModeChangedListeners = ArrayList<MultiWindowModeChangedListener>()

    protected lateinit var mDeviceProfile: DeviceProfile
    protected var mSystemUiController: SystemUiController? = null

    @ActivityFlags
    private var mActivityFlags = 0

    // When the recents animation is running, the visibility of the Launcher is managed by the
    // animation
    @InvisibilityFlags
    private var mForceInvisible = 0

    val viewCache = ViewCache()

    override val deviceProfile: DeviceProfile
        get() = mDeviceProfile

    val systemUiController: SystemUiController
        get() {
            if (mSystemUiController == null) {
                mSystemUiController = SystemUiController(window)
            }
            return mSystemUiController!!
        }

    @Deprecated("Deprecated in Java")
    public override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onStart() {
        mActivityFlags = mActivityFlags or ACTIVITY_STATE_STARTED
        super.onStart()
    }

    override fun onResume() {
        mActivityFlags = mActivityFlags or (ACTIVITY_STATE_RESUMED or ACTIVITY_STATE_USER_ACTIVE)
        super.onResume()
    }

    override fun onUserLeaveHint() {
        mActivityFlags = mActivityFlags and ACTIVITY_STATE_USER_ACTIVE.inv()
        super.onUserLeaveHint()
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        for (i in mMultiWindowModeChangedListeners.indices.reversed()) {
            mMultiWindowModeChangedListeners[i].onMultiWindowModeChanged(isInMultiWindowMode)
        }
    }

    override fun onStop() {
        mActivityFlags = mActivityFlags and ACTIVITY_STATE_STARTED.inv() and
                ACTIVITY_STATE_USER_ACTIVE.inv()
        mForceInvisible = 0
        super.onStop()

        // Reset the overridden sysui flags used for the task-swipe launch animation, this is a
        // catch all for if we do not get resumed (and therefore not paused below)
        systemUiController.updateUiState(UI_STATE_OVERVIEW, 0)
    }

    override fun onPause() {
        mActivityFlags = mActivityFlags and ACTIVITY_STATE_RESUMED.inv()
        super.onPause()

        // Reset the overridden sysui flags used for the task-swipe launch animation, we do this
        // here instead of at the end of the animation because the start of the new activity does
        // not happen immediately, which would cause us to reset to launcher's sysui flags and then
        // back to the new app (causing a flash)
        systemUiController.updateUiState(UI_STATE_OVERVIEW, 0)
    }

    val isStarted: Boolean
        get() = (mActivityFlags and ACTIVITY_STATE_STARTED) != 0

    /**
     * isResumed in already defined as a hidden final method in Activity.java
     */
    fun hasBeenResumed(): Boolean = (mActivityFlags and ACTIVITY_STATE_RESUMED) != 0

    val isUserActive: Boolean
        get() = (mActivityFlags and ACTIVITY_STATE_USER_ACTIVE) != 0

    fun addOnDeviceProfileChangeListener(listener: OnDeviceProfileChangeListener) {
        mDPChangeListeners.add(listener)
    }

    fun removeOnDeviceProfileChangeListener(listener: OnDeviceProfileChangeListener) {
        mDPChangeListeners.remove(listener)
    }

    protected fun dispatchDeviceProfileChanged() {
        for (i in mDPChangeListeners.indices.reversed()) {
            mDPChangeListeners[i].onDeviceProfileChanged(mDeviceProfile)
        }
    }

    fun addMultiWindowModeChangedListener(listener: MultiWindowModeChangedListener) {
        mMultiWindowModeChangedListeners.add(listener)
    }

    fun removeMultiWindowModeChangedListener(listener: MultiWindowModeChangedListener) {
        mMultiWindowModeChangedListeners.remove(listener)
    }

    /**
     * Used to set the override visibility state, used only to handle the transition home with the
     * recents animation.
     */
    fun addForceInvisibleFlag(@InvisibilityFlags flag: Int) {
        mForceInvisible = mForceInvisible or flag
    }

    fun clearForceInvisibleFlag(@InvisibilityFlags flag: Int) {
        mForceInvisible = mForceInvisible and flag.inv()
    }

    /**
     * @return Wether this activity should be considered invisible regardless of actual visibility.
     */
    val isForceInvisible: Boolean
        get() = hasSomeInvisibleFlag(INVISIBLE_FLAGS)

    fun hasSomeInvisibleFlag(mask: Int): Boolean = (mForceInvisible and mask) != 0

    fun interface MultiWindowModeChangedListener {
        fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean)
    }

    override fun dump(
        prefix: String, fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?
    ) {
        if (!UiFactory.dumpActivity(this, writer)) {
            super.dump(prefix, fd, writer, args)
        }
    }

    protected open fun dumpMisc(prefix: String, writer: PrintWriter) {
        writer.println(prefix + "deviceProfile isTransposed=" +
                deviceProfile.isVerticalBarLayout)
        writer.println(prefix + "orientation=" + resources.configuration.orientation)
        writer.println(prefix + "mSystemUiController: " + mSystemUiController)
        writer.println(prefix + "mActivityFlags: " + mActivityFlags)
        writer.println(prefix + "mForceInvisible: " + mForceInvisible)
    }

    companion object {
        const val INVISIBLE_BY_STATE_HANDLER = 1 shl 0
        const val INVISIBLE_BY_APP_TRANSITIONS = 1 shl 1
        const val INVISIBLE_BY_PENDING_FLAGS = 1 shl 2

        // This is not treated as invisibility flag, but adds as a hint for an incomplete
        // transition. When the wallpaper animation runs, it replaces this flag with a proper
        // invisibility flag, INVISIBLE_BY_PENDING_FLAGS only for the duration of that animation.
        const val PENDING_INVISIBLE_BY_WALLPAPER_ANIMATION = 1 shl 3

        private const val INVISIBLE_FLAGS =
            INVISIBLE_BY_STATE_HANDLER or INVISIBLE_BY_APP_TRANSITIONS or INVISIBLE_BY_PENDING_FLAGS
        const val STATE_HANDLER_INVISIBILITY_FLAGS =
            INVISIBLE_BY_STATE_HANDLER or PENDING_INVISIBLE_BY_WALLPAPER_ANIMATION
        const val INVISIBLE_ALL = INVISIBLE_FLAGS or PENDING_INVISIBLE_BY_WALLPAPER_ANIMATION

        private const val ACTIVITY_STATE_STARTED = 1 shl 0
        private const val ACTIVITY_STATE_RESUMED = 1 shl 1

        /**
         * State flag indicating if the user is active or the actitvity when to background as a
         * result of user action.
         */
        private const val ACTIVITY_STATE_USER_ACTIVE = 1 shl 2

        @JvmStatic
        @Suppress("UNCHECKED_CAST")
        fun <T : BaseActivity> fromContext(context: Context?): T {
            return when (context) {
                is BaseActivity -> context as T
                is ContextThemeWrapper -> fromContext((context as ContextWrapper).baseContext)
                else -> throw IllegalArgumentException("Cannot find BaseActivity in parent tree")
            }
        }
    }
}
