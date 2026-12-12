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

package com.android.launcher3.uioverrides.states

import android.graphics.Rect
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAnimUtils.OVERVIEW_TRANSITION_MS
import com.android.launcher3.LauncherState
import com.android.launcher3.R
import com.android.launcher3.anim.AnimatorSetBuilder
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_OVERVIEW_FADE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_OVERVIEW_SCALE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_OVERVIEW_TRANSLATE_X
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_OVERVIEW_TRANSLATE_Y
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_WORKSPACE_FADE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_WORKSPACE_SCALE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_WORKSPACE_TRANSLATE
import com.android.launcher3.anim.Interpolators.ACCEL
import com.android.launcher3.anim.Interpolators.DEACCEL_2
import com.android.launcher3.anim.Interpolators.OVERSHOOT_1_2
import com.android.launcher3.anim.Interpolators.OVERSHOOT_1_7
import com.android.launcher3.states.RotationHelper.Companion.REQUEST_ROTATE
import com.android.quickstep.util.LayoutUtils
import kotlin.math.min

/**
 * Definition for overview state
 */
open class OverviewState protected constructor(
    id: Int,
    transitionDuration: Int,
    stateFlags: Int
) : LauncherState(id, transitionDuration, stateFlags) {

    constructor(id: Int) : this(id, OVERVIEW_TRANSITION_MS,
        FLAG_WORKSPACE_ICONS_CAN_BE_DRAGGED or FLAG_DISABLE_RESTORE or FLAG_OVERVIEW_UI or
                FLAG_DISABLE_ACCESSIBILITY)

    override fun getWorkspaceScaleAndTranslation(launcher: Launcher): ScaleAndTranslation {
        val workspace = launcher.workspace
        val workspacePage = workspace.getPageAt(workspace.currentPage)
        val workspacePageWidth = if (workspacePage != null && workspacePage.width != 0) {
            workspacePage.width.toFloat()
        } else {
            launcher.deviceProfile.availableWidthPx.toFloat()
        }
        LayoutUtils.calculateLauncherTaskSize(launcher, launcher.deviceProfile, sTempRect)
        val scale = sTempRect.width().toFloat() / workspacePageWidth
        val parallaxFactor = 0.5f
        return ScaleAndTranslation(scale, 0f, -getDefaultSwipeHeight(launcher) * parallaxFactor)
    }

    override fun getHotseatScaleAndTranslation(launcher: Launcher): ScaleAndTranslation {
        if ((getVisibleElements(launcher) and HOTSEAT_ICONS) != 0) {
            val dp = launcher.deviceProfile
            if (dp.allAppsIconSizePx >= dp.iconSizePx) {
                return ScaleAndTranslation(1f, 0f, 0f)
            } else {
                val scale = dp.allAppsIconSizePx.toFloat() / dp.iconSizePx
                // Distance between the screen center (which is the pivotY for hotseat) and the
                // bottom of the hotseat (which we want to preserve)
                val distanceFromBottom = (dp.heightPx / 2 - dp.hotseatBarBottomPaddingPx).toFloat()
                // On scaling, the bottom edge is moved closer to the pivotY. We move the
                // hotseat back down so that the bottom edge's position is preserved.
                val translationY = distanceFromBottom * (1 - scale)
                return ScaleAndTranslation(scale, 0f, translationY)
            }
        }
        return getWorkspaceScaleAndTranslation(launcher)
    }

    override fun getOverviewScaleAndTranslation(launcher: Launcher): ScaleAndTranslation =
        ScaleAndTranslation(1f, 0f, 0f)

    override fun onStateEnabled(launcher: Launcher) {
        AbstractFloatingView.closeAllOpenViews(launcher)
    }

    override fun onStateTransitionEnd(launcher: Launcher) {
        launcher.rotationHelper.setCurrentStateRequest(REQUEST_ROTATE)
    }

    override fun getWorkspacePageAlphaProvider(launcher: Launcher): PageAlphaProvider =
        object : PageAlphaProvider(DEACCEL_2) {
            override fun getPageAlpha(pageIndex: Int): Float = 0f
        }

    override fun getVisibleElements(launcher: Launcher): Int = 0

    override fun getOverviewScrimAlpha(launcher: Launcher): Float = 0f

    override fun getVerticalProgress(launcher: Launcher): Float {
        /*
        if ((getVisibleElements(launcher) & ALL_APPS_HEADER_EXTRA) == 0) {
            // We have no all apps content, so we're still at the fully down progress.
            return super.getVerticalProgress(launcher);
        }
        return getDefaultVerticalProgress(launcher);
         */
        return min(1f, launcher.allAppsController.progress + 0.02f)
    }

    override fun getDescription(launcher: Launcher): String =
        launcher.getString(R.string.accessibility_desc_recent_apps)

    override fun prepareForAtomicAnimation(
        launcher: Launcher,
        fromState: LauncherState,
        builder: AnimatorSetBuilder
    ) {
        if (fromState === NORMAL && this === OVERVIEW) {
            builder.setInterpolator(ANIM_WORKSPACE_SCALE, ACCEL)
            builder.setInterpolator(ANIM_WORKSPACE_TRANSLATE, ACCEL)
            builder.setInterpolator(ANIM_WORKSPACE_FADE, OVERSHOOT_1_2)
            builder.setInterpolator(ANIM_OVERVIEW_SCALE, OVERSHOOT_1_2)
            builder.setInterpolator(ANIM_OVERVIEW_TRANSLATE_X, OVERSHOOT_1_7)
            builder.setInterpolator(ANIM_OVERVIEW_TRANSLATE_Y, OVERSHOOT_1_7)
            builder.setInterpolator(ANIM_OVERVIEW_FADE, OVERSHOOT_1_2)
        }
    }

    companion object {
        @JvmStatic
        protected val sTempRect = Rect()

        @JvmStatic
        fun getDefaultVerticalProgress(launcher: Launcher): Float =
            1 - (getDefaultSwipeHeight(launcher) / launcher.allAppsController.shiftRange)

        @JvmStatic
        fun getDefaultSwipeHeight(launcher: Launcher): Float =
            LayoutUtils.getDefaultSwipeHeight(launcher, launcher.deviceProfile)

        @JvmStatic
        fun newBackgroundState(id: Int): OverviewState = OverviewState(id)

        @JvmStatic
        fun newPeekState(id: Int): OverviewState = OverviewState(id)

        @JvmStatic
        fun newSwitchState(id: Int): OverviewState = OverviewState(id)
    }
}
