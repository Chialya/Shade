package amirz.shade

import android.content.ComponentName
import android.content.Context
import android.os.UserHandle
import com.android.launcher3.AppFilter
import com.android.launcher3.BuildConfig
import amirz.shade.hidden.HiddenAppsDatabase
import amirz.shade.hidden.HiddenAppsDrawerState

@Suppress("unused")
class ShadeAppFilter(private val mContext: Context) : AppFilter() {
    private val mFilter: MutableSet<ComponentName> = HashSet()

    init {
        mFilter.add(ComponentName(BuildConfig.APPLICATION_ID, ShadeLauncher::class.java.name))
    }

    override fun shouldShowApp(app: ComponentName, user: UserHandle): Boolean {
        val revealed = HiddenAppsDrawerState.getInstance(mContext).isRevealed
        return !mFilter.contains(app) &&
                (revealed || !HiddenAppsDatabase.isHidden(mContext, app, user))
    }
}
