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
package com.android.launcher3.allapps

import android.content.Context
import android.content.pm.PackageManager
import com.android.launcher3.AppInfo
import com.android.launcher3.Launcher
import com.android.launcher3.shortcuts.DeepShortcutManager
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.ItemInfoMatcher
import com.android.launcher3.util.LabelComparator
import java.util.Locale
import java.util.TreeMap

/**
 * The alphabetically sorted list of applications.
 */
class AlphabeticalAppsList(
    context: Context,
    private val mAllAppsStore: AllAppsStore,
    // Is it the work profile app list.
    private val mIsWork: Boolean
) : AllAppsStore.OnUpdateListener {

    private val mFastScrollDistributionMode = FAST_SCROLL_FRACTION_DISTRIBUTE_BY_NUM_SECTIONS

    /**
     * Info about a fast scroller section, depending if sections are merged, the fast scroller
     * sections will not be the same set as the section headers.
     */
    class FastScrollSectionInfo(
        // The section name
        @JvmField var sectionName: String?
    ) {
        // The AdapterItem to scroll to for this section
        @JvmField
        var fastScrollToItem: AdapterItem? = null
        // The touch fraction that should map to this fast scroll section info
        @JvmField
        var touchFraction = 0f
    }

    /**
     * Info about a particular adapter item (can be either section or app)
     */
    class AdapterItem {
        /** Common properties */
        // The index of this adapter item in the list
        @JvmField
        var position = 0
        // The type of this item
        @JvmField
        var viewType = 0

        /** App-only properties */
        // The section name of this app.  Note that there can be multiple items with different
        // sectionNames in the same section
        @JvmField
        var sectionName: String? = null
        // The row that this item shows up on
        @JvmField
        var rowIndex = 0
        // The index of this app in the row
        @JvmField
        var rowAppIndex = 0
        // The associated AppInfo for the app
        @JvmField
        var appInfo: AppInfo? = null
        // The index of this app not including sections
        @JvmField
        var appIndex = -1

        companion object {
            @JvmStatic
            fun asApp(pos: Int, sectionName: String?, appInfo: AppInfo?,
                    appIndex: Int): AdapterItem {
                val item = AdapterItem()
                item.viewType = AllAppsGridAdapter.VIEW_TYPE_ICON
                item.position = pos
                item.sectionName = sectionName
                item.appInfo = appInfo
                item.appIndex = appIndex
                return item
            }

            @JvmStatic
            fun asEmptySearch(pos: Int): AdapterItem {
                val item = AdapterItem()
                item.viewType = AllAppsGridAdapter.VIEW_TYPE_EMPTY_SEARCH
                item.position = pos
                return item
            }

            @JvmStatic
            fun asAllAppsDivider(pos: Int): AdapterItem {
                val item = AdapterItem()
                item.viewType = AllAppsGridAdapter.VIEW_TYPE_ALL_APPS_DIVIDER
                item.position = pos
                return item
            }

            @JvmStatic
            fun asMarketSearch(pos: Int): AdapterItem {
                val item = AdapterItem()
                item.viewType = AllAppsGridAdapter.VIEW_TYPE_SEARCH_MARKET
                item.position = pos
                return item
            }

            @JvmStatic
            fun asWorkTabFooter(pos: Int): AdapterItem {
                val item = AdapterItem()
                item.viewType = AllAppsGridAdapter.VIEW_TYPE_WORK_TAB_FOOTER
                item.position = pos
                return item
            }
        }
    }

    private val mLauncher: Launcher = Launcher.getLauncher(context)

    // The set of apps from the system
    private val mApps: MutableList<AppInfo> = ArrayList()

    // The set of filtered apps with the current filter
    private val mFilteredApps: MutableList<AppInfo> = ArrayList()
    // The current set of adapter items
    private val mAdapterItems = ArrayList<AdapterItem>()
    // The set of sections that we allow fast-scrolling to (includes non-merged sections)
    private val mFastScrollerSections: MutableList<FastScrollSectionInfo> = ArrayList()

    // The of ordered component names as a result of a search query
    private var mSearchResults: ArrayList<ComponentKey>? = null
    private var mAdapter: AllAppsGridAdapter? = null
    private val mAppNameComparator = AppInfoComparator(context)
    private val mNumAppsPerRow: Int = mLauncher.deviceProfile.inv.numColumns
    private var mNumAppRowsInAdapter = 0
    private var mItemFilter: ItemInfoMatcher? = null

    init {
        mAllAppsStore.addUpdateListener(this)
    }

    fun updateItemFilter(itemFilter: ItemInfoMatcher?) {
        mItemFilter = itemFilter
        onAppsUpdated()
    }

    /**
     * Sets the adapter to notify when this dataset changes.
     */
    fun setAdapter(adapter: AllAppsGridAdapter?) {
        mAdapter = adapter
    }

    /**
     * Returns all the apps.
     */
    val apps: List<AppInfo>
        get() = mApps

    /**
     * Returns all the filtered apps.
     */
    val filteredApps: List<AppInfo>
        get() = mFilteredApps

    /**
     * Returns fast scroller sections of all the current filtered applications.
     */
    val fastScrollerSections: List<FastScrollSectionInfo>
        get() = mFastScrollerSections

    /**
     * Returns the current filtered list of applications broken down into their sections.
     */
    val adapterItems: List<AdapterItem>
        get() = mAdapterItems

    /**
     * Returns the number of rows of applications
     */
    val numAppRows: Int
        get() = mNumAppRowsInAdapter

    /**
     * Returns the number of applications in this list.
     */
    val numFilteredApps: Int
        get() = mFilteredApps.size

    /**
     * Returns whether there are is a filter set.
     */
    fun hasFilter(): Boolean = mSearchResults != null

    /**
     * Returns whether there are no filtered results.
     */
    fun hasNoFilteredResults(): Boolean = mSearchResults != null && mFilteredApps.isEmpty()

    /**
     * Sets the sorted list of filtered components.
     */
    fun setOrderedFilter(f: ArrayList<ComponentKey>?): Boolean {
        if (mSearchResults !== f) {
            val same = mSearchResults != null && mSearchResults == f
            mSearchResults = f
            onAppsUpdated()
            return !same
        }
        return false
    }

    /**
     * Updates internals when the set of apps are updated.
     */
    override fun onAppsUpdated() {
        // Sort the list of apps
        mApps.clear()

        for (app in mAllAppsStore.apps) {
            if (mItemFilter == null || mItemFilter!!.matches(app, null) || hasFilter()) {
                mApps.add(app)
            }
        }

        mApps.sortWith(mAppNameComparator)

        // As a special case for some languages (currently only Simplified Chinese), we may need to
        // coalesce sections
        val curLocale = mLauncher.resources.configuration.locales.get(0)
        val localeRequiresSectionSorting = curLocale == Locale.SIMPLIFIED_CHINESE
        if (localeRequiresSectionSorting) {
            // Compute the section headers. We use a TreeMap with the section name comparator to
            // ensure that the sections are ordered when we iterate over it later
            val sectionMap = TreeMap<String, ArrayList<AppInfo>>(LabelComparator())
            for (info in mApps) {
                // Add the section to the cache
                val sectionName = info.sectionName

                // Add it to the mapping
                sectionMap.getOrPut(sectionName!!) { ArrayList() }.add(info)
            }

            // Add each of the section apps to the list in order
            mApps.clear()
            for ((_, value) in sectionMap) {
                mApps.addAll(value)
            }
        }

        // Recompose the set of adapter items from the current set of apps
        updateAdapterItems()
    }

    /**
     * Updates the set of filtered apps with the current filter.  At this point, we expect
     * mCachedSectionNames to have been calculated for the set of all apps in mApps.
     */
    private fun updateAdapterItems() {
        refillAdapterItems()
        refreshRecyclerView()
    }

    private fun refreshRecyclerView() {
        mAdapter?.notifyDataSetChanged()
    }

    private fun refillAdapterItems() {
        var lastSectionName: String? = null
        var lastFastScrollerSectionInfo: FastScrollSectionInfo? = null
        var position = 0
        var appIndex = 0

        // Prepare to update the list of sections, filtered apps, etc.
        mFilteredApps.clear()
        mFastScrollerSections.clear()
        mAdapterItems.clear()

        // Recreate the filtered and sectioned apps (for convenience for the grid layout) from the
        // ordered set of sections
        for (info in filtersAppInfos) {
            val sectionName = info.sectionName

            // Create a new section if the section names do not match
            if (sectionName != lastSectionName) {
                lastSectionName = sectionName
                lastFastScrollerSectionInfo = FastScrollSectionInfo(sectionName)
                mFastScrollerSections.add(lastFastScrollerSectionInfo)
            }

            // Create an app item
            val appItem = AdapterItem.asApp(position++, sectionName, info, appIndex++)
            if (lastFastScrollerSectionInfo!!.fastScrollToItem == null) {
                lastFastScrollerSectionInfo.fastScrollToItem = appItem
            }
            mAdapterItems.add(appItem)
            mFilteredApps.add(info)
        }

        if (hasFilter()) {
            // Append the search market item
            if (hasNoFilteredResults()) {
                mAdapterItems.add(AdapterItem.asEmptySearch(position++))
            } else {
                mAdapterItems.add(AdapterItem.asAllAppsDivider(position++))
            }
            mAdapterItems.add(AdapterItem.asMarketSearch(position++))
        }

        if (mNumAppsPerRow != 0) {
            // Update the number of rows in the adapter after we do all the merging (otherwise, we
            // would have to shift the values again)
            var numAppsInSection = 0
            var numAppsInRow = 0
            var rowIndex = -1
            for (item in mAdapterItems) {
                item.rowIndex = 0
                if (AllAppsGridAdapter.isDividerViewType(item.viewType)) {
                    numAppsInSection = 0
                } else if (AllAppsGridAdapter.isIconViewType(item.viewType)) {
                    if (numAppsInSection % mNumAppsPerRow == 0) {
                        numAppsInRow = 0
                        rowIndex++
                    }
                    item.rowIndex = rowIndex
                    item.rowAppIndex = numAppsInRow
                    numAppsInSection++
                    numAppsInRow++
                }
            }
            mNumAppRowsInAdapter = rowIndex + 1

            // Pre-calculate all the fast scroller fractions
            when (mFastScrollDistributionMode) {
                FAST_SCROLL_FRACTION_DISTRIBUTE_BY_ROWS_FRACTION -> {
                    val rowFraction = 1f / mNumAppRowsInAdapter
                    for (info in mFastScrollerSections) {
                        val item = info.fastScrollToItem!!
                        if (!AllAppsGridAdapter.isIconViewType(item.viewType)) {
                            info.touchFraction = 0f
                            continue
                        }

                        val subRowFraction = item.rowAppIndex * (rowFraction / mNumAppsPerRow)
                        info.touchFraction = item.rowIndex * rowFraction + subRowFraction
                    }
                }
                FAST_SCROLL_FRACTION_DISTRIBUTE_BY_NUM_SECTIONS -> {
                    val perSectionTouchFraction = 1f / mFastScrollerSections.size
                    var cumulativeTouchFraction = 0f
                    for (info in mFastScrollerSections) {
                        val item = info.fastScrollToItem!!
                        if (!AllAppsGridAdapter.isIconViewType(item.viewType)) {
                            info.touchFraction = 0f
                            continue
                        }
                        info.touchFraction = cumulativeTouchFraction
                        cumulativeTouchFraction += perSectionTouchFraction
                    }
                }
            }
        }

        // Add the work profile footer if required.
        if (shouldShowWorkFooter()) {
            mAdapterItems.add(AdapterItem.asWorkTabFooter(position++))
        }
    }

    private fun shouldShowWorkFooter(): Boolean {
        return mIsWork &&
                (DeepShortcutManager.getInstance(mLauncher).hasHostPermission()
                        || mLauncher.checkSelfPermission("android.permission.MODIFY_QUIET_MODE")
                        == PackageManager.PERMISSION_GRANTED)
    }

    private val filtersAppInfos: List<AppInfo>
        get() {
            val searchResults = mSearchResults ?: return mApps
            val result = ArrayList<AppInfo>()
            for (key in searchResults) {
                val match = mAllAppsStore.getApp(key)
                if (match != null) {
                    result.add(match)
                }
            }
            return result
        }

    companion object {
        const val TAG = "AlphabeticalAppsList"

        private const val FAST_SCROLL_FRACTION_DISTRIBUTE_BY_ROWS_FRACTION = 0
        private const val FAST_SCROLL_FRACTION_DISTRIBUTE_BY_NUM_SECTIONS = 1
    }
}
