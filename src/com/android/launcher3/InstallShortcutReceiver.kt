/*
 * Copyright (C) 2008 The Android Open Source Project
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

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.LauncherActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Parcelable
import android.os.Process
import android.os.UserHandle
import android.text.TextUtils
import android.util.Base64
import android.util.Log
import android.util.Pair
import androidx.annotation.WorkerThread
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.icons.GraphicsUtils
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.shortcuts.DeepShortcutManager
import com.android.launcher3.shortcuts.ShortcutKey
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.PackageManagerHelper
import com.android.launcher3.util.Preconditions
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONStringer
import java.net.URISyntaxException
import kotlin.math.min

/**
 * Queue for items added to the home screen (new apps, pinned shortcuts, widgets) and parser for
 * legacy custom shortcut results. The old INSTALL_SHORTCUT broadcast has no effect since Android 8.
 */
object InstallShortcutReceiver {

    const val FLAG_ACTIVITY_PAUSED = 1
    const val FLAG_LOADER_RUNNING = 2
    const val FLAG_DRAG_AND_DROP = 4
    const val FLAG_BULK_ADD = 4

    // Determines whether to defer installing shortcuts immediately until
    // processAllPendingInstalls() is called.
    private var sInstallQueueDisabledFlags = 0

    private const val TAG = "InstallShortcutReceiver"
    private const val DBG = false

    private const val LAUNCH_INTENT_KEY = "intent.launch"
    private const val NAME_KEY = "name"
    private const val ICON_KEY = "icon"
    private const val ICON_RESOURCE_NAME_KEY = "iconResource"
    private const val ICON_RESOURCE_PACKAGE_NAME_KEY = "iconResourcePackage"

    private const val APP_SHORTCUT_TYPE_KEY = "isAppShortcut"
    private const val DEEPSHORTCUT_TYPE_KEY = "isDeepShortcut"
    private const val APP_WIDGET_TYPE_KEY = "isAppWidget"
    private const val USER_HANDLE_KEY = "userHandle"

    // The set of shortcuts that are pending install
    private const val APPS_PENDING_INSTALL = "apps_to_install"

    const val NEW_SHORTCUT_BOUNCE_DURATION = 450
    const val NEW_SHORTCUT_STAGGER_DELAY = 85

    @WorkerThread
    private fun addToQueue(context: Context, info: PendingInstallShortcutInfo) {
        val encoded = info.encodeToString()
        val prefs: SharedPreferences = Utilities.getPrefs(context)
        val existing = prefs.getStringSet(APPS_PENDING_INSTALL, null)
        val strings: HashSet<String?> = if (existing != null) HashSet(existing) else HashSet(1)
        strings.add(encoded)
        prefs.edit().putStringSet(APPS_PENDING_INSTALL, strings).apply()
    }

    @WorkerThread
    private fun flushQueueInBackground(context: Context) {
        val model = LauncherAppState.getInstance(context).model
        if (model.callback == null) {
            // Launcher not loaded
            return
        }

        val installQueue = ArrayList<Pair<ItemInfo?, Any?>>()
        val prefs = Utilities.getPrefs(context)
        val strings = prefs.getStringSet(APPS_PENDING_INSTALL, null)
        if (DBG) Log.d(TAG, "Getting and clearing APPS_PENDING_INSTALL: $strings")
        if (strings == null) {
            return
        }

        val launcherApps = LauncherAppsCompat.getInstance(context)
        for (encoded in strings) {
            val info = decode(encoded, context) ?: continue

            val pkg = getIntentPackage(info.launchIntent!!)
            if (!TextUtils.isEmpty(pkg) &&
                !launcherApps.isPackageEnabledForProfile(pkg, info.user) &&
                !info.isActivity) {
                if (DBG) {
                    Log.d(TAG, "Ignoring shortcut for absent package: " + info.launchIntent)
                }
                continue
            }

            // Generate a shortcut info to add into the model
            installQueue.add(info.getItemInfo())
        }
        prefs.edit().remove(APPS_PENDING_INSTALL).apply()
        if (installQueue.isNotEmpty()) {
            model.addAndBindAddedWorkspaceItems(installQueue)
        }
    }

