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

package amirz.shade.customization

import android.annotation.SuppressLint
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.graphics.PathParser
import androidx.preference.ListPreference
import androidx.preference.Preference
import com.android.launcher3.LauncherAppState
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.icons.AdaptiveIconCompat
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import amirz.shade.ShadeRestarter

/**
 * Utility class to override shape of [android.graphics.drawable.AdaptiveIconDrawable].
 */
object IconShapeOverride {
    private const val TAG = "IconShapeOverride"

    const val KEY_ICON_SHAPE = "pref_override_icon_shape"

    // Time to wait before killing the process this ensures that the progress bar is visible for
    // sufficient time so that there is no flicker.
    private const val PROCESS_KILL_DELAY_MS = 1000L

    private var sPrefs: SharedPreferences? = null
    private var sMaskString: String? = null

    @SuppressLint("RestrictedApi")
    @JvmStatic
    fun apply(context: Context) {
        ShadeRestarter.cancelRestart(context)
        val prefs = sPrefs ?: Utilities.getPrefs(context).also { sPrefs = it }
        val maskString = prefs.getString(KEY_ICON_SHAPE,
            context.getString(R.string.icon_shape_override_path_circle))
        if (sMaskString != maskString) {
            sMaskString = maskString
            AdaptiveIconCompat.setMask(if (maskString.isNullOrEmpty()) null
            else PathParser.createPathFromPathData(maskString))
        }
    }

    @JvmStatic
    fun curveTheme(ctx: Context): Int {
        val map = HashMap<String, Int>()
        map(ctx, map, R.string.icon_shape_override_path_square, R.style.Curvature_Square)
        map(ctx, map, R.string.icon_shape_override_path_rounded_square, R.style.Curvature_RoundedSquare)
        map(ctx, map, R.string.icon_shape_override_path_squircle, R.style.Curvature_Squircle)
        map(ctx, map, R.string.icon_shape_override_path_circle, R.style.Curvature_Circle)
        map(ctx, map, R.string.icon_shape_override_path_teardrop, R.style.Curvature_Circle)
        map(ctx, map, R.string.icon_shape_override_path_cylinder, R.style.Curvature_Circle)
        return map[sMaskString] ?: R.style.Curvature
    }

    private fun map(context: Context, map: MutableMap<String, Int>, shape: Int, theme: Int) {
        map[context.getString(shape)] = theme
    }

    @JvmStatic
    fun handlePreferenceUi(preference: ListPreference) {
        preference.onPreferenceChangeListener = PreferenceChangeHandler(preference.context)
    }

    private class PreferenceChangeHandler(private val mContext: Context) :
        Preference.OnPreferenceChangeListener {

        override fun onPreferenceChange(preference: Preference, o: Any?): Boolean {
            // Value has changed
            showProgressDialog()
            MODEL_EXECUTOR.execute(OverrideApplyHandler(mContext))
            return true
        }

        private fun showProgressDialog() {
            // ProgressDialog is deprecated: an AlertDialog with a ProgressBar replaces it.
            val padding = mContext.resources.getDimensionPixelSize(R.dimen.progress_dialog_padding)
            val layout = LinearLayout(mContext)
            layout.orientation = LinearLayout.HORIZONTAL
            layout.gravity = Gravity.CENTER_VERTICAL
            layout.setPadding(padding, padding, padding, padding)

            val progressBar = ProgressBar(mContext)
            progressBar.isIndeterminate = true
            layout.addView(progressBar)

            val message = TextView(mContext)
            message.setText(R.string.icon_shape_override_progress)
            message.setPaddingRelative(padding, 0, 0, 0)
            layout.addView(message)

            MaterialAlertDialogBuilder(mContext)
                .setView(layout)
                .setCancelable(false)
                .show()
        }
    }

    private class OverrideApplyHandler(private val mContext: Context) : Runnable {
        override fun run() {
            // Clear the icon cache.
            LauncherAppState.getInstance(mContext).iconCache.clear()

            // Wait for it
            try {
                Thread.sleep(PROCESS_KILL_DELAY_MS)
            } catch (e: Exception) {
                Log.e(TAG, "Error waiting", e)
            }

            // Schedule an alarm before we kill ourself.
            ShadeRestarter.initiateRestart(mContext)
        }
    }
}
