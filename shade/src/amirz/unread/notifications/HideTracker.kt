package amirz.unread.notifications

import android.content.Context
import android.os.Process
import android.os.UserHandle
import com.android.launcher3.compat.LauncherAppsCompat
import amirz.shade.hidden.HiddenAppsDatabase

class HideTracker(private val mContext: Context) {
    private val mApps: LauncherAppsCompat = LauncherAppsCompat.getInstance(mContext)
    private val mUser: UserHandle = Process.myUserHandle()

    internal fun allActivitiesHidden(pkg: String): Boolean {
        val aiList = mApps.getActivityList(pkg, mUser)
        if (aiList.isNotEmpty()) {
            for (info in aiList) {
                if (!HiddenAppsDatabase.isHidden(mContext, info.componentName, mUser)) {
                    return false
                }
            }
            return true
        }
        return false
    }
}
