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

import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAnimUtils.ALL_APPS_TRANSITION_MS
import com.android.launcher3.LauncherState
import com.android.launcher3.anim.Interpolators.DEACCEL_2
import amirz.shade.search.AllAppsQsb

/**
 * Definition for AllApps state
 */
class AllAppsState(id: Int) :
    LauncherState(id, ALL_APPS_TRANSITION_MS, FLAG_DISABLE_ACCESSIBILITY) {

    override fun onStateEnabled(launcher: Launcher) {
        AbstractFloatingView.closeAllOpenViews(launcher)
        dispatchWindowStateChanged(launcher)
        val search = launcher.appsView.searchView as AllAppsQsb
        search.showKeyboardOnSearchRequest()
    }

    override fun getDescription(launcher: Launcher): String = launcher.appsView.description

    override fun getVerticalProgress(launcher: Launcher): Float = 0f

    override fun getWorkspaceScaleAndTranslation(launcher: Launcher): ScaleAndTranslation {
        val scaleAndTranslation = OVERVIEW.getWorkspaceScaleAndTranslation(launcher)
        val normalScale = 1f
        // Scale down halfway to where we'd be in overview, to prepare for a potential pause.
        scaleAndTranslation.scale = (scaleAndTranslation.scale + normalScale) / 2
        return scaleAndTranslation
    }

    override fun getWorkspacePageAlphaProvider(launcher: Launcher): PageAlphaProvider =
        PAGE_ALPHA_PROVIDER

    override fun getVisibleElements(launcher: Launcher): Int =
        ALL_APPS_HEADER or ALL_APPS_HEADER_EXTRA or ALL_APPS_CONTENT

    override fun getOverviewScaleAndTranslation(launcher: Launcher): ScaleAndTranslation {
        val slightParallax = -launcher.deviceProfile.allAppsCellHeightPx * 0.3f
        return ScaleAndTranslation(0.9f, 0f, slightParallax)
    }

    override fun getHistoryForState(previousState: LauncherState): LauncherState =
        if (previousState === OVERVIEW) OVERVIEW else NORMAL

    private companion object {
        val PAGE_ALPHA_PROVIDER = object : PageAlphaProvider(DEACCEL_2) {
            override fun getPageAlpha(pageIndex: Int): Float = 0f
        }
    }
}
