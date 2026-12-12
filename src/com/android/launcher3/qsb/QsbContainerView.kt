/*
 * Copyright (C) 2016 The Android Open Source Project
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

package com.android.launcher3.qsb

import android.app.Activity
import android.app.SearchManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetManager.ACTION_APPWIDGET_BIND
import android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID
import android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PROVIDER
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.result.contract.ActivityResultContracts
import com.android.launcher3.AppWidgetResizeFrame
import com.android.launcher3.LauncherAppState
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.config.FeatureFlags
import com.android.launcher3.graphics.FragmentWithPreview

/**
 * A frame layout which contains a QSB. This internally uses fragment to bind the view, which
 * allows it to receive the result of the widget bind request.
 *
 * Note: AppWidgetManagerCompat can be disabled using FeatureFlags. In QSB, we should use
 * AppWidgetManager directly, so that it keeps working in that case.
 */
open class QsbContainerView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {
        super.setPadding(0, 0, 0, 0)
    }

    protected fun setPaddingUnchecked(left: Int, top: Int, right: Int, bottom: Int) {
        super.setPadding(left, top, right, bottom)
    }

    /**
     * A fragment to display the QSB.
     */
    open class QsbFragment : FragmentWithPreview() {

        protected var mKeyWidgetId = "qsb_widget_id"
        private lateinit var mQsbWidgetHost: QsbWidgetHost
        private var mWidgetInfo: AppWidgetProviderInfo? = null
        private var mQsb: QsbWidgetHostView? = null

        // We need to store the orientation here, due to a bug (b/64916689) that results in widgets
        // being inflated in the wrong orientation.
        private var mOrientation = 0

        private var mWrapper: FrameLayout? = null

        private val mBindLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                saveWidgetId(data.getIntExtra(EXTRA_APPWIDGET_ID, -1))
                rebindFragment()
            } else {
                mQsbWidgetHost.deleteHost()
            }
        }

        override fun onInit(savedInstanceState: Bundle?) {
            mQsbWidgetHost = createHost()
            mOrientation = requireContext().resources.configuration.orientation
        }

        protected open fun createHost(): QsbWidgetHost =
            QsbWidgetHost(requireContext(), QSB_WIDGET_HOST_ID,
                { c -> QsbWidgetHostView(c) }, { rebindFragment() })

        override fun onCreateView(
            inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
        ): View {
            val wrapper = FrameLayout(requireContext())
            mWrapper = wrapper
            // Only add the view when enabled
            if (isQsbEnabled()) {
                mQsbWidgetHost.startListening()
                wrapper.addView(createQsb(wrapper))
            }
            return wrapper
        }

        private fun createQsb(container: ViewGroup): View {
            val widgetProvider = getSearchWidgetProvider()
            mWidgetInfo = widgetProvider
            if (widgetProvider == null) {
                // There is no search provider, just show the default widget.
                return getDefaultView(container, false /* show setup icon */)
            }
            val opts = createBindOptions()
            val context = requireContext()
            val widgetManager = AppWidgetManager.getInstance(context)

            var widgetId = Utilities.getPrefs(context).getInt(mKeyWidgetId, -1)
            val widgetInfo = widgetManager.getAppWidgetInfo(widgetId)
            var isWidgetBound = widgetInfo != null &&
                widgetInfo.provider == widgetProvider.provider

            val oldWidgetId = widgetId
            if (!isWidgetBound && !isInPreviewMode) {
                if (widgetId > -1) {
                    // widgetId is already bound and its not the correct provider. reset host.
                    mQsbWidgetHost.deleteHost()
                }

                widgetId = mQsbWidgetHost.allocateAppWidgetId()
                isWidgetBound = widgetManager.bindAppWidgetIdIfAllowed(
                    widgetId, widgetProvider.profile, widgetProvider.provider, opts)
                if (!isWidgetBound) {
                    mQsbWidgetHost.deleteAppWidgetId(widgetId)
                    widgetId = -1
                }

                if (oldWidgetId != widgetId) {
                    saveWidgetId(widgetId)
                }
            }

            if (isWidgetBound) {
                val qsb = mQsbWidgetHost.createView(context, widgetId,
                    widgetProvider) as QsbWidgetHostView
                mQsb = qsb
                qsb.id = R.id.qsb_widget

                if (!isInPreviewMode) {
                    if (!containsAll(AppWidgetManager.getInstance(context)
                            .getAppWidgetOptions(widgetId), opts)) {
                        qsb.updateAppWidgetOptions(opts)
                    }
                }
                return qsb
            }

            // Return a default widget with setup icon.
            return getDefaultView(container, true /* show setup icon */)
        }

        private fun saveWidgetId(widgetId: Int) {
            Utilities.getPrefs(requireContext()).edit().putInt(mKeyWidgetId, widgetId).apply()
        }

        /**
         * Starts the system dialog that asks the user to allow binding the widget.
         */
        protected fun startBindActivity(intent: Intent) {
            if (isInPreviewMode) {
                return
            }
            mBindLauncher.launch(intent)
        }

        override fun onResume() {
            super.onResume()
            val qsb = mQsb
            if (qsb != null && qsb.isReinflateRequired(mOrientation)) {
                rebindFragment()
            }
        }

        override fun onDestroy() {
            mQsbWidgetHost.stopListening()
            super.onDestroy()
        }

        protected fun rebindFragment() {
            // Exit if the embedded qsb is disabled
            if (!isQsbEnabled()) {
                return
            }

            val wrapper = mWrapper
            if (wrapper != null && context != null) {
                wrapper.removeAllViews()
                wrapper.addView(createQsb(wrapper))
            }
        }

        open fun isQsbEnabled(): Boolean = FeatureFlags.QSB_ON_FIRST_SCREEN

        protected open fun createBindOptions(): Bundle {
            val idp = LauncherAppState.getIDP(requireContext())

            val opts = Bundle()
            val size = AppWidgetResizeFrame.getWidgetSizeRanges(requireContext(),
                idp.numColumns, 1, null)
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, size.left)
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, size.top)
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, size.right)
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, size.bottom)
            return opts
        }

        protected open fun getDefaultView(container: ViewGroup, showSetupIcon: Boolean): View {
            // Return a default widget with setup icon.
            val v = QsbWidgetHostView.getDefaultView(container)
            if (showSetupIcon) {
                val setupButton = v.findViewById<View>(R.id.btn_qsb_setup)
                setupButton.visibility = View.VISIBLE
                setupButton.setOnClickListener {
                    startBindActivity(Intent(ACTION_APPWIDGET_BIND)
                        .putExtra(EXTRA_APPWIDGET_ID, mQsbWidgetHost.allocateAppWidgetId())
                        .putExtra(EXTRA_APPWIDGET_PROVIDER, mWidgetInfo!!.provider))
                }
                setupButton.callOnClick()
            }
            return v
        }

        /**
         * Returns a widget with category [AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX]
         * provided by the package from getSearchProviderPackageName
         * If widgetCategory is not supported, or no such widget is found, returns the first widget
         * provided by the package.
         */
        protected open fun getSearchWidgetProvider(): AppWidgetProviderInfo? =
            getSearchWidgetProviderInfo(requireContext())

        companion object {
            const val QSB_WIDGET_HOST_ID = 1026
        }
    }

    open class QsbWidgetHost @JvmOverloads constructor(
        context: Context,
        hostId: Int,
        private val mViewFactory: WidgetViewFactory,
        private val mWidgetsUpdateCallback: WidgetProvidersUpdateCallback? = null
    ) : AppWidgetHost(context, hostId) {

        override fun onCreateView(
            context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?
        ): AppWidgetHostView = mViewFactory.newView(context)

        override fun onProvidersChanged() {
            super.onProvidersChanged()
            mWidgetsUpdateCallback?.onProvidersUpdated()
        }
    }

    fun interface WidgetViewFactory {
        fun newView(context: Context): QsbWidgetHostView
    }

    /**
     * Callback interface for packages list update.
     */
    fun interface WidgetProvidersUpdateCallback {
        /**
         * Gets called when widget providers list changes
         */
        fun onProvidersUpdated()
    }

    companion object {
        const val SEARCH_PROVIDER_SETTINGS_KEY = "SEARCH_PROVIDER_PACKAGE_NAME"

        /**
         * Returns the package name for user configured search provider or from searchManager
         */
        @JvmStatic
        fun getSearchWidgetPackageName(context: Context): String? {
            var providerPkg = Settings.Global.getString(context.contentResolver,
                SEARCH_PROVIDER_SETTINGS_KEY)
            if (providerPkg == null) {
                val searchManager = context.getSystemService(SearchManager::class.java)
                val componentName = searchManager.globalSearchActivity
                if (componentName != null) {
                    providerPkg = componentName.packageName
                }
            }
            return providerPkg
        }

        /**
         * returns it's AppWidgetProviderInfo using package name from getSearchWidgetPackageName
         */
        @JvmStatic
        fun getSearchWidgetProviderInfo(context: Context): AppWidgetProviderInfo? {
            val providerPkg = getSearchWidgetPackageName(context) ?: return null

            var defaultWidgetForSearchPackage: AppWidgetProviderInfo? = null
            val appWidgetManager = AppWidgetManager.getInstance(context)
            for (info in appWidgetManager.getInstalledProvidersForPackage(providerPkg, null)) {
                if (info.provider.packageName == providerPkg && info.configure == null) {
                    if ((info.widgetCategory and
                            AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX) != 0) {
                        return info
                    } else if (defaultWidgetForSearchPackage == null) {
                        defaultWidgetForSearchPackage = info
                    }
                }
            }
            return defaultWidgetForSearchPackage
        }

        /**
         * returns componentName for searchWidget if package name is known.
         */
        @JvmStatic
        fun getSearchComponentName(context: Context): ComponentName? {
            val providerInfo = getSearchWidgetProviderInfo(context)
            if (providerInfo != null) {
                return providerInfo.provider
            } else {
                val pkgName = getSearchWidgetPackageName(context)
                if (pkgName != null) {
                    //we don't know the class name yet. we'll put the package name as placeholder
                    return ComponentName(pkgName, pkgName)
                }
                return null
            }
        }
    }
}

/**
 * Returns true if `original` contains all entries defined in `updates` and
 * have the same value.
 * The comparison uses [Object.equals] to compare the values.
 */
@Suppress("DEPRECATION")
private fun containsAll(original: Bundle, updates: Bundle): Boolean {
    for (key in updates.keySet()) {
        val value1 = updates.get(key)
        val value2 = original.get(key)
        if (value1 == null) {
            if (value2 != null) {
                return false
            }
        } else if (value1 != value2) {
            return false
        }
    }
    return true
}
