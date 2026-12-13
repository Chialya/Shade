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
package com.android.launcher3.allapps.search

import android.content.Context
import android.graphics.Rect
import android.text.Selection
import android.text.SpannableStringBuilder
import android.text.method.TextKeyListener
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.getSize
import android.view.View.MeasureSpec.makeMeasureSpec
import android.view.animation.Interpolator
import com.android.launcher3.DeviceProfile
import com.android.launcher3.ExtendedEditText
import com.android.launcher3.Insettable
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState.Companion.ALL_APPS_HEADER
import com.android.launcher3.R
import com.android.launcher3.Utilities.prefixTextWithIcon
import com.android.launcher3.allapps.AllAppsContainerView
import com.android.launcher3.allapps.AllAppsStore
import com.android.launcher3.allapps.AlphabeticalAppsList
import com.android.launcher3.allapps.SearchUiManager
import com.android.launcher3.anim.PropertySetter
import com.android.launcher3.icons.IconNormalizer.Companion.ICON_VISIBLE_AREA_FACTOR
import com.android.launcher3.util.ComponentKey
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Layout to contain the All-apps search UI.
 */
class AppsSearchContainerLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ExtendedEditText(context, attrs, defStyleAttr), SearchUiManager,
    AllAppsSearchBarController.Callbacks, AllAppsStore.OnUpdateListener, Insettable {

    private val mLauncher: Launcher = Launcher.getLauncher(context)
    private val mSearchBarController = AllAppsSearchBarController()
    private val mSearchQueryBuilder = SpannableStringBuilder()

    private var mApps: AlphabeticalAppsList? = null
    private var mAppsView: AllAppsContainerView? = null

    // This value was used to position the QSB. We store it here for translationY animations.
    private val mFixedTranslationY: Float
    private val mMarginTopAdjusting: Float

    init {
        Selection.setSelection(mSearchQueryBuilder, 0)

        mFixedTranslationY = translationY
        mMarginTopAdjusting = mFixedTranslationY - paddingTop

        hint = prefixTextWithIcon(getContext(), R.drawable.ic_allapps_search, hint)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mLauncher.appsView.appsStore.addUpdateListener(this)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mLauncher.appsView.appsStore.removeUpdateListener(this)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Update the width to match the grid padding
        val dp = mLauncher.deviceProfile
        val myRequestedWidth = getSize(widthMeasureSpec)
        val activeRv = mAppsView!!.activeRecyclerView!!
        val rowWidth = myRequestedWidth - activeRv.paddingLeft - activeRv.paddingRight

        val cellWidth = DeviceProfile.calculateCellWidth(rowWidth, dp.inv.numHotseatIcons)
        val iconVisibleSize = (ICON_VISIBLE_AREA_FACTOR * dp.iconSizePx).roundToInt()
        val iconPadding = cellWidth - iconVisibleSize

        val myWidth = rowWidth - iconPadding + paddingLeft + paddingRight
        super.onMeasure(makeMeasureSpec(myWidth, EXACTLY), heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)

        // Shift the widget horizontally so that its centered in the parent (b/63428078)
        val parent = parent as View
        val availableWidth = parent.width - parent.paddingLeft - parent.paddingRight
        val myWidth = right - left
        val expectedLeft = parent.paddingLeft + (availableWidth - myWidth) / 2
        val shift = expectedLeft - left
        translationX = shift.toFloat()
    }

    override fun initialize(appsView: AllAppsContainerView) {
        val apps = appsView.apps
        mApps = apps
        mAppsView = appsView
        mSearchBarController.initialize(
            DefaultAppSearchAlgorithm(apps.apps), this, mLauncher, this)
    }

    override fun onAppsUpdated() {
        mSearchBarController.refreshSearchResult()
    }

    override fun resetSearch() {
        mSearchBarController.reset()
    }

    override fun preDispatchKeyEvent(event: KeyEvent) {
        // Determine if the key event was actual text, if so, focus the search bar and then dispatch
        // the key normally so that it can process this key event
        if (!mSearchBarController.isSearchFieldFocused &&
            event.action == KeyEvent.ACTION_DOWN) {
            val unicodeChar = event.unicodeChar
            val isKeyNotWhitespace = unicodeChar > 0 &&
                    !Character.isWhitespace(unicodeChar) && !Character.isSpaceChar(unicodeChar)
            if (isKeyNotWhitespace) {
                val gotKey = TextKeyListener.getInstance().onKeyDown(this, mSearchQueryBuilder,
                    event.keyCode, event)
                if (gotKey && mSearchQueryBuilder.isNotEmpty()) {
                    mSearchBarController.focusSearchField()
                }
            }
        }
    }

    override fun onSearchResult(query: String?, apps: ArrayList<ComponentKey>?) {
        if (apps != null) {
            mApps!!.setOrderedFilter(apps)
            notifyResultChanged()
            mAppsView!!.setLastSearchQuery(query)
        }
    }

    override fun clearSearchResult() {
        if (mApps!!.setOrderedFilter(null)) {
            notifyResultChanged()
        }

        // Clear the search query
        mSearchQueryBuilder.clear()
        mSearchQueryBuilder.clearSpans()
        Selection.setSelection(mSearchQueryBuilder, 0)
        mAppsView!!.onClearSearchResult()
    }

    private fun notifyResultChanged() {
        mAppsView!!.onSearchResultsChanged()
    }

    override fun setInsets(insets: Rect) {
        val mlp = layoutParams as ViewGroup.MarginLayoutParams
        mlp.topMargin = max(-mFixedTranslationY, insets.top - mMarginTopAdjusting).roundToInt()
        requestLayout()
    }

    override fun getScrollRangeDelta(insets: Rect?): Float {
        return if (mLauncher.deviceProfile.isVerticalBarLayout) {
            0f
        } else {
            val topMargin = max(-mFixedTranslationY, insets!!.top - mMarginTopAdjusting)
                .roundToInt()
            insets.bottom + topMargin + mFixedTranslationY
        }
    }

    override fun setContentVisibility(visibleElements: Int, setter: PropertySetter,
            interpolator: Interpolator?) {
        setter.setViewAlpha(this, if ((visibleElements and ALL_APPS_HEADER) != 0) 1f else 0f,
            interpolator)
    }
}
