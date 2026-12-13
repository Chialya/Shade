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

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.text.TextUtils
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.icons.cache.BaseIconCache
import com.android.launcher3.shortcuts.ShortcutKey
import com.android.launcher3.uioverrides.UiFactory
import com.android.launcher3.util.ContentWriter

/**
 * Represents a launchable icon on the workspaces and in folders.
 */
open class WorkspaceItemInfo : ItemInfoWithIcon {

    /**
     * The intent used to start the application.
     */
    @JvmField var intent: Intent? = null

    /**
     * If isShortcut=true and customIcon=false, this contains a reference to the
     * shortcut icon as an application's resource.
     */
    @JvmField var iconResource: Intent.ShortcutIconResource? = null

    /**
     * A message to display when the user tries to start a disabled shortcut.
     * This is currently only used for deep shortcuts.
     */
    @JvmField var disabledMessage: CharSequence? = null

    @JvmField var status = 0

    /**
     * A set of person's Id associated with the WorkspaceItemInfo, this is only used if the item
     * represents a deep shortcut.
     */
    var personKeys: Array<String> = Utilities.EMPTY_STRING_ARRAY
        private set

    /**
     * The installation progress [0-100] of the package that this shortcut represents.
     */
    var installProgress = 0
        private set

    constructor() {
        itemType = Favorites.ITEM_TYPE_SHORTCUT
    }

    constructor(info: WorkspaceItemInfo) : super(info) {
        title = info.title
        intent = Intent(info.intent)
        iconResource = info.iconResource
        status = info.status
        installProgress = info.installProgress
        personKeys = info.personKeys.clone()
    }

    /** TODO: Remove this.  It's only called by ApplicationInfo.makeWorkspaceItem.  */
    constructor(info: AppInfo) : super(info) {
        title = Utilities.trim(info.title)
        intent = Intent(info.intent)
    }

    /**
     * Creates a [WorkspaceItemInfo] from a [ShortcutInfo].
     */
    constructor(shortcutInfo: ShortcutInfo, context: Context) {
        user = shortcutInfo.userHandle
        itemType = Favorites.ITEM_TYPE_DEEP_SHORTCUT
        updateFromDeepShortcutInfo(shortcutInfo, context)
    }

    override fun onAddToDatabase(writer: ContentWriter) {
        super.onAddToDatabase(writer)
        writer.put(Favorites.TITLE, title)
            .put(Favorites.INTENT, getIntent())
            .put(Favorites.RESTORED, status)

        if (!usingLowResIcon()) {
            writer.putIcon(iconBitmap, user)
        }
        iconResource?.let {
            writer.put(Favorites.ICON_PACKAGE, it.packageName)
                .put(Favorites.ICON_RESOURCE, it.resourceName)
        }
    }

    override fun getIntent(): Intent? {
        return intent
    }

    fun hasStatusFlag(flag: Int): Boolean {
        return (status and flag) != 0
    }

    val isPromise: Boolean
        get() = hasStatusFlag(FLAG_RESTORED_ICON or FLAG_AUTOINSTALL_ICON)

    fun hasPromiseIconUi(): Boolean {
        return isPromise && !hasStatusFlag(FLAG_SUPPORTS_WEB_UI)
    }

    fun setInstallProgress(progress: Int) {
        installProgress = progress
        status = status or FLAG_INSTALL_SESSION_ACTIVE
    }

    fun updateFromDeepShortcutInfo(shortcutInfo: ShortcutInfo, context: Context) {
        // {@link ShortcutInfo#getActivity} can change during an update. Recreate the intent
        intent = ShortcutKey.makeIntent(shortcutInfo)
        title = shortcutInfo.shortLabel

        var label = shortcutInfo.longLabel
        if (TextUtils.isEmpty(label)) {
            label = shortcutInfo.shortLabel
        }
        contentDescription = label?.let { context.packageManager.getUserBadgedLabel(it, user) }
        runtimeStatusFlags = if (shortcutInfo.isEnabled) {
            runtimeStatusFlags and FLAG_DISABLED_BY_PUBLISHER.inv()
        } else {
            runtimeStatusFlags or FLAG_DISABLED_BY_PUBLISHER
        }
        disabledMessage = shortcutInfo.disabledMessage

        val persons = UiFactory.getPersons(shortcutInfo)
        personKeys = if (persons.isEmpty()) Utilities.EMPTY_STRING_ARRAY
        else persons.map { it.key!! }.sorted().toTypedArray()
    }

    /** Returns the WorkspaceItemInfo id associated with the deep shortcut.  */
    val deepShortcutId: String?
        get() = if (itemType == Favorites.ITEM_TYPE_DEEP_SHORTCUT)
            getIntent()!!.getStringExtra(ShortcutKey.EXTRA_SHORTCUT_ID)
        else null

    override val targetComponent: ComponentName?
        get() {
            val cn = super.targetComponent
            if (cn == null && (itemType == Favorites.ITEM_TYPE_SHORTCUT ||
                        hasStatusFlag(FLAG_SUPPORTS_WEB_UI or FLAG_AUTOINSTALL_ICON or FLAG_RESTORED_ICON))
            ) {
                // Legacy shortcuts and promise icons with web UI may not have a componentName but just
                // a packageName. In that case create a dummy componentName instead of adding additional
                // check everywhere.
                val pkg = intent?.getPackage()
                return if (pkg == null) null else ComponentName(pkg, BaseIconCache.EMPTY_CLASS_NAME)
            }
            return cn
        }

    override fun clone(): ItemInfoWithIcon {
        return WorkspaceItemInfo(this)
    }

    companion object {
        const val DEFAULT = 0

        /**
         * The shortcut was restored from a backup and it not ready to be used. This is automatically
         * set during backup/restore
         */
        const val FLAG_RESTORED_ICON = 1

        /**
         * The icon was added as an auto-install app, and is not ready to be used. This flag can't
         * be present along with [FLAG_RESTORED_ICON], and is set during default layout
         * parsing.
         *
         * OR this icon was added due to it being an active install session created by the user.
         */
        const val FLAG_AUTOINSTALL_ICON = 1 shl 1

        /**
         * The icon is being installed. If [FLAG_RESTORED_ICON] or [FLAG_AUTOINSTALL_ICON]
         * is set, then the icon is either being installed or is in a broken state.
         */
        const val FLAG_INSTALL_SESSION_ACTIVE = 1 shl 2

        /**
         * Indicates that the widget restore has started.
         */
        const val FLAG_RESTORE_STARTED = 1 shl 3

        /**
         * Web UI supported.
         */
        const val FLAG_SUPPORTS_WEB_UI = 1 shl 4
    }
}
