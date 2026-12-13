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
package com.android.launcher3.allapps.search

import android.content.Intent
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.view.View.OnFocusChangeListener
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import android.widget.TextView.OnEditorActionListener
import com.android.launcher3.AppInfo
import com.android.launcher3.ExtendedEditText
import com.android.launcher3.Launcher
import com.android.launcher3.Utilities
import com.android.launcher3.model.AppLaunchTracker
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.PackageManagerHelper

/**
 * An interface to a search box that AllApps can command.
 */
open class AllAppsSearchBarController : TextWatcher, OnEditorActionListener,
    ExtendedEditText.OnBackKeyListener, OnFocusChangeListener {

    protected lateinit var mLauncher: Launcher
    protected lateinit var mCb: Callbacks
    protected lateinit var mInput: ExtendedEditText
    protected var mQuery: String? = null

    protected lateinit var mSearchAlgorithm: SearchAlgorithm

    fun setVisibility(visibility: Int) {
        mInput.visibility = visibility
    }

    /**
     * Sets the references to the apps model and the search result callback.
     */
    fun initialize(
        searchAlgorithm: SearchAlgorithm, input: ExtendedEditText,
        launcher: Launcher, cb: Callbacks
    ) {
        mCb = cb
        mLauncher = launcher

        mInput = input
        mInput.addTextChangedListener(this)
        mInput.setOnEditorActionListener(this)
        mInput.setOnBackKeyListener(this)
        mInput.onFocusChangeListener = this
        mSearchAlgorithm = searchAlgorithm
    }

    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
        // Do nothing
    }

    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
        // Do nothing
    }

    override fun afterTextChanged(s: Editable) {
        val query = s.toString()
        mQuery = query
        if (query.isEmpty()) {
            mSearchAlgorithm.cancel(true)
            mCb.clearSearchResult()
        } else {
            mSearchAlgorithm.cancel(false)
            mSearchAlgorithm.doSearch(query, mCb)
        }
    }

    fun refreshSearchResult() {
        val query = mQuery
        if (TextUtils.isEmpty(query)) {
            return
        }
        // If play store continues auto updating an app, we want to show partial result.
        mSearchAlgorithm.cancel(false)
        mSearchAlgorithm.doSearch(query!!, mCb)
    }

    override fun onEditorAction(v: TextView, actionId: Int, event: KeyEvent?): Boolean {
        // Skip if it's not the right action
        if (actionId != EditorInfo.IME_ACTION_SEARCH) {
            return false
        }

        // Skip if the query is empty
        val query = v.text.toString()
        if (query.isEmpty()) {
            return false
        }

        val list = mLauncher.appsView.apps

        val itemInfo: AppInfo?
        val intent: Intent?
        if (list.hasNoFilteredResults()) {
            itemInfo = null
            intent = PackageManagerHelper.getMarketSearchIntent(mLauncher, query)
        } else {
            itemInfo = list.filteredApps[0]
            intent = itemInfo.intent
        }

        return mLauncher.startActivitySafely(v,
            intent!!, itemInfo,
            AppLaunchTracker.CONTAINER_SEARCH)
    }

    override fun onBackKey(): Boolean {
        // Only hide the search field if there is no query
        val query = Utilities.trim(mInput.editableText.toString())!!
        if (query.isEmpty()) {
            reset()
            return true
        }
        return false
    }

    override fun onFocusChange(view: View?, hasFocus: Boolean) {
        if (!hasFocus) {
            mInput.hideKeyboard()
        }
    }

    /**
     * Resets the search bar state.
     */
    fun reset() {
        mCb.clearSearchResult()
        mInput.reset()
        mQuery = null
    }

    /**
     * Focuses the search field to handle key events.
     */
    fun focusSearchField() {
        mInput.showKeyboard()
    }

    /**
     * Returns whether the search field is focused.
     */
    val isSearchFieldFocused: Boolean
        get() = mInput.isFocused

    /**
     * Callback for getting search results.
     */
    interface Callbacks {

        /**
         * Called when the search is complete.
         *
         * @param apps sorted list of matching components or null if in case of failure.
         */
        fun onSearchResult(query: String?, apps: ArrayList<ComponentKey>?)

        /**
         * Called when the search results should be cleared.
         */
        fun clearSearchResult()
    }
}
