/*
 * Copyright (C) 2009 The Android Open Source Project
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

package com.android.launcher3

import android.app.Activity.RESULT_CANCELED
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.SparseArray
import android.widget.Toast
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.widget.DeferredAppWidgetHostView
import com.android.launcher3.widget.LauncherAppWidgetHostView
import java.util.function.IntConsumer

/**
 * Specific [AppWidgetHost] that creates our [LauncherAppWidgetHostView]
 * which correctly captures all long-press events. This ensures that users can
 * always pick up and move widgets.
 */
open class LauncherAppWidgetHost @JvmOverloads constructor(
    private val mContext: Context,
    private val mAppWidgetRemovedCallback: IntConsumer? = null
) : AppWidgetHost(mContext, APPWIDGET_HOST_ID) {

    private val mProviderChangeListeners = ArrayList<ProviderChangedListener>()
    private val mViews = SparseArray<LauncherAppWidgetHostView>()

    private var mFlags = FLAG_RESUMED
    private var mToken = 0

    override fun onCreateView(
        context: Context, appWidgetId: Int,
        appWidget: AppWidgetProviderInfo?
    ): LauncherAppWidgetHostView {
        val view = LauncherAppWidgetHostView(context)
        mViews.put(appWidgetId, view)
        return view
    }

    override fun startListening() {
        if (BaseFlags.GO_DISABLE_WIDGETS) {
            return
        }
        // Die Anmeldung beim System (Binder-Aufruf) läuft auf einem Hilfs-Thread. Bis sie fertig
        // ist, entstehen Widgets als DeferredAppWidgetHostView und werden danach neu aufgebaut.
        val token = ++mToken
        LISTEN_EXECUTOR.execute {
            try {
                super.startListening()
            } catch (e: Exception) {
                if (!Utilities.isBinderSizeError(e)) {
                    MAIN.post { throw RuntimeException(e) }
                }
                // Siehe Original: Anmeldung steht trotzdem, Widgets füllen sich beim Binden.
            }
            MAIN.post { onListeningStarted(token) }
        }
    }

    private fun onListeningStarted(token: Int) {
        if (token != mToken) {
            return // inzwischen wieder gestoppt oder neu gestartet
        }
        mFlags = mFlags or FLAG_LISTENING

        // We go in reverse order and inflate any deferred widget
        for (i in mViews.size() - 1 downTo 0) {
            val view = mViews.valueAt(i)
            if (view is DeferredAppWidgetHostView) {
                view.reInflate()
            }
        }
    }

    override fun stopListening() {
        if (BaseFlags.GO_DISABLE_WIDGETS) {
            return
        }
        mToken++
        mFlags = mFlags and FLAG_LISTENING.inv()
        LISTEN_EXECUTOR.execute { super.stopListening() }
    }

    val isListening: Boolean
        get() = (mFlags and FLAG_LISTENING) != 0

    /**
     * Updates the resumed state of the host.
     * When a host is not resumed, it defers calls to startListening until host is resumed again.
     * But if the host was already listening, it will not call stopListening.
     *
     * @see setListenIfResumed
     */
    fun setResumed(isResumed: Boolean) {
        if (isResumed == ((mFlags and FLAG_RESUMED) != 0)) {
            return
        }
        if (isResumed) {
            mFlags = mFlags or FLAG_RESUMED
            // Start listening if we were supposed to start listening on resume
            if ((mFlags and FLAG_LISTEN_IF_RESUMED) != 0 && (mFlags and FLAG_LISTENING) == 0) {
                startListening()
            }
        } else {
            mFlags = mFlags and FLAG_RESUMED.inv()
        }
    }

    /**
     * Updates the listening state of the host. If the host is not resumed, startListening is
     * deferred until next resume.
     *
     * @see setResumed
     */
    fun setListenIfResumed(listenIfResumed: Boolean) {
        if (listenIfResumed == ((mFlags and FLAG_LISTEN_IF_RESUMED) != 0)) {
            return
        }
        if (listenIfResumed) {
            mFlags = mFlags or FLAG_LISTEN_IF_RESUMED
            if ((mFlags and FLAG_RESUMED) != 0) {
                // If we are resumed, start listening immediately. Note we do not check for
                // duplicate calls before calling startListening as startListening is safe to call
                // multiple times.
                startListening()
            }
        } else {
            mFlags = mFlags and FLAG_LISTEN_IF_RESUMED.inv()
            stopListening()
        }
    }

    override fun allocateAppWidgetId(): Int {
        if (BaseFlags.GO_DISABLE_WIDGETS) {
            return AppWidgetManager.INVALID_APPWIDGET_ID
        }

        return super.allocateAppWidgetId()
    }

    fun addProviderChangeListener(callback: ProviderChangedListener) {
        mProviderChangeListeners.add(callback)
    }

    fun removeProviderChangeListener(callback: ProviderChangedListener) {
        mProviderChangeListeners.remove(callback)
    }

    override fun onProvidersChanged() {
        if (mProviderChangeListeners.isNotEmpty()) {
            for (callback in ArrayList(mProviderChangeListeners)) {
                callback.notifyWidgetProvidersChanged()
            }
        }
    }

    fun createView(
        context: Context, appWidgetId: Int,
        appWidget: LauncherAppWidgetProviderInfo
    ): AppWidgetHostView {
        if ((mFlags and FLAG_LISTENING) == 0) {
            val view = DeferredAppWidgetHostView(context)
            view.setAppWidget(appWidgetId, appWidget)
            mViews.put(appWidgetId, view)
            return view
        } else {
            try {
                return super.createView(context, appWidgetId, appWidget)
            } catch (e: Exception) {
                if (!Utilities.isBinderSizeError(e)) {
                    throw RuntimeException(e)
                }

                // If the exception was thrown while fetching the remote views, let the view stay.
                // This will ensure that if the widget posts a valid update later, the view
                // will update.
                var view = mViews.get(appWidgetId)
                if (view == null) {
                    view = onCreateView(mContext, appWidgetId, appWidget)
                }
                view.setAppWidget(appWidgetId, appWidget)
                view.switchToErrorView()
                return view
            }
        }
    }

    /**
     * Called when the AppWidget provider for a AppWidget has been upgraded to a new apk.
     */
    override fun onProviderChanged(appWidgetId: Int, appWidget: AppWidgetProviderInfo) {
        val info = LauncherAppWidgetProviderInfo.fromProviderInfo(mContext, appWidget)
        super.onProviderChanged(appWidgetId, info)
        // The super method updates the dimensions of the providerInfo. Update the
        // launcher spans accordingly.
        info.initSpans(mContext)
    }

    /**
     * Called on an appWidget is removed for a widgetId
     * @param appWidgetId
     * TODO: make this override when SDK is updated
     */
    override fun onAppWidgetRemoved(appWidgetId: Int) {
        mAppWidgetRemovedCallback?.accept(appWidgetId)
    }

    override fun deleteAppWidgetId(appWidgetId: Int) {
        super.deleteAppWidgetId(appWidgetId)
        mViews.remove(appWidgetId)
    }

    public override fun clearViews() {
        super.clearViews()
        mViews.clear()
    }

    fun startBindFlow(
        activity: BaseActivity,
        appWidgetId: Int, info: AppWidgetProviderInfo, requestCode: Int
    ) {
        if (BaseFlags.GO_DISABLE_WIDGETS) {
            sendActionCancelled(activity, requestCode)
            return
        }

        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        // TODO: we need to make sure that this accounts for the options bundle.
        // intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, options);
        @Suppress("DEPRECATION")
        activity.startActivityForResult(intent, requestCode)
    }

    fun startConfigActivity(activity: BaseActivity, widgetId: Int, requestCode: Int) {
        if (BaseFlags.GO_DISABLE_WIDGETS) {
            sendActionCancelled(activity, requestCode)
            return
        }

        try {
            startAppWidgetConfigureActivityForResult(activity, widgetId, 0, requestCode, null)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(activity, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
            sendActionCancelled(activity, requestCode)
        } catch (e: SecurityException) {
            Toast.makeText(activity, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
            sendActionCancelled(activity, requestCode)
        }
    }

    private fun sendActionCancelled(activity: BaseActivity, requestCode: Int) {
        Handler(Looper.getMainLooper()).post {
            activity.onActivityResult(requestCode, RESULT_CANCELED, null)
        }
    }

    /**
     * Listener for getting notifications on provider changes.
     */
    fun interface ProviderChangedListener {
        fun notifyWidgetProvidersChanged()
    }

    companion object {
        private val LISTEN_EXECUTOR = java.util.concurrent.Executors.newSingleThreadExecutor()
        private val MAIN = android.os.Handler(android.os.Looper.getMainLooper())
        private const val FLAG_LISTENING = 1
        private const val FLAG_RESUMED = 1 shl 1
        private const val FLAG_LISTEN_IF_RESUMED = 1 shl 2

        const val APPWIDGET_HOST_ID = 1024
    }
}
