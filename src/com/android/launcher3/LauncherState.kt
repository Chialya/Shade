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

import android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
import android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
import android.view.View.VISIBLE
import android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
import android.view.animation.Interpolator
import com.android.launcher3.anim.AnimatorSetBuilder
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_OVERVIEW_FADE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_OVERVIEW_SCALE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_OVERVIEW_TRANSLATE_X
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_WORKSPACE_FADE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_WORKSPACE_SCALE
import com.android.launcher3.anim.Interpolators.ACCEL
import com.android.launcher3.anim.Interpolators.ACCEL_2
import com.android.launcher3.anim.Interpolators.DEACCEL
import com.android.launcher3.anim.Interpolators.DEACCEL_1_7
import com.android.launcher3.anim.Interpolators.clampToProgress
import com.android.launcher3.states.RotationHelper.Companion.REQUEST_NONE
import com.android.launcher3.states.SpringLoadedState
import com.android.launcher3.testing.TestProtocol.ALL_APPS_STATE_ORDINAL
import com.android.launcher3.testing.TestProtocol.BACKGROUND_APP_STATE_ORDINAL
import com.android.launcher3.testing.TestProtocol.NORMAL_STATE_ORDINAL
import com.android.launcher3.testing.TestProtocol.OVERVIEW_PEEK_STATE_ORDINAL
import com.android.launcher3.testing.TestProtocol.OVERVIEW_STATE_ORDINAL
import com.android.launcher3.testing.TestProtocol.QUICK_SWITCH_STATE_ORDINAL
import com.android.launcher3.testing.TestProtocol.SPRING_LOADED_STATE_ORDINAL
import com.android.launcher3.uioverrides.UiFactory
import com.android.launcher3.uioverrides.states.AllAppsState
import com.android.launcher3.uioverrides.states.OverviewState

/**
 * Base state for various states used for the Launcher
 */
open class LauncherState(id: Int, transitionDuration: Int, flags: Int) {

    @JvmField val ordinal: Int = id

    /**
     * True if the state can be persisted across activity restarts.
     */
    @JvmField val disableRestore: Boolean = (flags and FLAG_DISABLE_RESTORE) != 0

    /**
     * True if workspace has multiple pages visible.
     */
    @JvmField val hasMultipleVisiblePages: Boolean = (flags and FLAG_MULTI_PAGE) != 0

    /**
     * Accessibility flag for workspace and its pages.
     * @see android.view.View.setImportantForAccessibility
     */
    @JvmField val workspaceAccessibilityFlag: Int =
        if ((flags and FLAG_DISABLE_ACCESSIBILITY) != 0)
            IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        else
            IMPORTANT_FOR_ACCESSIBILITY_AUTO

    /**
     * Properties related to state transition animation
     *
     * @see WorkspaceStateTransitionAnimation
     */
    @JvmField val hasWorkspacePageBackground: Boolean = (flags and FLAG_PAGE_BACKGROUNDS) != 0

    @JvmField val transitionDuration: Int = transitionDuration

    /**
     * True if the state allows workspace icons to be dragged.
     */
    @JvmField val workspaceIconsCanBeDragged: Boolean =
        (flags and FLAG_WORKSPACE_ICONS_CAN_BE_DRAGGED) != 0

    /**
     * True if the workspace pages should not be clipped relative to the workspace bounds
     * for this state.
     */
    @JvmField val disablePageClipping: Boolean = (flags and FLAG_DISABLE_PAGE_CLIPPING) != 0

    /**
     * True if launcher can not be directly interacted in this state;
     */
    @JvmField val disableInteraction: Boolean = (flags and FLAG_DISABLE_INTERACTION) != 0

    /**
     * True if the state has overview panel visible.
     */
    @JvmField val overviewUi: Boolean = (flags and FLAG_OVERVIEW_UI) != 0

    /**
     * True if the back button should be hidden when in this state (assuming no floating views are
     * open, launcher has window focus, etc).
     */
    @JvmField val hideBackButton: Boolean = (flags and FLAG_HIDE_BACK_BUTTON) != 0

    @JvmField val hasSysUiScrim: Boolean = (flags and FLAG_HAS_SYS_UI_SCRIM) != 0

    init {
        sAllStates[id] = this
    }

    open fun getWorkspaceScaleAndTranslation(launcher: Launcher): ScaleAndTranslation {
        return ScaleAndTranslation(1f, 0f, 0f)
    }