    @JvmStatic
    fun removeFromInstallQueue(context: Context, packageNames: HashSet<String>, user: UserHandle) {
        if (packageNames.isEmpty()) {
            return
        }
        Preconditions.assertWorkerThread()

        val sp = Utilities.getPrefs(context)
        val strings = sp.getStringSet(APPS_PENDING_INSTALL, null)
        if (DBG) {
            Log.d(TAG, "APPS_PENDING_INSTALL: $strings, removing packages: $packageNames")
        }
        if (strings == null || strings.isEmpty()) {
            return
        }
        val newStrings: MutableSet<String> = HashSet(strings)
        val newStringsIter = newStrings.iterator()
        while (newStringsIter.hasNext()) {
            val encoded = newStringsIter.next()
            try {
                val decoder = Decoder(encoded, context)
                if (packageNames.contains(getIntentPackage(decoder.launcherIntent)) &&
                    user == decoder.user) {
                    newStringsIter.remove()
                }
            } catch (e: JSONException) {
                Log.d(TAG, "Exception reading shortcut to add: $e")
                newStringsIter.remove()
            } catch (e: URISyntaxException) {
                Log.d(TAG, "Exception reading shortcut to add: $e")
                newStringsIter.remove()
            }
        }
        sp.edit().putStringSet(APPS_PENDING_INSTALL, newStrings).apply()
    }

    /**
     * @return true is the extra is either null or is of type {@param type}
     */
    private fun isValidExtraType(intent: Intent, key: String, type: Class<*>): Boolean {
        val extra: Any? = intent.getParcelableExtra(key, Parcelable::class.java)
        return extra == null || type.isInstance(extra)
    }

    /**
     * Verifies the intent and creates a [PendingInstallShortcutInfo]
     */
    private fun createPendingInfo(context: Context, data: Intent): PendingInstallShortcutInfo? {
        if (!isValidExtraType(data, Intent.EXTRA_SHORTCUT_INTENT, Intent::class.java) ||
            !isValidExtraType(data, Intent.EXTRA_SHORTCUT_ICON_RESOURCE,
                Intent.ShortcutIconResource::class.java) ||
            !isValidExtraType(data, Intent.EXTRA_SHORTCUT_ICON, Bitmap::class.java)) {

            if (DBG) Log.e(TAG, "Invalid install shortcut intent")
            return null
        }

        val info = PendingInstallShortcutInfo(data, Process.myUserHandle(), context)
        if (info.launchIntent == null || info.label == null) {
            if (DBG) Log.e(TAG, "Invalid install shortcut intent")
            return null
        }

        return convertToLauncherActivityIfPossible(info)
    }

    @JvmStatic
    fun fromShortcutIntent(context: Context, data: Intent): WorkspaceItemInfo? {
        val info = createPendingInfo(context, data)
        return info?.getItemInfo()?.first as WorkspaceItemInfo?
    }

    @JvmStatic
    fun queueShortcut(info: ShortcutInfo, context: Context) {
        queuePendingShortcutInfo(PendingInstallShortcutInfo(info, context), context)
    }

    @JvmStatic
    fun queueWidget(info: AppWidgetProviderInfo, widgetId: Int, context: Context) {
        queuePendingShortcutInfo(PendingInstallShortcutInfo(info, widgetId, context), context)
    }

    @JvmStatic
    fun queueApplication(data: Intent, user: UserHandle, context: Context) {
        queuePendingShortcutInfo(PendingInstallShortcutInfo(data, context, user), context)
    }

    @JvmStatic
    fun getPendingShortcuts(context: Context): HashSet<ShortcutKey> {
        val result = HashSet<ShortcutKey>()

        val strings = Utilities.getPrefs(context).getStringSet(APPS_PENDING_INSTALL, null)
        if (strings == null || strings.isEmpty()) {
            return result
        }

        for (encoded in strings) {
            try {
                val decoder = Decoder(encoded, context)
                if (decoder.optBoolean(DEEPSHORTCUT_TYPE_KEY)) {
                    result.add(ShortcutKey.fromIntent(decoder.launcherIntent, decoder.user))
                }
            } catch (e: JSONException) {
                Log.d(TAG, "Exception reading shortcut to add: $e")
            } catch (e: URISyntaxException) {
                Log.d(TAG, "Exception reading shortcut to add: $e")
            }
        }
        return result
    }

    private fun queuePendingShortcutInfo(info: PendingInstallShortcutInfo, context: Context) {
        // Queue the item up for adding if launcher has not loaded properly yet
        MODEL_EXECUTOR.post { addToQueue(context, info) }
        flushInstallQueue(context)
    }

    @JvmStatic
    fun enableInstallQueue(flag: Int) {
        sInstallQueueDisabledFlags = sInstallQueueDisabledFlags or flag
    }

    @JvmStatic
    fun disableAndFlushInstallQueue(flag: Int, context: Context) {
        sInstallQueueDisabledFlags = sInstallQueueDisabledFlags and flag.inv()
        flushInstallQueue(context)
    }

