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

package com.android.launcher3.uioverrides

import android.app.Activity
import android.app.Person
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.ShortcutInfo
import android.os.Bundle
import android.os.CancellationSignal
import android.view.View
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.AbstractFloatingView.Companion.TYPE_ALL
import com.android.launcher3.AbstractFloatingView.Companion.TYPE_HIDE_BACK_BUTTON
import com.android.launcher3.DeviceProfile
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState
import com.android.launcher3.LauncherState.ScaleAndTranslation
import com.android.launcher3.LauncherStateManager.StateHandler
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.allapps.DiscoveryBounce.Companion.HOME_BOUNCE_SEEN
import com.android.launcher3.allapps.DiscoveryBounce.Companion.SHELF_BOUNCE_SEEN
import com.android.launcher3.graphics.RotationMode
import amirz.shade.hidden.HiddenAppsDrawerState
import java.io.PrintWriter

@Suppress("UNUSED_PARAMETER")
object UiFactory : RecentsUiFactory() {

    @JvmStatic
    fun enableLiveUIChanges(l: Launcher?): Runnable? = null

    @JvmStatic
    fun getStateHandler(launcher: Launcher): Array<StateHandler> = arrayOf(
        launcher.allAppsController,
        launcher.workspace,
        launcher.findViewById<View>(R.id.scrim_view) as StateHandler
    )

    @JvmStatic
    fun resetOverview(launcher: Launcher?) {}

    @JvmStatic
    fun onLauncherStateOrFocusChanged(launcher: Launcher?) {
        updateDisallowBackGesture(launcher)
    }

    @JvmStatic
    fun onCreate(launcher: Launcher) {
        launcher.sharedPrefs.edit()
            .putBoolean(HOME_BOUNCE_SEEN, true)
            .putBoolean(SHELF_BOUNCE_SEEN, true)
            .apply()
    }

    @JvmStatic
    fun onStart(launcher: Launcher?) {}

    @JvmStatic
    fun onEnterAnimationComplete(context: Context?) {}

    @JvmStatic
    fun onLauncherStateOrResumeChanged(launcher: Launcher) {
        if (launcher.stateManager.state === LauncherState.NORMAL &&
                launcher.allAppsController.progress == 1f) {
            HiddenAppsDrawerState.getInstance(launcher).isRevealed = false
        }
        updateDisallowBackGesture(launcher)
    }

    private fun updateDisallowBackGesture(launcher: Launcher?) {
        var shouldBackButtonBeHidden = launcher != null &&
                launcher.stateManager.state.hideBackButton &&
                launcher.hasWindowFocus()
        if (shouldBackButtonBeHidden) {
            // Show the back button if there is a floating view visible.
            shouldBackButtonBeHidden = AbstractFloatingView.getTopOpenViewWithType(launcher!!,
                TYPE_ALL and TYPE_HIDE_BACK_BUTTON.inv()) == null
        }
        if (launcher != null && launcher.dragLayerOrNull != null) {
            launcher.rootView.setDisallowBackGesture(shouldBackButtonBeHidden)
        }
    }

    @JvmStatic
    fun onTrimMemory(launcher: Launcher?, level: Int) {}

    @JvmStatic
    fun useFadeOutAnimationForLauncherStart(
        launcher: Launcher?,
        cancellationSignal: CancellationSignal?
    ) {}

    @JvmStatic
    fun dumpActivity(activity: Activity?, writer: PrintWriter?): Boolean = false

    @JvmStatic
    fun setBackButtonAlpha(launcher: Launcher?, alpha: Float, animate: Boolean) {}

    @JvmStatic
    fun getOverviewScaleAndTranslationForNormalState(l: Launcher?): ScaleAndTranslation =
        ScaleAndTranslation(1.1f, 0f, 0f)

    @JvmStatic
    fun getRotationMode(dp: DeviceProfile?): RotationMode = RotationMode.NORMAL

    @JvmStatic
    fun startIntentSenderForResult(
        activity: Activity?,
        intent: IntentSender?,
        requestCode: Int,
        fillInIntent: Intent?,
        flagsMask: Int,
        flagsValues: Int,
        extraFlags: Int,
        options: Bundle?
    ): Boolean = false

    @JvmStatic
    fun startActivityForResult(
        activity: Activity?,
        intent: Intent?,
        requestCode: Int,
        options: Bundle?
    ): Boolean = false

    @JvmStatic
    fun resetPendingActivityResults(launcher: Launcher?, requestCode: Int) {}

    @JvmStatic
    fun clearSwipeSharedState(finishAnimation: Boolean) {}

    @JvmStatic
    fun getPersons(si: ShortcutInfo?): Array<Person> = Utilities.EMPTY_PERSON_ARRAY
}
