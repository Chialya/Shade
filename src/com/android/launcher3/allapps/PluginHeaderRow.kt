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

import android.graphics.Rect
import android.view.View
import android.view.View.ALPHA
import android.view.animation.Interpolator
import com.android.launcher3.DeviceProfile
import com.android.launcher3.anim.PropertySetter
import com.android.systemui.plugins.AllAppsRow

/**
 * Wrapper over an [AllAppsRow] plugin with [FloatingHeaderRow] interface so that
 * it can be easily added in [FloatingHeaderView].
 */
class PluginHeaderRow internal constructor(
    private val mPlugin: AllAppsRow,
    parent: FloatingHeaderView
) : FloatingHeaderRow {

    @JvmField
    val mView: View = mPlugin.setup(parent)

    override fun setup(parent: FloatingHeaderView, allRows: Array<FloatingHeaderRow>,
            tabsHidden: Boolean) { }

    override fun setInsets(insets: Rect, grid: DeviceProfile) { }

    override fun getExpectedHeight(): Int = mPlugin.getExpectedHeight()

    override fun shouldDraw(): Boolean = true

    override fun hasVisibleContent(): Boolean = true

    override fun setContentVisibility(hasHeaderExtra: Boolean, hasAllAppsContent: Boolean,
            setter: PropertySetter, headerFade: Interpolator?, allAppsFade: Interpolator?) {
        // Don't use setViewAlpha as we want to control the visibility ourselves.
        setter.setFloat(mView, ALPHA, if (hasAllAppsContent) 1f else 0f, headerFade)
    }

    override fun setVerticalScroll(scroll: Int, isScrolledOut: Boolean) {
        mView.visibility = if (isScrolledOut) View.INVISIBLE else View.VISIBLE
        if (!isScrolledOut) {
            mView.translationY = scroll.toFloat()
        }
    }

    override fun getTypeClass(): Class<PluginHeaderRow> = PluginHeaderRow::class.java
}