    open fun getHotseatScaleAndTranslation(launcher: Launcher): ScaleAndTranslation {
        // For most states, treat the hotseat as if it were part of the workspace.
        return getWorkspaceScaleAndTranslation(launcher)
    }

    open fun getOverviewScaleAndTranslation(launcher: Launcher): ScaleAndTranslation {
        return UiFactory.getOverviewScaleAndTranslationForNormalState(launcher)
    }

    open fun getOverviewFullscreenProgress(): Float {
        return 0f
    }

    open fun onStateEnabled(launcher: Launcher) {
        dispatchWindowStateChanged(launcher)
    }

    open fun onStateDisabled(launcher: Launcher) {}

    open fun getVisibleElements(launcher: Launcher): Int {
        if (launcher.deviceProfile.isVerticalBarLayout) {
            return HOTSEAT_ICONS or VERTICAL_SWIPE_INDICATOR
        }
        return HOTSEAT_ICONS or HOTSEAT_SEARCH_BOX or VERTICAL_SWIPE_INDICATOR
    }

    /**
     * Fraction shift in the vertical translation UI and related properties
     *
     * @see com.android.launcher3.allapps.AllAppsTransitionController
     */
    open fun getVerticalProgress(launcher: Launcher): Float {
        return 1f
    }

    open fun getWorkspaceScrimAlpha(launcher: Launcher): Float {
        return 0f
    }

    open fun getOverviewScrimAlpha(launcher: Launcher): Float {
        return 0f
    }

    open fun getDescription(launcher: Launcher): String? {
        return launcher.workspace.getCurrentPageDescription()
    }

    open fun getWorkspacePageAlphaProvider(launcher: Launcher): PageAlphaProvider {
        if (this !== NORMAL || !launcher.deviceProfile.shouldFadeAdjacentWorkspaceScreens()) {
            return DEFAULT_ALPHA_PROVIDER
        }
        val centerPage = launcher.workspace.nextPage
        return object : PageAlphaProvider(ACCEL_2) {
            override fun getPageAlpha(pageIndex: Int): Float {
                return if (pageIndex != centerPage) 0f else 1f
            }
        }
    }

    open fun getHistoryForState(previousState: LauncherState): LauncherState {
        // No history is supported
        return NORMAL
    }

    /**
     * Called when the start transition ends and the user settles on this particular state.
     */
    open fun onStateTransitionEnd(launcher: Launcher) {
        if (this === NORMAL) {
            // Clear any rotation locks when going to normal state
            launcher.rotationHelper.setCurrentStateRequest(REQUEST_NONE)
        }
    }

    open fun onBackPressed(launcher: Launcher) {
        if (this !== NORMAL) {
            val lsm = launcher.stateManager
            val lastState = lsm.lastState
            lsm.goToState(lastState)
        }
    }

    /**
     * Prepares for a non-user controlled animation from fromState to this state. Preparations
     * include:
     * - Setting interpolators for various animations included in the state transition.
     * - Setting some start values (e.g. scale) for views that are hidden but about to be shown.
     */
    open fun prepareForAtomicAnimation(
        launcher: Launcher, fromState: LauncherState,
        builder: AnimatorSetBuilder
    ) {
        if (this === NORMAL && fromState === OVERVIEW) {
            builder.setInterpolator(ANIM_WORKSPACE_SCALE, DEACCEL)
            builder.setInterpolator(ANIM_WORKSPACE_FADE, ACCEL)
            builder.setInterpolator(ANIM_OVERVIEW_SCALE, clampToProgress(ACCEL, 0f, 0.9f))
            builder.setInterpolator(ANIM_OVERVIEW_TRANSLATE_X, ACCEL)
            builder.setInterpolator(ANIM_OVERVIEW_FADE, DEACCEL_1_7)
            val workspace = launcher.workspace

            // Start from a higher workspace scale, but only if we're invisible so we don't jump.
            var isWorkspaceVisible = workspace.visibility == VISIBLE
            if (isWorkspaceVisible) {
                val currentChild = workspace.getChildAt(workspace.currentPage) as CellLayout
                isWorkspaceVisible = currentChild.visibility == VISIBLE &&
                        currentChild.shortcutsAndWidgets.alpha > 0
            }
            if (!isWorkspaceVisible) {
                workspace.scaleX = 0.92f
                workspace.scaleY = 0.92f
            }
            val hotseat = launcher.hotseat
            val isHotseatVisible = hotseat.visibility == VISIBLE && hotseat.alpha > 0
            if (!isHotseatVisible) {
                hotseat.scaleX = 0.92f
                hotseat.scaleY = 0.92f
            }
        } else if (this === NORMAL && fromState === OVERVIEW_PEEK) {
            // Keep fully visible until the very end (when overview is offscreen) to make invisible.
            builder.setInterpolator(ANIM_OVERVIEW_FADE) { t -> if (t < 1) 0f else 1f }
        }
    }

