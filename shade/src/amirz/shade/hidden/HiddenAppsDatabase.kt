package amirz.shade.hidden

import android.content.ComponentName
import android.content.Context
import android.os.UserHandle
import com.android.launcher3.ItemInfo
import com.android.launcher3.Utilities
import com.android.launcher3.util.ComponentKey

object HiddenAppsDatabase {
    private const val KEY_HIDDEN = "pref_hidden_apps"

    @JvmStatic
    fun isHidden(context: Context, app: ComponentName?, user: UserHandle?): Boolean {
        val hiddenSet = Utilities.getPrefs(context).getStringSet(KEY_HIDDEN, emptySet())!!
        return hiddenSet.contains(ComponentKey(app, user).toString())
    }

    @JvmStatic
    fun isHidden(context: Context, item: ItemInfo): Boolean =
        isHidden(context, item.targetComponent, item.user)

    @JvmStatic
    fun setHidden(context: Context, app: ComponentName?, user: UserHandle?, hidden: Boolean) {
        val prefs = Utilities.getPrefs(context)
        val set = HashSet(prefs.getStringSet(KEY_HIDDEN, emptySet())!!)
        val key = ComponentKey(app, user).toString()
        if (hidden) {
            set.add(key)
        } else {
            set.remove(key)
        }
        prefs.edit().putStringSet(KEY_HIDDEN, set).apply()
    }

    @JvmStatic
    fun setHidden(context: Context, item: ItemInfo, hidden: Boolean) {
        setHidden(context, item.targetComponent, item.user, hidden)
    }
}
