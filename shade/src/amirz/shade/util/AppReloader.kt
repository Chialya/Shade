package amirz.shade.util

import android.content.Context
import android.os.UserHandle
import com.android.launcher3.ItemInfo
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherModel
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.shortcuts.DeepShortcutManager
import com.android.launcher3.util.ComponentKey
import amirz.shade.hidden.HiddenAppsDatabase

class AppReloader private constructor(private val mContext: Context) {
    private val mModel: LauncherModel = LauncherAppState.getInstance(mContext).model
    private val mUsers: UserManagerCompat = UserManagerCompat.getInstance(mContext)
    private val mShortcuts: DeepShortcutManager = DeepShortcutManager.getInstance(mContext)
    private val mApps: LauncherAppsCompat = LauncherAppsCompat.getInstance(mContext)

    fun hiddenApps(): Set<ComponentKey> = matchFilter { key ->
        HiddenAppsDatabase.isHidden(mContext, key.componentName, key.user)
    }

    private fun matchFilter(shouldReload: (ComponentKey) -> Boolean): Set<ComponentKey> {
        val reloadKeys = HashSet<ComponentKey>()
        for (user in mUsers.userProfiles) {
            for (info in mApps.getActivityList(null, user)) {
                val key = ComponentKey(info.componentName, info.user)
                if (shouldReload(key)) {
                    reloadKeys.add(key)
                }
            }
        }
        return reloadKeys
    }

    fun reload() {
        for (user in mUsers.userProfiles) {
            val pkgsSet = HashSet<String>()
            for (info in mApps.getActivityList(null, user)) {
                pkgsSet.add(info.componentName.packageName)
            }
            for (pkg in pkgsSet) {
                reload(user, pkg)
            }
        }
    }

    fun reload(item: ItemInfo) {
        reload(item.user, item.targetComponent!!.packageName)
    }

    fun reload(key: ComponentKey) {
        reload(key.user, key.componentName.packageName)
    }

    fun reload(keys: Collection<ComponentKey>) {
        for (key in keys) {
            reload(key)
        }
    }

    private fun reload(user: UserHandle, pkg: String) {
        mModel.onPackageChanged(pkg, user)
        val shortcuts = mShortcuts.queryForPinnedShortcuts(pkg, user)
        if (shortcuts.isNotEmpty()) {
            mModel.updatePinnedShortcuts(pkg, shortcuts, user)
        }
    }

    companion object {
        private var sInstance: AppReloader? = null

        @JvmStatic
        @Synchronized
        fun get(context: Context): AppReloader =
            sInstance ?: AppReloader(context).also { sInstance = it }
    }
}
