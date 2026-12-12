
package com.android.launcher3.util

import android.os.UserHandle
import android.service.notification.StatusBarNotification
import com.android.launcher3.ItemInfo
import java.util.Arrays

/** Creates a hash key based on package name and user.  */
open class PackageUserKey(packageName: String?, user: UserHandle?) {

    @JvmField
    var mPackageName: String? = null
    @JvmField
    var mUser: UserHandle? = null
    private var mHashCode = 0

    init {
        update(packageName, user)
    }

    fun update(packageName: String?, user: UserHandle?) {
        mPackageName = packageName
        mUser = user
        mHashCode = Arrays.hashCode(arrayOf<Any?>(packageName, user))
    }

    /**
     * This should only be called to avoid new object creations in a loop.
     * @return Whether this PackageUserKey was successfully updated - it shouldn't be used if not.
     */
    fun updateFromItemInfo(info: ItemInfo): Boolean {
        val cn = info.getTargetComponent() ?: return false
        if (ShortcutUtil.supportsShortcuts(info)) {
            update(cn.packageName, info.user)
            return true
        }
        return false
    }

    override fun hashCode(): Int = mHashCode

    override fun equals(other: Any?): Boolean {
        if (other !is PackageUserKey) return false
        return mPackageName == other.mPackageName && mUser == other.mUser
    }

    companion object {
        @JvmStatic
        fun fromItemInfo(info: ItemInfo): PackageUserKey? {
            val cn = info.getTargetComponent() ?: return null
            return PackageUserKey(cn.packageName, info.user)
        }

        @JvmStatic
        fun fromNotification(notification: StatusBarNotification): PackageUserKey {
            return PackageUserKey(notification.packageName, notification.user)
        }
    }
}
