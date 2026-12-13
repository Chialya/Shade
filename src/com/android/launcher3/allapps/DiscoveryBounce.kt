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

import android.animation.Animator
import android.animation.AnimatorInflater
import android.animation.AnimatorListenerAdapter
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState
import com.android.launcher3.LauncherState.Companion.NORMAL
import com.android.launcher3.LauncherState.Companion.OVERVIEW
import com.android.launcher3.LauncherStateManager.StateListener
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.states.InternalStateHandler

/**
 * Abstract base class of floating view responsible for showing discovery bounce animation
 */
class DiscoveryBounce(launcher: Launcher, delta: Float) : AbstractFloatingView(launcher, null) {

    private val mLauncher: Launcher = launcher
    private val mDiscoBounceAnimation: Animator

    private val mStateListener: StateListener = object : StateListener {
        override fun onStateTransitionStart(toState: LauncherState) {
            handleClose(false)
        }

        override fun onStateTransitionComplete(finalState: LauncherState) {}
    }

    init {
        val controller = mLauncher.allAppsController

        mDiscoBounceAnimation =
            AnimatorInflater.loadAnimator(launcher, R.animator.discovery_bounce)
        mDiscoBounceAnimation.setTarget(VerticalProgressWrapper(controller, delta))
        mDiscoBounceAnimation.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                handleClose(false)
            }
        })
        mDiscoBounceAnimation.addListener(controller.progressAnimatorListener)
        launcher.stateManager.addStateListener(mStateListener)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mDiscoBounceAnimation.start()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (mDiscoBounceAnimation.isRunning) {
            mDiscoBounceAnimation.end()
        }
    }

    override fun onBackPressed(): Boolean {
        super.onBackPressed()
        // Go back to the previous state (from a user's perspective this floating view isn't
        // something to go back from).
        return false
    }

    override fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean {
        handleClose(false)
        return false
    }

    override fun handleClose(animate: Boolean) {
        if (mIsOpen) {
            mIsOpen = false
            mLauncher.dragLayer.removeView(this)
            // Reset the all-apps progress to what ever it was previously.
            mLauncher.allAppsController.progress = mLauncher.stateManager
                .state.getVerticalProgress(mLauncher)
            mLauncher.stateManager.removeStateListener(mStateListener)
        }
    }

    override fun isOfType(type: Int): Boolean {
        return (type and TYPE_DISCOVERY_BOUNCE) != 0
    }

    private fun show() {
        mIsOpen = true
        mLauncher.dragLayer.addView(this)
    }

    /**
     * A wrapper around [AllAppsTransitionController] allowing a fixed shift in the value.
     */
    class VerticalProgressWrapper internal constructor(
        private val mController: AllAppsTransitionController,
        private val mDelta: Float
    ) {
        var progress: Float
            get() = mController.progress + mDelta
            set(progress) {
                mController.progress = progress - mDelta
            }
    }

    companion object {

        private const val DELAY_MS: Long = 450

        const val HOME_BOUNCE_SEEN = "launcher.apps_view_shown"
        const val SHELF_BOUNCE_SEEN = "launcher.shelf_bounce_seen"
        const val HOME_BOUNCE_COUNT = "launcher.home_bounce_count"
        const val SHELF_BOUNCE_COUNT = "launcher.shelf_bounce_count"

        const val BOUNCE_MAX_COUNT = 3

        @JvmStatic
        fun showForHomeIfNeeded(launcher: Launcher) {
            showForHomeIfNeeded(launcher, true)
        }

        private fun showForHomeIfNeeded(launcher: Launcher, withDelay: Boolean) {
            if (!launcher.isInState(NORMAL)
                || (launcher.sharedPrefs.getBoolean(HOME_BOUNCE_SEEN, false)
                        && !shouldShowForWorkProfile(launcher))
                || getTopOpenView(launcher) != null
                || UserManagerCompat.getInstance(launcher).isDemoUser()
                || Utilities.IS_RUNNING_IN_TEST_HARNESS) {
                return
            }

            if (withDelay) {
                Handler(Looper.getMainLooper()).postDelayed(
                    { showForHomeIfNeeded(launcher, false) }, DELAY_MS)
                return
            }
            incrementHomeBounceCount(launcher)

            DiscoveryBounce(launcher, 0f).show()
        }

        @JvmStatic
        fun showForOverviewIfNeeded(launcher: Launcher) {
            showForOverviewIfNeeded(launcher, true)
        }

        private fun showForOverviewIfNeeded(launcher: Launcher, withDelay: Boolean) {
            if (!launcher.isInState(OVERVIEW)
                || !launcher.hasBeenResumed()
                || launcher.isForceInvisible
                || launcher.deviceProfile.isVerticalBarLayout
                || (launcher.sharedPrefs.getBoolean(SHELF_BOUNCE_SEEN, false)
                        && !shouldShowForWorkProfile(launcher))
                || UserManagerCompat.getInstance(launcher).isDemoUser()
                || Utilities.IS_RUNNING_IN_TEST_HARNESS) {
                return
            }

            if (withDelay) {
                Handler(Looper.getMainLooper()).postDelayed(
                    { showForOverviewIfNeeded(launcher, false) }, DELAY_MS)
                return
            } else if (InternalStateHandler.hasPending()
                || getTopOpenView(launcher) != null) {
                // TODO: Move these checks to the top and call this method after invalidate handler.
                return
            }
            incrementShelfBounceCount(launcher)

            DiscoveryBounce(launcher, (1 - OVERVIEW.getVerticalProgress(launcher))).show()
        }

        private fun shouldShowForWorkProfile(launcher: Launcher): Boolean {
            return !launcher.sharedPrefs.getBoolean(
                PersonalWorkSlidingTabStrip.KEY_SHOWED_PEEK_WORK_TAB, false)
                    && UserManagerCompat.getInstance(launcher).hasWorkProfile()
        }

        private fun incrementShelfBounceCount(launcher: Launcher) {
            val sharedPrefs = launcher.sharedPrefs
            val count = sharedPrefs.getInt(SHELF_BOUNCE_COUNT, 0)
            if (count > BOUNCE_MAX_COUNT) {
                return
            }
            sharedPrefs.edit().putInt(SHELF_BOUNCE_COUNT, count + 1).apply()
        }

        private fun incrementHomeBounceCount(launcher: Launcher) {
            val sharedPrefs = launcher.sharedPrefs
            val count = sharedPrefs.getInt(HOME_BOUNCE_COUNT, 0)
            if (count > BOUNCE_MAX_COUNT) {
                return
            }
            sharedPrefs.edit().putInt(HOME_BOUNCE_COUNT, count + 1).apply()
        }
    }
}
