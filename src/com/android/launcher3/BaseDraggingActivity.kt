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

package com.android.launcher3

import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Bundle
import android.os.Process
import android.os.StrictMode
import android.util.Log
import android.view.ActionMode
import android.view.View
import android.widget.Toast
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.model.AppLaunchTracker
import com.android.launcher3.shortcuts.DeepShortcutManager
import com.android.launcher3.uioverrides.DisplayRotationListener
import com.android.launcher3.uioverrides.WallpaperColorInfo
import com.android.launcher3.util.PackageManagerHelper
import com.android.launcher3.util.Themes

/**
 * Extension of BaseActivity allowing support for drag-n-drop
 */
abstract class BaseDraggingActivity : BaseActivity(), WallpaperColorInfo.OnChangeListener {

    private var mCurrentActionMode: ActionMode? = null
    @JvmField
    protected var mIsSafeModeEnabled = false

    private var mOnStartCallback: OnStartCallback<*>? = null

    private var mThemeRes = R.style.AppTheme

    private lateinit var mRotationListener: DisplayRotationListener

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mIsSafeModeEnabled = packageManager.isSafeMode
        mRotationListener = DisplayRotationListener(this) { onDeviceRotationChanged() }

        // Update theme
        val wallpaperColorInfo = WallpaperColorInfo.getInstance(this)
        wallpaperColorInfo.addOnChangeListener(this)
        val themeRes = Themes.getActivityThemeRes(this)
        if (themeRes != mThemeRes) {
            mThemeRes = themeRes
            setTheme(themeRes)
        }
    }

    override fun onExtractedColorsChanged(wallpaperColorInfo: WallpaperColorInfo) {
        updateTheme()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateTheme()
    }

    private fun updateTheme() {
        if (mThemeRes != Themes.getActivityThemeRes(this)) {
            recreate()
        }
    }

    override fun onActionModeStarted(mode: ActionMode) {
        super.onActionModeStarted(mode)
        mCurrentActionMode = mode
    }

    override fun onActionModeFinished(mode: ActionMode) {
        super.onActionModeFinished(mode)
        mCurrentActionMode = null
    }

    override fun finishAutoCancelActionMode(): Boolean {
        val mode = mCurrentActionMode
        if (mode != null && AUTO_CANCEL_ACTION_MODE === mode.tag) {
            mode.finish()
            return true
        }
        return false
    }

    abstract fun <T : View?> getOverviewPanel(): T

    abstract val rootView: View

    open fun returnToHomescreen() {
        // no-op
    }

    fun getViewBounds(v: View): Rect {
        val pos = IntArray(2)
        v.getLocationOnScreen(pos)
        return Rect(pos[0], pos[1], pos[0] + v.width, pos[1] + v.height)
    }

    fun getActivityLaunchOptionsAsBundle(v: View): Bundle? {
        val activityOptions = getActivityLaunchOptions(v)
        return activityOptions?.toBundle()
    }

    abstract fun getActivityLaunchOptions(v: View): ActivityOptions?

    open fun startActivitySafely(
        v: View?, intent: Intent, item: ItemInfo?, sourceContainer: String?
    ): Boolean {
        if (mIsSafeModeEnabled && !PackageManagerHelper.isSystemApp(this, intent)) {
            Toast.makeText(this, R.string.safemode_shortcut_error, Toast.LENGTH_SHORT).show()
            return false
        }

        val optsBundle = if (v != null) getActivityLaunchOptionsAsBundle(v) else null
        val user = item?.user

        // Prepare intent
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (v != null) {
            intent.sourceBounds = getViewBounds(v)
        }
        try {
            val isShortcut = (item is WorkspaceItemInfo) &&
                    (item.itemType == Favorites.ITEM_TYPE_SHORTCUT ||
                            item.itemType == Favorites.ITEM_TYPE_DEEP_SHORTCUT) &&
                    !item.isPromise
            if (isShortcut) {
                // Shortcuts need some special checks due to legacy reasons.
                startShortcutIntentSafely(intent, optsBundle, item!!, sourceContainer)
            } else if (user == null || user == Process.myUserHandle()) {
                // Could be launching some bookkeeping activity
                startActivity(intent, optsBundle)
                AppLaunchTracker.INSTANCE.get(this).onStartApp(
                    intent.component, Process.myUserHandle(), sourceContainer)
            } else {
                LauncherAppsCompat.getInstance(this).startActivityForProfile(
                    intent.component, user, intent.sourceBounds, optsBundle)
                AppLaunchTracker.INSTANCE.get(this).onStartApp(
                    intent.component, user, sourceContainer)
            }
            return true
        } catch (e: NullPointerException) {
            onLaunchError(item, intent, e)
        } catch (e: ActivityNotFoundException) {
            onLaunchError(item, intent, e)
        } catch (e: SecurityException) {
            onLaunchError(item, intent, e)
        }
        return false
    }

    private fun onLaunchError(item: ItemInfo?, intent: Intent, e: Exception) {
        Toast.makeText(this, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
        Log.e(TAG, "Unable to launch. tag=$item intent=$intent", e)
    }

    private fun startShortcutIntentSafely(
        intent: Intent, optsBundle: Bundle?, info: ItemInfo, sourceContainer: String?
    ) {
        try {
            val oldPolicy = StrictMode.getVmPolicy()
            try {
                // Temporarily disable deathPenalty on all default checks. For eg, shortcuts
                // containing file Uri's would cause a crash as penaltyDeathOnFileUriExposure
                // is enabled by default on NYC.
                StrictMode.setVmPolicy(
                    StrictMode.VmPolicy.Builder().detectAll().penaltyLog().build())

                if (info.itemType == Favorites.ITEM_TYPE_DEEP_SHORTCUT) {
                    val id = (info as WorkspaceItemInfo).deepShortcutId!!
                    val packageName = intent.getPackage()
                    DeepShortcutManager.getInstance(this).startShortcut(
                        packageName!!, id, intent.sourceBounds, optsBundle, info.user)
                    AppLaunchTracker.INSTANCE.get(this).onStartShortcut(
                        packageName, id, info.user, sourceContainer)
                } else {
                    // Could be launching some bookkeeping activity
                    startActivity(intent, optsBundle)
                }
            } finally {
                StrictMode.setVmPolicy(oldPolicy)
            }
        } catch (e: SecurityException) {
            if (!onErrorStartingShortcut(intent, info)) {
                throw e
            }
        }
    }

    protected open fun onErrorStartingShortcut(intent: Intent, info: ItemInfo): Boolean = false

    override fun onStart() {
        super.onStart()

        val callback = mOnStartCallback
        if (callback != null) {
            @Suppress("UNCHECKED_CAST")
            (callback as OnStartCallback<BaseDraggingActivity>).onActivityStart(this)
            mOnStartCallback = null
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        WallpaperColorInfo.getInstance(this).removeOnChangeListener(this)
        mRotationListener.disable()
    }

    fun <T : BaseDraggingActivity> setOnStartCallback(callback: OnStartCallback<T>?) {
        mOnStartCallback = callback
    }

    protected open fun onDeviceProfileInitiated() {
        if (mDeviceProfile.isVerticalBarLayout) {
            mRotationListener.enable()
            mDeviceProfile.updateIsSeascape(this)
        } else {
            mRotationListener.disable()
        }
    }

    private fun onDeviceRotationChanged() {
        if (mDeviceProfile.updateIsSeascape(this)) {
            reapplyUi()
        }
    }

    abstract fun reapplyUi()

    /**
     * Callback for listening for onStart
     */
    fun interface OnStartCallback<T : BaseDraggingActivity> {
        fun onActivityStart(activity: T)
    }

    companion object {
        private const val TAG = "BaseDraggingActivity"

        // When starting an action mode, setting this tag will cause the action mode to be cancelled
        // automatically when user interacts with the launcher.
        @JvmField
        val AUTO_CANCEL_ACTION_MODE = Any()
    }
}
