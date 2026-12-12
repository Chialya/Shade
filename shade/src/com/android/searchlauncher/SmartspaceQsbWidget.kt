package com.android.searchlauncher

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetManager.ACTION_APPWIDGET_BIND
import android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID
import android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PROVIDER
import android.appwidget.AppWidgetProviderInfo
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.provider.CalendarContract
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.qsb.QsbContainerView
import amirz.shade.views.ThemedSmartspaceHostView

open class SmartspaceQsbWidget @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : QsbContainerView(context, attrs, defStyleAttr) {

    class SmartSpaceFragment : QsbContainerView.QsbFragment() {
        private var mQsbWidgetHost: QsbContainerView.QsbWidgetHost? = null

        init {
            mKeyWidgetId = "smart_space_widget_id"
        }

        override fun createHost(): QsbContainerView.QsbWidgetHost {
            val host = QsbContainerView.QsbWidgetHost(context,
                SMART_SPACE_WIDGET_HOST_ID) { ThemedSmartspaceHostView(it) }
            mQsbWidgetHost = host
            return host
        }

        override fun getSearchWidgetProvider(): AppWidgetProviderInfo? {
            for (next in AppWidgetManager.getInstance(context).installedProviders) {
                // .getInstalledProvidersForPackage(SmartspaceQsbWidget.WIDGET_PACKAGE_NAME, Process.myUserHandle())
                if (next.profile == Process.myUserHandle() &&
                        WIDGET_PACKAGE_NAME == next.provider.packageName &&
                        WIDGET_CLASS_NAME == next.provider.className) {
                    return next
                }
            }
            return null
        }

        override fun getDefaultView(container: ViewGroup, showSetupIcon: Boolean): View {
            val v = getDateView(container)
            if (showSetupIcon) {
                val intent = Intent(ACTION_APPWIDGET_BIND)
                    .putExtra(EXTRA_APPWIDGET_ID, mQsbWidgetHost!!.allocateAppWidgetId())
                    .putExtra(EXTRA_APPWIDGET_PROVIDER, getSearchWidgetProvider()!!.provider)
                v.setOnClickListener { startActivityForResult(intent, REQUEST_BIND_QSB) }
                // Try binding immediately when creating the view.
                v.callOnClick()
            } else {
                v.setOnClickListener { openCalendar(it) }
            }
            return v
        }

        private fun openCalendar(v: View) {
            val timeUri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
            ContentUris.appendId(timeUri, System.currentTimeMillis())
            val intent = Intent(Intent.ACTION_VIEW)
                .setData(timeUri.build())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            Launcher.getLauncher(context).startActivitySafely(v, intent, null, null)
        }

        override fun createBindOptions(): Bundle {
            val createBindOptions = super.createBindOptions()
            createBindOptions.putString("attached-launcher-identifier", context!!.packageName)
            createBindOptions.putBoolean("com.google.android.apps.gsa.widget.PREINSTALLED", true)
            return createBindOptions
        }

        private companion object {
            const val SMART_SPACE_WIDGET_HOST_ID = 1027
            const val REQUEST_BIND_QSB = 1
        }
    }

    companion object {
        const val KEY_SMARTSPACE = "pref_smartspace"
        private const val WIDGET_CLASS_NAME =
            "com.google.android.apps.gsa.staticplugins.smartspace.widget.SmartspaceWidgetProvider"
        const val WIDGET_PACKAGE_NAME = "com.google.android.googlequicksearchbox"

        @JvmStatic
        fun getDateView(root: ViewGroup): View = LayoutInflater.from(root.context)
            .inflate(R.layout.smart_space_date_view, root, false)
    }
}
