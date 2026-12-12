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
import android.content.Intent
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.View.OnFocusChangeListener
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.model.AppLaunchTracker
import com.android.launcher3.touch.ItemClickHandler
import com.android.launcher3.touch.ItemLongClickListener
import com.android.launcher3.util.PackageManagerHelper
import kotlin.math.max

/**
 * The grid view adapter of all the apps.
 */
class AllAppsGridAdapter(
    private val mLauncher: Launcher,
    private val mApps: AlphabeticalAppsList
) : RecyclerView.Adapter<AllAppsGridAdapter.ViewHolder>() {

    /**
     * ViewHolder for each icon.
     */
    class ViewHolder(v: View) : RecyclerView.ViewHolder(v)

    /**
     * A subclass of GridLayoutManager that overrides accessibility values during app search.
     */
    inner class AppsGridLayoutManager(context: Context) :
        GridLayoutManager(context, 1, VERTICAL, false) {

        override fun onInitializeAccessibilityEvent(event: AccessibilityEvent) {
            super.onInitializeAccessibilityEvent(event)

            // Ensure that we only report the number apps for accessibility not including other
            // adapter views
            event.itemCount = mApps.numFilteredApps
            event.fromIndex = max(0,
                event.fromIndex - getRowsNotForAccessibility(event.fromIndex))
            event.toIndex = max(0,
                event.toIndex - getRowsNotForAccessibility(event.toIndex))
        }

        override fun getRowCountForAccessibility(recycler: RecyclerView.Recycler,
                state: RecyclerView.State): Int {
            return super.getRowCountForAccessibility(recycler, state) -
                    getRowsNotForAccessibility(mApps.adapterItems.size - 1)
        }

        override fun onInitializeAccessibilityNodeInfoForItem(recycler: RecyclerView.Recycler,
                state: RecyclerView.State, host: View, info: AccessibilityNodeInfoCompat) {
            super.onInitializeAccessibilityNodeInfoForItem(recycler, state, host, info)

            val lp = host.layoutParams
            val cic = info.collectionItemInfo
            if (lp !is LayoutParams || cic == null) {
                return
            }
            info.setCollectionItemInfo(AccessibilityNodeInfoCompat.CollectionItemInfoCompat.obtain(
                cic.rowIndex - getRowsNotForAccessibility(lp.absoluteAdapterPosition),
                cic.rowSpan,
                cic.columnIndex,
                cic.columnSpan,
                cic.isHeading,
                cic.isSelected))
        }

        /**
         * Returns the number of rows before {@param adapterPosition}, including this position
         * which should not be counted towards the collection info.
         */
        private fun getRowsNotForAccessibility(adapterPosition: Int): Int {
            val items = mApps.adapterItems
            val position = max(adapterPosition, mApps.adapterItems.size - 1)
            var extraRows = 0
            for (i in 0..position) {
                if (!isViewType(items[i].viewType, VIEW_TYPE_MASK_ICON)) {
                    extraRows++
                }
            }
            return extraRows
        }
    }

    /**
     * Helper class to size the grid items.
     */
    inner class GridSpanSizer : GridLayoutManager.SpanSizeLookup() {

        init {
            isSpanIndexCacheEnabled = true
        }

        override fun getSpanSize(position: Int): Int {
            return if (isIconViewType(mApps.adapterItems[position].viewType)) {
                1
            } else {
                // Section breaks span the full width
                mAppsPerRow
            }
        }
    }

    private val mLayoutInflater: LayoutInflater = LayoutInflater.from(mLauncher)
    private val mGridLayoutMgr: GridLayoutManager
    private val mGridSizer: GridSpanSizer

    private var mAppsPerRow = 0

    private var mIconFocusListener: OnFocusChangeListener? = null

    // The text to show when there are no search results and no market search handler.
    private var mEmptySearchMessage: String
    // The intent to send off to the market app, updated each time the search query changes.
    private var mMarketSearchIntent: Intent? = null

    init {
        val res = mLauncher.resources
        mEmptySearchMessage = res.getString(R.string.all_apps_loading_message)
        mGridSizer = GridSpanSizer()
        mGridLayoutMgr = AppsGridLayoutManager(mLauncher)
        mGridLayoutMgr.spanSizeLookup = mGridSizer

        setAppsPerRow(mLauncher.deviceProfile.inv.numAllAppsColumns)
    }

    fun setAppsPerRow(appsPerRow: Int) {
        mAppsPerRow = appsPerRow
        mGridLayoutMgr.spanCount = mAppsPerRow
    }

    fun setIconFocusListener(focusListener: OnFocusChangeListener?) {
        mIconFocusListener = focusListener
    }

    /**
     * Sets the last search query that was made, used to show when there are no results and to also
     * seed the intent for searching the market.
     */
    fun setLastSearchQuery(query: String?) {
        val res = mLauncher.resources
        mEmptySearchMessage = res.getString(R.string.all_apps_no_search_results, query)
        mMarketSearchIntent = PackageManagerHelper.getMarketSearchIntent(mLauncher, query)
    }

    /**
     * Returns the grid layout manager.
     */
    val layoutManager: GridLayoutManager
        get() = mGridLayoutMgr

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        when (viewType) {
            VIEW_TYPE_ICON -> {
                val icon = mLayoutInflater.inflate(
                    R.layout.all_apps_icon, parent, false) as BubbleTextView
                icon.setOnClickListener(ItemClickHandler.INSTANCE)
                icon.setOnLongClickListener(ItemLongClickListener.INSTANCE_ALL_APPS)
                icon.setLongPressTimeoutFactor(1f)
                icon.onFocusChangeListener = mIconFocusListener

                // Ensure the all apps icon height matches the workspace icons in portrait mode.
                icon.layoutParams.height = mLauncher.deviceProfile.allAppsCellHeightPx
                return ViewHolder(icon)
            }
            VIEW_TYPE_EMPTY_SEARCH -> return ViewHolder(mLayoutInflater.inflate(
                R.layout.all_apps_empty_search, parent, false))
            VIEW_TYPE_SEARCH_MARKET -> {
                val searchMarketView = mLayoutInflater.inflate(R.layout.all_apps_search_market,
                    parent, false)
                searchMarketView.setOnClickListener { v ->
                    mLauncher.startActivitySafely(
                        v, mMarketSearchIntent!!, null, AppLaunchTracker.CONTAINER_SEARCH)
                }
                return ViewHolder(searchMarketView)
            }
            VIEW_TYPE_ALL_APPS_DIVIDER -> return ViewHolder(mLayoutInflater.inflate(
                R.layout.all_apps_divider, parent, false))
            VIEW_TYPE_WORK_TAB_FOOTER -> {
                val footer = mLayoutInflater.inflate(R.layout.work_tab_footer, parent, false)
                return ViewHolder(footer)
            }
            else -> throw RuntimeException("Unexpected view type")
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        when (holder.itemViewType) {
            VIEW_TYPE_ICON -> {
                val info = mApps.adapterItems[position].appInfo
                val icon = holder.itemView as BubbleTextView
                icon.reset()
                icon.applyFromApplicationInfo(info!!)
            }
            VIEW_TYPE_EMPTY_SEARCH -> {
                val emptyViewText = holder.itemView as TextView
                emptyViewText.text = mEmptySearchMessage
                emptyViewText.gravity = if (mApps.hasNoFilteredResults()) Gravity.CENTER
                    else Gravity.START or Gravity.CENTER_VERTICAL
            }
            VIEW_TYPE_SEARCH_MARKET -> {
                val searchView = holder.itemView as TextView
                searchView.visibility =
                    if (mMarketSearchIntent != null) View.VISIBLE else View.GONE
            }
            VIEW_TYPE_ALL_APPS_DIVIDER -> {
                // nothing to do
            }
            VIEW_TYPE_WORK_TAB_FOOTER -> {
                val workModeToggle: WorkModeSwitch =
                    holder.itemView.findViewById(R.id.work_mode_toggle)
                workModeToggle.refresh()
                val managedByLabel: TextView = holder.itemView.findViewById(R.id.managed_by_label)
                val anyProfileQuietModeEnabled = UserManagerCompat.getInstance(
                    managedByLabel.context).isAnyProfileQuietModeEnabled()
                managedByLabel.setText(if (anyProfileQuietModeEnabled)
                    R.string.work_mode_off_label else R.string.work_mode_on_label)
            }
        }
    }

    override fun onFailedToRecycleView(holder: ViewHolder): Boolean {
        // Always recycle and we will reset the view when it is bound
        return true
    }

    override fun getItemCount(): Int = mApps.adapterItems.size

    override fun getItemViewType(position: Int): Int {
        val item = mApps.adapterItems[position]
        return item.viewType
    }

    companion object {
        const val TAG = "AppsGridAdapter"

        // A normal icon
        const val VIEW_TYPE_ICON = 1 shl 1
        // The message shown when there are no filtered results
        const val VIEW_TYPE_EMPTY_SEARCH = 1 shl 2
        // The message to continue to a market search when there are no filtered results
        const val VIEW_TYPE_SEARCH_MARKET = 1 shl 3

        // We use various dividers for various purposes.  They share enough attributes to reuse
        // layouts, but differ in enough attributes to require different view types

        // A divider that separates the apps list and the search market button
        const val VIEW_TYPE_ALL_APPS_DIVIDER = 1 shl 4
        const val VIEW_TYPE_WORK_TAB_FOOTER = 1 shl 5

        // Common view type masks
        const val VIEW_TYPE_MASK_DIVIDER = VIEW_TYPE_ALL_APPS_DIVIDER
        const val VIEW_TYPE_MASK_ICON = VIEW_TYPE_ICON

        @JvmStatic
        fun isDividerViewType(viewType: Int): Boolean {
            return isViewType(viewType, VIEW_TYPE_MASK_DIVIDER)
        }

        @JvmStatic
        fun isIconViewType(viewType: Int): Boolean {
            return isViewType(viewType, VIEW_TYPE_MASK_ICON)
        }

        @JvmStatic
        fun isViewType(viewType: Int, viewTypeMask: Int): Boolean {
            return (viewType and viewTypeMask) != 0
        }
    }
}
