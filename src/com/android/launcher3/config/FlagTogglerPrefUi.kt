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
package com.android.launcher3.config

import android.content.Context
import android.content.SharedPreferences
import android.os.Process
import android.text.Html
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.preference.PreferenceDataStore
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.SwitchPreference
import com.android.launcher3.R
import com.android.launcher3.config.BaseFlags.BaseTogglableFlag
import kotlin.system.exitProcess

/**
 * Dev-build only UI allowing developers to toggle flag settings. See [FeatureFlags].
 */
class FlagTogglerPrefUi(private val mFragment: PreferenceFragmentCompat) {

    private val mContext: Context = mFragment.requireActivity()
    private val mSharedPreferences: SharedPreferences =
        mContext.getSharedPreferences(BaseFlags.FLAGS_PREF_NAME, Context.MODE_PRIVATE)

    private val mDataStore: PreferenceDataStore = object : PreferenceDataStore() {

        override fun putBoolean(key: String?, value: Boolean) {
            for (flag in BaseFlags.getTogglableFlags()) {
                if (flag.key == key) {
                    val prevValue = flag.get()
                    flag.updateStorage(mContext, value)
                    updateMenu()
                    if (flag.get() != prevValue) {
                        Toast.makeText(mContext, "Flag applied", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        override fun getBoolean(key: String?, defaultValue: Boolean): Boolean {
            for (flag in BaseFlags.getTogglableFlags()) {
                if (flag.key == key) {
                    return flag.getFromStorage(mContext, defaultValue)
                }
            }
            return defaultValue
        }
    }

    fun applyTo(parent: PreferenceGroup) {
        // For flag overrides we only want to store when the engineer chose to override the
        // flag with a different value than the default. That way, when we flip flags in
        // future, engineers will pick up the new value immediately. To accomplish this, we use a
        // custom preference data store.
        for (flag in BaseFlags.getTogglableFlags()) {
            val switchPreference = SwitchPreference(mContext)
            switchPreference.key = flag.key
            switchPreference.setDefaultValue(flag.getDefaultValue())
            switchPreference.isChecked = getFlagStateFromSharedPrefs(flag)
            switchPreference.title = flag.key
            updateSummary(switchPreference, flag)
            switchPreference.preferenceDataStore = mDataStore
            parent.addPreference(switchPreference)
        }
        updateMenu()
    }

    /**
     * Updates the summary to show the description and whether the flag overrides the default value.
     */
    private fun updateSummary(switchPreference: SwitchPreference, flag: BaseTogglableFlag) {
        val onWarning = if (flag.getDefaultValue()) "" else "<b>OVERRIDDEN</b><br>"
        val offWarning = if (flag.getDefaultValue()) "<b>OVERRIDDEN</b><br>" else ""
        switchPreference.summaryOn =
            Html.fromHtml(onWarning + flag.description, Html.FROM_HTML_MODE_LEGACY)
        switchPreference.summaryOff =
            Html.fromHtml(offWarning + flag.description, Html.FROM_HTML_MODE_LEGACY)
    }

    private fun updateMenu() {
        mFragment.requireActivity().invalidateMenu()
    }

    fun onCreateOptionsMenu(menu: Menu) {
        if (anyChanged()) {
            menu.add(0, R.id.menu_apply_flags, 0, "Apply")
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        }
    }

    fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.menu_apply_flags) {
            mSharedPreferences.edit().commit()
            Log.e(TAG, "Killing launcher process " + Process.myPid() + " to apply new flag values")
            exitProcess(0)
        }
        return false
    }

    fun onStop() {
        if (anyChanged()) {
            Toast.makeText(mContext, "Flag won't be applied until you restart launcher",
                Toast.LENGTH_LONG).show()
        }
    }

    private fun getFlagStateFromSharedPrefs(flag: BaseTogglableFlag): Boolean {
        return mDataStore.getBoolean(flag.key, flag.getDefaultValue())
    }

    private fun anyChanged(): Boolean {
        for (flag in BaseFlags.getTogglableFlags()) {
            if (getFlagStateFromSharedPrefs(flag) != flag.get()) {
                return true
            }
        }
        return false
    }

    companion object {
        private const val TAG = "FlagTogglerPrefFrag"
    }
}
