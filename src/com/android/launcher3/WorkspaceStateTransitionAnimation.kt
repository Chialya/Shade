/*
 * Copyright (C) 2015 The Android Open Source Project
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

import android.view.View
import com.android.launcher3.LauncherAnimUtils.DRAWABLE_ALPHA
import com.android.launcher3.LauncherAnimUtils.SCALE_PROPERTY
import com.android.launcher3.LauncherState.Companion.HOTSEAT_ICONS
import com.android.launcher3.LauncherState.PageAlphaProvider
import com.android.launcher3.LauncherStateManager.AnimationConfig
import com.android.launcher3.anim.AnimatorSetBuilder
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_HOTSEAT_SCALE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_HOTSEAT_TRANSLATE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_WORKSPACE_FADE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_WORKSPACE_SCALE
import com.android.launcher3.anim.AnimatorSetBuilder.Companion.ANIM_WORKSPACE_TRANSLATE
import com.android.launcher3.anim.Interpolators.LINEAR
import com.android.launcher3.anim.Interpolators.ZOOM_OUT
import com.android.launcher3.anim.PropertySetter
import com.android.launcher3.anim.PropertySetter.Companion.NO_ANIM_PROPERTY_SETTER
import com.android.launcher3.graphics.Scrim.Companion.SCRIM_PROGRESS
import com.android.launcher3.graphics.WorkspaceAndHotseatScrim.Companion.SYSUI_PROGRESS

/**
 * Manages the animations between each of the workspace states.
 */
