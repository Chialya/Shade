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
package com.android.launcher3.settings

import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceScreen
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.config.FlagTogglerPrefUi

/**
 * Dev-build only UI allowing developers to toggle flag settings.
 * See [com.android.launcher3.config.FeatureFlags].
 */
class DeveloperOptionsFragment : PreferenceFragmentCompat() {

    private var mPreferenceScreen: PreferenceScreen? = null

    private var mFlagTogglerPrefUi: FlagTogglerPrefUi? = null

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        mPreferenceScreen = preferenceManager.createPreferenceScreen(requireContext())
        preferenceScreen = mPreferenceScreen

        initFlags()
    }

    private fun newCategory(title: String): PreferenceCategory {
        val category = PreferenceCategory(requireContext())
        category.order = Preference.DEFAULT_ORDER
        category.title = title
        mPreferenceScreen!!.addPreference(category)
        return category
    }

    private fun initFlags() {
        if (!BaseFlags.showFlagTogglerUi(requireContext())) {
            return
        }

        val flagTogglerPrefUi = FlagTogglerPrefUi(this)
        mFlagTogglerPrefUi = flagTogglerPrefUi
        flagTogglerPrefUi.applyTo(newCategory("Feature flags"))
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, inflater: MenuInflater) {
                mFlagTogglerPrefUi?.onCreateOptionsMenu(menu)
            }

            override fun onMenuItemSelected(item: MenuItem): Boolean {
                return mFlagTogglerPrefUi?.onOptionsItemSelected(item) == true
            }
        }, viewLifecycleOwner, Lifecycle.State.RESUMED)
    }

    override fun onStop() {
        mFlagTogglerPrefUi?.onStop()
        super.onStop()
    }
}
