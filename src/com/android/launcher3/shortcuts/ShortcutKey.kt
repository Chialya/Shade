package com.android.launcher3.shortcuts

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.os.UserHandle
import com.android.launcher3.ItemInfo
import com.android.launcher3.util.ComponentKey

/**
 * A key that uniquely identifies a shortcut using its package, id, and user handle.
 */
open class ShortcutKey(componentName: ComponentName?, user: UserHandle?) :
    ComponentKey(componentName, user) {

    // Use the id as the class name.
    constructor(packageName: String?, user: UserHandle?, id: String?) :
        this(ComponentName(packageName!!, id!!), user)

    val id: String
        get() = componentName.className

    companion object {
        const val EXTRA_SHORTCUT_ID = "shortcut_id"
        private const val INTENT_CATEGORY = "com.android.launcher3.DEEP_SHORTCUT"

        @JvmStatic
        fun fromInfo(shortcutInfo: ShortcutInfo): ShortcutKey =
            ShortcutKey(shortcutInfo.`package`, shortcutInfo.userHandle, shortcutInfo.id)

        @JvmStatic
        fun fromIntent(intent: Intent, user: UserHandle?): ShortcutKey {
            val shortcutId = intent.getStringExtra(EXTRA_SHORTCUT_ID)
            return ShortcutKey(intent.`package`, user, shortcutId)
        }

        @JvmStatic
        fun fromItemInfo(info: ItemInfo): ShortcutKey = fromIntent(info.getIntent()!!, info.user)

        @JvmStatic
        fun makeIntent(si: ShortcutInfo): Intent {
            return Intent(Intent.ACTION_MAIN)
                .addCategory(INTENT_CATEGORY)
                .setComponent(si.activity)
                .setPackage(si.`package`)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                .putExtra(EXTRA_SHORTCUT_ID, si.id)
        }
    }
}
