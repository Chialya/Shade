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
package com.android.launcher3.views

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.graphics.RectF
import android.text.TextUtils
import android.util.ArrayMap
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.View.OnClickListener
import android.view.View.OnLongClickListener
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.Utilities.EXTRA_WALLPAPER_FLAVOR
import com.android.launcher3.Utilities.EXTRA_WALLPAPER_OFFSET
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.popup.ArrowPopup
import com.android.launcher3.shortcuts.DeepShortcutView
import com.android.launcher3.widget.WidgetsFullSheet

/**
 * Popup shown on long pressing an empty space in launcher
 */
class OptionsPopupView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet?, defStyleAttr: Int = 0
) : ArrowPopup(context, attrs, defStyleAttr), OnClickListener, OnLongClickListener {

    private val mItemMap = ArrayMap<View, OptionItem>()
    private var mTargetRect: RectF? = null

    override fun onClick(view: View) {
        handleViewClick(view)
    }

    override fun onLongClick(view: View): Boolean = handleViewClick(view)

    private fun handleViewClick(view: View): Boolean {
        val item = mItemMap[view] ?: return false
        if (item.mClickListener.onLongClick(view)) {
            close(true)
            return true
        }
        return false
    }

    override fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action != MotionEvent.ACTION_DOWN) {
            return false
        }
        if (getPopupContainer().isEventOverView(this, ev)) {
            return false
        }
        close(true)
        return true
    }

    override fun isOfType(type: Int): Boolean = (type and TYPE_OPTIONS_POPUP) != 0

    override fun getTargetObjectLocation(outPos: Rect) {
        mTargetRect!!.roundOut(outPos)
    }

    class OptionItem(
        internal val mLabelRes: Int,
        internal val mIconRes: Int,
        internal val mClickListener: OnLongClickListener
    )

    companion object {
        @JvmStatic
        fun show(launcher: Launcher, targetRect: RectF, items: List<OptionItem>) {
            val popup = launcher.layoutInflater
                .inflate(R.layout.longpress_options_menu, launcher.dragLayer, false)
                    as OptionsPopupView
            popup.mTargetRect = targetRect

            for (item in items) {
                val view: DeepShortcutView = popup.inflateAndAdd(R.layout.system_shortcut, popup)
                view.iconView.setBackgroundResource(item.mIconRes)
                view.bubbleText.setText(item.mLabelRes)
                view.setDividerVisibility(View.INVISIBLE)
                view.setOnClickListener(popup)
                view.setOnLongClickListener(popup)
                popup.mItemMap[view] = item
            }
            popup.reorderAndShow(popup.childCount)
        }

        @VisibleForTesting
        @JvmStatic
        fun getOptionsPopup(launcher: Launcher): ArrowPopup? =
            launcher.findViewById(R.id.deep_shortcuts_container)

        @JvmStatic
        fun showDefaultOptions(launcher: Launcher, x: Float, y: Float) {
            var x = x
            var y = y
            val halfSize = launcher.resources.getDimension(R.dimen.options_menu_thumb_size) / 2
            if (x < 0 || y < 0) {
                x = (launcher.dragLayer.width / 2).toFloat()
                y = (launcher.dragLayer.height / 2).toFloat()
            }
            val target = RectF(x - halfSize, y - halfSize, x + halfSize, y + halfSize)

            val options = ArrayList<OptionItem>()
            val resString = if (Utilities.existsStyleWallpapers(launcher))
                R.string.styles_wallpaper_button_text else R.string.wallpaper_button_text
            val resDrawable = if (Utilities.existsStyleWallpapers(launcher))
                R.drawable.ic_palette else R.drawable.ic_wallpaper
            options.add(OptionItem(resString, resDrawable) { startWallpaperPicker(it) })
            if (!BaseFlags.GO_DISABLE_WIDGETS) {
                options.add(OptionItem(R.string.widget_button_text, R.drawable.ic_widget) {
                    onWidgetsClicked(it)
                })
            }
            options.add(OptionItem(R.string.settings_button_text, R.drawable.ic_setting) {
                startSettings(it)
            })

            show(launcher, target, options)
        }

        @JvmStatic
        fun onWidgetsClicked(view: View): Boolean =
            openWidgets(Launcher.getLauncher(view.context)) != null

        /** Returns WidgetsFullSheet that was opened, or null if nothing was opened.  */
        @JvmStatic
        fun openWidgets(launcher: Launcher): WidgetsFullSheet? {
            return if (launcher.packageManager.isSafeMode) {
                Toast.makeText(launcher, R.string.safemode_widget_error, Toast.LENGTH_SHORT).show()
                null
            } else {
                WidgetsFullSheet.show(launcher, true /* animated */)
            }
        }

        @JvmStatic
        fun startSettings(view: View): Boolean {
            val launcher = Launcher.getLauncher(view.context)
            val opts = launcher.appTransitionManager
                .getActivityLaunchOptions(launcher, view).toBundle()
            launcher.startActivity(Intent(Intent.ACTION_APPLICATION_PREFERENCES)
                .setPackage(launcher.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), opts)
            return true
        }

        /**
         * Event handler for the wallpaper picker button that appears after a long press
         * on the home screen.
         */
        @JvmStatic
        fun startWallpaperPicker(v: View): Boolean {
            val launcher = Launcher.getLauncher(v.context)
            if (!Utilities.isWallpaperAllowed(launcher)) {
                Toast.makeText(launcher, R.string.msg_disabled_by_admin, Toast.LENGTH_SHORT).show()
                return false
            }
            val intent = Intent(Intent.ACTION_SET_WALLPAPER)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(EXTRA_WALLPAPER_OFFSET,
                    launcher.workspace.wallpaperOffsetForCenterPage)
            if (!Utilities.existsStyleWallpapers(launcher)) {
                intent.putExtra(EXTRA_WALLPAPER_FLAVOR, "wallpaper_only")
            } else {
                intent.putExtra(EXTRA_WALLPAPER_FLAVOR, "focus_wallpaper")
            }
            val pickerPackage = launcher.getString(R.string.wallpaper_picker_package)
            if (!TextUtils.isEmpty(pickerPackage)) {
                intent.setPackage(pickerPackage)
            }
            return launcher.startActivitySafely(v, intent, null, null)
        }
    }
}