class WorkspaceStateTransitionAnimation(
    private val mLauncher: Launcher,
    private val mWorkspace: Workspace
) {

    var finalScale = 0f
        private set

    fun setState(toState: LauncherState) {
        setWorkspaceProperty(
            toState, NO_ANIM_PROPERTY_SETTER, AnimatorSetBuilder(),
            AnimationConfig()
        )
    }

    fun setStateWithAnimation(
        toState: LauncherState, builder: AnimatorSetBuilder,
        config: AnimationConfig
    ) {
        setWorkspaceProperty(toState, config.getPropertySetter(builder), builder, config)
    }

    /**
     * Starts a transition animation for the workspace.
     */
    private fun setWorkspaceProperty(
        state: LauncherState, propertySetter: PropertySetter,
        builder: AnimatorSetBuilder, config: AnimationConfig
    ) {
        val scaleAndTranslation = state.getWorkspaceScaleAndTranslation(mLauncher)
        val hotseatScaleAndTranslation = state.getHotseatScaleAndTranslation(mLauncher)
        finalScale = scaleAndTranslation.scale
        val pageAlphaProvider = state.getWorkspacePageAlphaProvider(mLauncher)
        val childCount = mWorkspace.childCount
        for (i in 0 until childCount) {
            applyChildState(
                state, mWorkspace.getChildAt(i) as CellLayout, i, pageAlphaProvider,
                propertySetter, builder, config
            )
        }

        val elements = state.getVisibleElements(mLauncher)
        val fadeInterpolator = builder.getInterpolator(
            ANIM_WORKSPACE_FADE,
            pageAlphaProvider.interpolator
        )
        val playAtomicComponent = config.playAtomicOverviewScaleComponent()
        val hotseat = mWorkspace.getHotseat()
        if (playAtomicComponent) {
            val scaleInterpolator = builder.getInterpolator(ANIM_WORKSPACE_SCALE, ZOOM_OUT)
            propertySetter.setFloat(mWorkspace, SCALE_PROPERTY, finalScale, scaleInterpolator)

            if (!hotseat.rotationMode.isTransposed) {
                // Set the hotseat's pivot point to match the workspace's, so that it scales
                // together. Since both hotseat and workspace can move, transform the point
                // manually instead of using dragLayer.getDescendantCoordRelativeToSelf and
                // related methods.
                hotseat.pivotY = mWorkspace.pivotY + mWorkspace.top - hotseat.top
                hotseat.pivotX = mWorkspace.pivotX + mWorkspace.left - hotseat.left
            }
            val hotseatScale = hotseatScaleAndTranslation.scale
            val hotseatScaleInterpolator = builder.getInterpolator(
                ANIM_HOTSEAT_SCALE,
                scaleInterpolator
            )
            propertySetter.setFloat(
                hotseat, SCALE_PROPERTY, hotseatScale,
                hotseatScaleInterpolator
            )

            val hotseatIconsAlpha = if ((elements and HOTSEAT_ICONS) != 0) 1f else 0f
            propertySetter.setViewAlpha(hotseat, hotseatIconsAlpha, fadeInterpolator)
            propertySetter.setViewAlpha(
                mLauncher.workspace.pageIndicator,
                hotseatIconsAlpha, fadeInterpolator
            )
        }

        if (!config.playNonAtomicComponent()) {
            // Only the alpha and scale, handled above, are included in the atomic animation.
            return
        }

        val translationInterpolator = if (!playAtomicComponent)
            LINEAR
        else
            builder.getInterpolator(ANIM_WORKSPACE_TRANSLATE, ZOOM_OUT)
        propertySetter.setFloat(
            mWorkspace, View.TRANSLATION_X,
            scaleAndTranslation.translationX, translationInterpolator
        )
        propertySetter.setFloat(
            mWorkspace, View.TRANSLATION_Y,
            scaleAndTranslation.translationY, translationInterpolator
        )

        val hotseatTranslationInterpolator = builder.getInterpolator(
            ANIM_HOTSEAT_TRANSLATE, translationInterpolator
        )
        propertySetter.setFloat(
            hotseat, View.TRANSLATION_Y,
            hotseatScaleAndTranslation.translationY, hotseatTranslationInterpolator
        )
        propertySetter.setFloat(
            mWorkspace.pageIndicator, View.TRANSLATION_Y,
            hotseatScaleAndTranslation.translationY, hotseatTranslationInterpolator
        )

        setScrim(propertySetter, state)
    }

    fun setScrim(propertySetter: PropertySetter, state: LauncherState) {
        val scrim = mLauncher.dragLayer.scrim
        propertySetter.setFloat(
            scrim, SCRIM_PROGRESS, state.getWorkspaceScrimAlpha(mLauncher),
            LINEAR
        )
        propertySetter.setFloat(scrim, SYSUI_PROGRESS, if (state.hasSysUiScrim) 1f else 0f, LINEAR)
    }

    fun applyChildState(state: LauncherState, cl: CellLayout, childIndex: Int) {
        applyChildState(
            state, cl, childIndex, state.getWorkspacePageAlphaProvider(mLauncher),
            NO_ANIM_PROPERTY_SETTER, AnimatorSetBuilder(), AnimationConfig()
        )
    }

    private fun applyChildState(
        state: LauncherState, cl: CellLayout, childIndex: Int,
        pageAlphaProvider: PageAlphaProvider, propertySetter: PropertySetter,
        builder: AnimatorSetBuilder, config: AnimationConfig
    ) {
        val pageAlpha = pageAlphaProvider.getPageAlpha(childIndex)
        val drawableAlpha =
            Math.round(pageAlpha * (if (state.hasWorkspacePageBackground) 255 else 0))

        if (config.playNonAtomicComponent()) {
            propertySetter.setInt(
                cl.getScrimBackground(),
                DRAWABLE_ALPHA, drawableAlpha, ZOOM_OUT
            )
        }
        if (config.playAtomicOverviewScaleComponent()) {
            val fadeInterpolator = builder.getInterpolator(
                ANIM_WORKSPACE_FADE,
                pageAlphaProvider.interpolator
            )
            propertySetter.setFloat(
                cl.shortcutsAndWidgets, View.ALPHA,
                pageAlpha, fadeInterpolator
            )
        }
    }
}