    @JvmStatic
    fun flushInstallQueue(context: Context) {
        if (sInstallQueueDisabledFlags != 0) {
            return
        }
        MODEL_EXECUTOR.post { flushQueueInBackground(context) }
    }

    /**
     * Ensures that we have a valid, non-null name.  If the provided name is null, we will return
     * the application name instead.
     */
    @JvmStatic
    fun ensureValidName(context: Context, intent: Intent, name: CharSequence?): CharSequence {
        if (name == null) {
            return try {
                val pm = context.packageManager
                val info = pm.getActivityInfo(intent.component!!, 0)
                info.loadLabel(pm)
            } catch (nnfe: PackageManager.NameNotFoundException) {
                ""
            }
        }
        return name
    }

    private class PendingInstallShortcutInfo {

        val isActivity: Boolean
        val shortcutInfo: ShortcutInfo?
        val providerInfo: AppWidgetProviderInfo?

        val data: Intent?
        val mContext: Context
        val launchIntent: Intent?
        val label: String?
        val user: UserHandle

        /**
         * Initializes a PendingInstallShortcutInfo received from a different app.
         */
        constructor(data: Intent, user: UserHandle, context: Context) {
            isActivity = false
            shortcutInfo = null
            providerInfo = null

            this.data = data
            this.user = user
            mContext = context

            launchIntent = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT, Intent::class.java)
            label = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME)
        }

        /**
         * Initializes a PendingInstallShortcutInfo to represent a launcher target.
         */
        constructor(info: LauncherActivityInfo, context: Context) {
            isActivity = true
            shortcutInfo = null
            providerInfo = null

            val packageName = info.componentName.packageName
            val d = Intent()
            d.putExtra(Intent.EXTRA_SHORTCUT_INTENT, Intent().setComponent(
                ComponentName(packageName, "")).setPackage(packageName))
            d.putExtra(Intent.EXTRA_SHORTCUT_NAME, info.label)
            data = d

            user = info.user
            mContext = context

            launchIntent = AppInfo.makeLaunchIntent(info)
            label = info.label.toString()
        }

        /**
         * Initializes a PendingInstallShortcutInfo to represent a launcher target.
         */
        constructor(data: Intent, context: Context, user: UserHandle) {
            isActivity = true
            shortcutInfo = null
            providerInfo = null

            this.data = data
            this.user = user
            mContext = context

            launchIntent = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT, Intent::class.java)
            label = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME)
        }

        /**
         * Initializes a PendingInstallShortcutInfo to represent a launcher target.
         */
        constructor(info: ShortcutInfo, context: Context) {
            isActivity = false
            shortcutInfo = info
            providerInfo = null

            data = null
            mContext = context
            user = info.userHandle

            launchIntent = ShortcutKey.makeIntent(info)
            label = info.shortLabel.toString()
        }

        /**
         * Initializes a PendingInstallShortcutInfo to represent a launcher target.
         */
        constructor(info: AppWidgetProviderInfo, widgetId: Int, context: Context) {
            isActivity = false
            shortcutInfo = null
            providerInfo = info

            data = null
            mContext = context
            user = info.profile

            launchIntent = Intent().setComponent(info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            label = info.loadLabel(context.packageManager)
        }

        fun encodeToString(): String? {
            try {
                val launchIntent = launchIntent!!
                if (shortcutInfo != null) {
                    // If it a launcher target, we only need component name, and user to
                    // recreate this.
                    return JSONStringer()
                        .`object`()
                        .key(LAUNCH_INTENT_KEY).value(launchIntent.toUri(0))
                        .key(DEEPSHORTCUT_TYPE_KEY).value(true)
                        .key(USER_HANDLE_KEY).value(UserManagerCompat.getInstance(mContext)
                            .getSerialNumberForUser(user))
                        .endObject().toString()
                } else if (providerInfo != null) {
                    // If it a launcher target, we only need component name, and user to
                    // recreate this.
                    return JSONStringer()
                        .`object`()
                        .key(LAUNCH_INTENT_KEY).value(launchIntent.toUri(0))
                        .key(APP_WIDGET_TYPE_KEY).value(true)
                        .key(USER_HANDLE_KEY).value(UserManagerCompat.getInstance(mContext)
                            .getSerialNumberForUser(user))
                        .endObject().toString()
                }

                if (launchIntent.action == null) {
                    launchIntent.setAction(Intent.ACTION_VIEW)
                } else if (launchIntent.action == Intent.ACTION_MAIN &&
                    launchIntent.categories != null &&
                    launchIntent.categories.contains(Intent.CATEGORY_LAUNCHER)) {
                    launchIntent.addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }

                // This name is only used for comparisons and notifications, so fall back to
                // activity name if not supplied
                val name = ensureValidName(mContext, launchIntent, label).toString()
                val icon: Bitmap? =
                    data?.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON, Bitmap::class.java)
                val iconResource: Intent.ShortcutIconResource? = data?.getParcelableExtra(
                    Intent.EXTRA_SHORTCUT_ICON_RESOURCE, Intent.ShortcutIconResource::class.java)

                // Only encode the parameters which are supported by the API.
                var json = JSONStringer()
                    .`object`()
                    .key(LAUNCH_INTENT_KEY).value(launchIntent.toUri(0))
                    .key(NAME_KEY).value(name)
                    .key(USER_HANDLE_KEY).value(
                        UserManagerCompat.getInstance(mContext).getSerialNumberForUser(user))
                    .key(APP_SHORTCUT_TYPE_KEY).value(isActivity)
                if (icon != null) {
                    val iconByteArray = GraphicsUtils.flattenBitmap(icon)
                    if (iconByteArray != null) {
                        json = json.key(ICON_KEY).value(
                            Base64.encodeToString(
                                iconByteArray, 0, iconByteArray.size, Base64.DEFAULT))
                    }
                }
                if (iconResource != null) {
                    json = json.key(ICON_RESOURCE_NAME_KEY).value(iconResource.resourceName)
                    json = json.key(ICON_RESOURCE_PACKAGE_NAME_KEY)
                        .value(iconResource.packageName)
                }
                return json.endObject().toString()
            } catch (e: Exception) {
                Log.d(TAG, "Exception when adding shortcut: $e")
                return null
            }
        }

        fun getItemInfo(): Pair<ItemInfo?, Any?> {
            if (isActivity) {
                val si = createWorkspaceItemInfo(data, user,
                    LauncherAppState.getInstance(mContext))
                if (si != null) {
                    si.itemType = LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
                    si.status = si.status or WorkspaceItemInfo.FLAG_AUTOINSTALL_ICON
                }
                return Pair.create(si, null)
            } else if (shortcutInfo != null) {
                val itemInfo = WorkspaceItemInfo(shortcutInfo, mContext)
                val li = LauncherIcons.obtain(mContext)
                itemInfo.applyFrom(li.createShortcutIcon(shortcutInfo))
                li.recycle()
                return Pair.create(itemInfo, shortcutInfo)
            } else if (providerInfo != null) {
                val info = LauncherAppWidgetProviderInfo.fromProviderInfo(mContext, providerInfo)
                val widgetInfo = LauncherAppWidgetInfo(
                    launchIntent!!.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0),
                    info.provider)
                val idp = LauncherAppState.getIDP(mContext)
                widgetInfo.minSpanX = info.minSpanX
                widgetInfo.minSpanY = info.minSpanY
                widgetInfo.spanX = min(info.spanX, idp.numColumns)
                widgetInfo.spanY = min(info.spanY, idp.numRows)
                return Pair.create(widgetInfo, providerInfo)
            } else {
                val itemInfo =
                    createWorkspaceItemInfo(data, user, LauncherAppState.getInstance(mContext))
                return Pair.create(itemInfo, null)
            }
        }

        fun isLauncherActivity(): Boolean = isActivity
    }

    private fun getIntentPackage(intent: Intent): String? =
        if (intent.component == null) intent.getPackage() else intent.component!!.packageName

    private fun decode(encoded: String, context: Context): PendingInstallShortcutInfo? {
        try {
            val decoder = Decoder(encoded, context)
            if (decoder.optBoolean(APP_SHORTCUT_TYPE_KEY)) {
                val info = LauncherAppsCompat.getInstance(context)
                    .resolveActivity(decoder.launcherIntent, decoder.user)
                if (info != null) {
                    return PendingInstallShortcutInfo(info, context)
                }
            } else if (decoder.optBoolean(DEEPSHORTCUT_TYPE_KEY)) {
                val sm = DeepShortcutManager.getInstance(context)
                val si: List<ShortcutInfo> = sm.queryForFullDetails(
                    decoder.launcherIntent.getPackage(),
                    listOf(decoder.launcherIntent.getStringExtra(ShortcutKey.EXTRA_SHORTCUT_ID)!!),
                    decoder.user)
                return if (si.isEmpty()) {
                    null
                } else {
                    PendingInstallShortcutInfo(si[0], context)
                }
            } else if (decoder.optBoolean(APP_WIDGET_TYPE_KEY)) {
                val widgetId = decoder.launcherIntent
                    .getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
                val info = AppWidgetManager.getInstance(context).getAppWidgetInfo(widgetId)
                if (info == null || info.provider != decoder.launcherIntent.component ||
                    info.profile != decoder.user) {
                    return null
                }
                return PendingInstallShortcutInfo(info, widgetId, context)
            }

            val data = Intent()
            data.putExtra(Intent.EXTRA_SHORTCUT_INTENT, decoder.launcherIntent)
            data.putExtra(Intent.EXTRA_SHORTCUT_NAME, decoder.getString(NAME_KEY))

            val iconBase64: String? = decoder.optString(ICON_KEY)
            val iconResourceName: String? = decoder.optString(ICON_RESOURCE_NAME_KEY)
            val iconResourcePackageName: String? = decoder.optString(ICON_RESOURCE_PACKAGE_NAME_KEY)
            if (!iconBase64.isNullOrEmpty()) {
                val iconArray = Base64.decode(iconBase64, Base64.DEFAULT)
                val b = BitmapFactory.decodeByteArray(iconArray, 0, iconArray.size)
                data.putExtra(Intent.EXTRA_SHORTCUT_ICON, b)
            } else if (!iconResourceName.isNullOrEmpty()) {
                val iconResource = Intent.ShortcutIconResource()
                iconResource.resourceName = iconResourceName
                iconResource.packageName = iconResourcePackageName
                data.putExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE, iconResource)
            }

            return if (decoder.optBoolean(APP_SHORTCUT_TYPE_KEY)) {
                PendingInstallShortcutInfo(data, context, decoder.user)
            } else {
                PendingInstallShortcutInfo(data, decoder.user, context)
            }
        } catch (e: JSONException) {
            Log.d(TAG, "Exception reading shortcut to add: $e")
        } catch (e: URISyntaxException) {
            Log.d(TAG, "Exception reading shortcut to add: $e")
        }
        return null
    }

    private class Decoder(encoded: String, context: Context) : JSONObject(encoded) {
        val launcherIntent: Intent = Intent.parseUri(getString(LAUNCH_INTENT_KEY), 0)
        val user: UserHandle = (if (has(USER_HANDLE_KEY)) UserManagerCompat.getInstance(context)
            .getUserForSerialNumber(getLong(USER_HANDLE_KEY))
        else Process.myUserHandle()) ?: throw JSONException("Invalid user")
    }

    /**
     * Tries to create a new PendingInstallShortcutInfo which represents the same target,
     * but is an app target and not a shortcut.
     * @return the newly created info or the original one.
     */
    private fun convertToLauncherActivityIfPossible(
        original: PendingInstallShortcutInfo
    ): PendingInstallShortcutInfo {
        if (original.isLauncherActivity()) {
            // Already an activity target
            return original
        }
        if (!PackageManagerHelper.isLauncherAppTarget(original.launchIntent)) {
            return original
        }

        val info = LauncherAppsCompat.getInstance(original.mContext)
            .resolveActivity(original.launchIntent, original.user) ?: return original
        // Ignore any conflicts in the label name, as that can change based on locale.
        return PendingInstallShortcutInfo(info, original.mContext)
    }

    private fun createWorkspaceItemInfo(
        data: Intent?, user: UserHandle, app: LauncherAppState
    ): WorkspaceItemInfo? {
        if (data == null) {
            Log.e(TAG, "Can't construct WorkspaceItemInfo with null data")
            return null
        }

        val intent = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT, Intent::class.java)
        val name = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME)
        val bitmap = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON, Parcelable::class.java)

        if (intent == null) {
            // If the intent is null, return null as we can't construct a valid WorkspaceItemInfo
            Log.e(TAG, "Can't construct WorkspaceItemInfo with null intent")
            return null
        }

        val info = WorkspaceItemInfo()
        info.user = user

        var iconInfo: BitmapInfo? = null
        val li = LauncherIcons.obtain(app.context)
        if (bitmap is Bitmap) {
            iconInfo = li.createIconBitmap(bitmap)
        } else {
            val extra = data.getParcelableExtra(
                Intent.EXTRA_SHORTCUT_ICON_RESOURCE, Parcelable::class.java)
            if (extra is Intent.ShortcutIconResource) {
                info.iconResource = extra
                iconInfo = li.createIconBitmap(extra)
            }
        }
        li.recycle()

        if (iconInfo == null) {
            iconInfo = app.iconCache.getDefaultIcon(info.user)
        }
        info.applyFrom(iconInfo)

        val title = Utilities.trim(name)
        info.title = title
        info.contentDescription = title?.let {
            app.context.packageManager.getUserBadgedLabel(it, info.user)
        }
        info.intent = intent
        return info
    }
}
