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
package com.android.launcher3.config

import android.content.Context
import androidx.annotation.GuardedBy
import androidx.annotation.Keep
import androidx.annotation.VisibleForTesting
import com.android.launcher3.Utilities
import com.android.launcher3.uioverrides.TogglableFlag
import java.util.TreeMap

/**
 * Defines a set of flags used to control various launcher behaviors.
 *
 * All the flags should be defined here with appropriate default values.
 */
// Never instantiated: the constructor throws, so this must stay a class (no object).
@Keep
abstract class BaseFlags internal constructor() {

    init {
        throw UnsupportedOperationException("Don't instantiate BaseFlags")
    }

    abstract class BaseTogglableFlag(
        val key: String,
        // should be value that is hardcoded in client side.
        // Comparatively, getDefaultValue() can be overridden.
        private val hardcodedDefault: Boolean,
        val description: String
    ) {
        private var currentValue: Boolean = hardcodedDefault

        init {
            synchronized(sLock) {
                sFlags.add(this as TogglableFlag)
            }
        }

        /** Set the value of this flag. This should only be used in tests.  */
        @VisibleForTesting
        fun setForTests(value: Boolean) {
            currentValue = value
        }

        protected open fun initialize(context: Context) {
            currentValue = getFromStorage(context, getDefaultValue())
        }

        internal fun initializeFlag(context: Context) = initialize(context)

        protected abstract fun getOverridenDefaultValue(value: Boolean): Boolean

        protected abstract fun addChangeListener(context: Context, r: Runnable)

        open fun updateStorage(context: Context, value: Boolean) {
            val editor = context.getSharedPreferences(FLAGS_PREF_NAME, Context.MODE_PRIVATE).edit()
            if (value == getDefaultValue()) {
                editor.remove(key).apply()
            } else {
                editor.putBoolean(key, value).apply()
            }
        }

        fun getFromStorage(context: Context, defaultValue: Boolean): Boolean {
            return context.getSharedPreferences(FLAGS_PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(key, getDefaultValue())
        }

        fun getDefaultValue(): Boolean = getOverridenDefaultValue(hardcodedDefault)

        /** Returns the value of the flag at process start, including any overrides present.  */
        fun get(): Boolean = currentValue

        override fun toString(): String {
            return ("TogglableFlag{"
                    + "key=" + key + ", "
                    + "defaultValue=" + hardcodedDefault + ", "
                    + "overriddenDefaultValue=" + getOverridenDefaultValue(hardcodedDefault) + ", "
                    + "currentValue=" + currentValue + ", "
                    + "description=" + description
                    + "}")
        }

        override fun equals(other: Any?): Boolean {
            if (other === this) {
                return true
            }
            if (other is TogglableFlag) {
                val that: BaseTogglableFlag = other
                return (key == that.key
                        && getDefaultValue() == that.getDefaultValue()
                        && description == that.description)
            }
            return false
        }

        override fun hashCode(): Int {
            var h = 1
            h *= 1000003
            h = h xor key.hashCode()
            h *= 1000003
            h = h xor if (getDefaultValue()) 1231 else 1237
            h *= 1000003
            h = h xor description.hashCode()
            return h
        }
    }

    companion object {
        private val sLock = Any()

        @GuardedBy("sLock")
        private val sFlags: MutableList<TogglableFlag> = ArrayList()

        const val FLAGS_PREF_NAME = "featureFlags"

        @JvmStatic
        fun showFlagTogglerUi(context: Context): Boolean {
            return Utilities.IS_DEBUG_DEVICE && Utilities.isDevelopersOptionsEnabled(context)
        }

        const val IS_DOGFOOD_BUILD = false

        // When enabled the promise icon is visible in all apps while installation an app.
        const val LAUNCHER3_PROMISE_APPS_IN_ALL_APPS = false

        // When enabled a promise icon is added to the home screen when install session is active.
        @JvmField
        val PROMISE_APPS_NEW_INSTALLS = TogglableFlag("PROMISE_APPS_NEW_INSTALLS", true,
            "Adds a promise icon to the home screen for new install sessions.")

        // Enable moving the QSB on the 0th screen of the workspace
        const val QSB_ON_FIRST_SCREEN = true

        @JvmField
        val EXAMPLE_FLAG = TogglableFlag("EXAMPLE_FLAG", true,
            "An example flag that doesn't do anything. Useful for testing")

        //Feature flag to enable pulling down navigation shade from workspace.
        const val PULL_DOWN_STATUS_BAR = true

        // Features to control Launcher3Go behavior
        const val GO_DISABLE_WIDGETS = false

        // When enabled shows a work profile tab in all apps
        const val ALL_APPS_TABS_ENABLED = true

        // When true, overview shows screenshots in the orientation they were taken rather than
        // trying to make them fit the orientation the device is in.
        const val OVERVIEW_USE_SCREENSHOT_ORIENTATION = true

        // When enabled load partner overrides from package.
        const val PARTNER_CUSTOMIZATION = true

        // When enabled add space for a search widget in the dock.
        const val HOTSEAT_WIDGET = false

        // When enabled maintain the app drawer grid separately from the workspace.
        const val MAINTAIN_DRAWER_GRID = true

        /**
         * Feature flag to handle define config changes dynamically instead of killing the process.
         */
        @JvmField
        val APPLY_CONFIG_AT_RUNTIME = TogglableFlag(
            "APPLY_CONFIG_AT_RUNTIME", true, "Apply display changes dynamically")

        @JvmField
        val QUICKSTEP_SPRINGS = TogglableFlag("QUICKSTEP_SPRINGS",
            false, "Enable springs for quickstep animations")

        @JvmField
        val ADAPTIVE_ICON_WINDOW_ANIM = TogglableFlag(
            "ADAPTIVE_ICON_WINDOW_ANIM", true,
            "Use adaptive icons for window animations.")

        @JvmField
        val ENABLE_QUICKSTEP_LIVE_TILE = TogglableFlag(
            "ENABLE_QUICKSTEP_LIVE_TILE", false, "Enable live tile in Quickstep overview")

        @JvmField
        val ENABLE_HINTS_IN_OVERVIEW = TogglableFlag(
            "ENABLE_HINTS_IN_OVERVIEW", true,
            "Show chip hints and gleams on the overview screen")

        @JvmField
        val FAKE_LANDSCAPE_UI = TogglableFlag(
            "FAKE_LANDSCAPE_UI", false,
            "Rotate launcher UI instead of using transposed layout")

        @JvmField
        val FOLDER_NAME_SUGGEST = TogglableFlag(
            "FOLDER_NAME_SUGGEST", true,
            "Suggests folder names instead of blank text.")

        @JvmField
        val APP_SEARCH_IMPROVEMENTS = TogglableFlag(
            "APP_SEARCH_IMPROVEMENTS", false,
            "Adds localized title and keyword search and ranking")

        @JvmField
        val ASSISTANT_GIVES_LAUNCHER_FOCUS = TogglableFlag(
            "ASSISTANT_GIVES_LAUNCHER_FOCUS", false,
            "Allow Launcher to handle nav bar gestures while Assistant is running over it")

        @JvmStatic
        fun initialize(context: Context) {
            // Avoid the disk read for user builds
            if (Utilities.IS_DEBUG_DEVICE) {
                synchronized(sLock) {
                    for (flag in sFlags) {
                        flag.initializeFlag(context)
                    }
                }
            }
        }

        // By Java Language Spec 12.4.2 the TogglableFlag instances on BaseFlags are created
        // before those on the FeatureFlags subclass. This handles flags that are redeclared in
        // FeatureFlags, ensuring the FeatureFlags one takes priority.
        @JvmStatic
        fun getTogglableFlags(): List<TogglableFlag> {
            val flagsByKey = TreeMap<String, TogglableFlag>()
            synchronized(sLock) {
                for (flag in sFlags) {
                    flagsByKey[flag.key] = flag
                }
            }
            return ArrayList(flagsByKey.values)
        }
    }
}