    abstract class PageAlphaProvider(@JvmField val interpolator: Interpolator) {

        abstract fun getPageAlpha(pageIndex: Int): Float
    }

    open class ScaleAndTranslation(
        @JvmField var scale: Float,
        @JvmField var translationX: Float,
        @JvmField var translationY: Float
    )

    companion object {
        /**
         * Set of elements indicating various workspace elements which change visibility across states
         * Note that workspace is not included here as in that case, we animate individual pages
         */
        const val NONE = 0
        const val HOTSEAT_ICONS = 1 shl 0
        const val HOTSEAT_SEARCH_BOX = 1 shl 1
        const val ALL_APPS_HEADER = 1 shl 2
        const val ALL_APPS_HEADER_EXTRA = 1 shl 3 // e.g. app predictions
        const val ALL_APPS_CONTENT = 1 shl 4
        const val VERTICAL_SWIPE_INDICATOR = 1 shl 5
        const val RECENTS_CLEAR_ALL_BUTTON = 1 shl 6

        const val FLAG_MULTI_PAGE = 1 shl 0
        const val FLAG_DISABLE_ACCESSIBILITY = 1 shl 1
        const val FLAG_DISABLE_RESTORE = 1 shl 2
        const val FLAG_WORKSPACE_ICONS_CAN_BE_DRAGGED = 1 shl 3
        const val FLAG_DISABLE_PAGE_CLIPPING = 1 shl 4
        const val FLAG_PAGE_BACKGROUNDS = 1 shl 5
        const val FLAG_DISABLE_INTERACTION = 1 shl 6
        const val FLAG_OVERVIEW_UI = 1 shl 7
        const val FLAG_HIDE_BACK_BUTTON = 1 shl 8
        const val FLAG_HAS_SYS_UI_SCRIM = 1 shl 9

        // Must be created before any state, since each state registers itself here.
        private val sAllStates = arrayOfNulls<LauncherState>(7)

        @JvmField
        val DEFAULT_ALPHA_PROVIDER: PageAlphaProvider = object : PageAlphaProvider(ACCEL_2) {
            override fun getPageAlpha(pageIndex: Int): Float {
                return 1f
            }
        }

        /**
         * TODO: Create a separate class for NORMAL state.
         */
        @JvmField
        val NORMAL = LauncherState(
            NORMAL_STATE_ORDINAL, 0,
            FLAG_DISABLE_RESTORE or FLAG_WORKSPACE_ICONS_CAN_BE_DRAGGED or FLAG_HIDE_BACK_BUTTON or
                    FLAG_HAS_SYS_UI_SCRIM
        )

        /**
         * Various Launcher states arranged in the increasing order of UI layers
         */
        @JvmField
        val SPRING_LOADED: LauncherState = SpringLoadedState(SPRING_LOADED_STATE_ORDINAL)
        @JvmField
        val ALL_APPS: LauncherState = AllAppsState(ALL_APPS_STATE_ORDINAL)
        @JvmField
        val OVERVIEW: LauncherState = OverviewState(OVERVIEW_STATE_ORDINAL)
        @JvmField
        val OVERVIEW_PEEK: LauncherState = OverviewState.newPeekState(OVERVIEW_PEEK_STATE_ORDINAL)
        @JvmField
        val QUICK_SWITCH: LauncherState = OverviewState.newSwitchState(QUICK_SWITCH_STATE_ORDINAL)
        @JvmField
        val BACKGROUND_APP: LauncherState =
            OverviewState.newBackgroundState(BACKGROUND_APP_STATE_ORDINAL)

        @JvmStatic
        fun values(): Array<LauncherState> {
            @Suppress("UNCHECKED_CAST")
            return sAllStates.copyOf() as Array<LauncherState>
        }

        @JvmStatic
        protected fun dispatchWindowStateChanged(launcher: Launcher) {
            launcher.window.decorView.sendAccessibilityEvent(TYPE_WINDOW_STATE_CHANGED)
        }
    }
}
