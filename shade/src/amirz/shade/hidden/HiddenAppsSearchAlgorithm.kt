package amirz.shade.hidden

import android.content.Context
import com.android.launcher3.AppInfo
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState
import com.android.launcher3.R
import com.android.launcher3.allapps.AllAppsStore
import com.android.launcher3.allapps.AppInfoComparator
import com.android.launcher3.allapps.search.AllAppsSearchBarController
import com.android.launcher3.allapps.search.DefaultAppSearchAlgorithm
import com.android.launcher3.allapps.search.DefaultAppSearchAlgorithm.StringMatcher
import com.android.launcher3.util.ComponentKey
import java.util.Locale

class HiddenAppsSearchAlgorithm(
    private val mContext: Context,
    private val mApps: AllAppsStore
) : DefaultAppSearchAlgorithm(emptyList()) {
    private val mAppNameComparator = AppInfoComparator(mContext)
    private val mKeyGlobal =
        mContext.getString(R.string.search_hidden_global).lowercase(Locale.getDefault())
    private val mKeyTranslated =
        mContext.getString(R.string.search_hidden).lowercase(Locale.getDefault())

    override fun cancel(interruptActiveRequests: Boolean) {
        super.cancel(interruptActiveRequests)
        if (interruptActiveRequests && Launcher.getLauncher(mContext)
                .stateManager.state === LauncherState.ALL_APPS) {
            HiddenAppsDrawerState.getInstance(mContext).isRevealed = false
        }
    }

    override fun doSearch(query: String, callback: AllAppsSearchBarController.Callbacks) {
        val trimmedLowerCase = query.trim().lowercase(Locale.getDefault())
        val showHidden = trimmedLowerCase == mKeyGlobal || trimmedLowerCase == mKeyTranslated
        HiddenAppsDrawerState.getInstance(mContext).isRevealed = showHidden

        val result = getTitleMatchResult(query, showHidden)
        mResultHandler.post { callback.onSearchResult(query, result) }
    }

    private fun getTitleMatchResult(query: String, showHidden: Boolean): ArrayList<ComponentKey> {
        // Do an intersection of the words in the query and each title, and filter out all the
        // apps that don't match all of the words in the query.
        val queryTextLower = query.lowercase(Locale.getDefault())
        val result = ArrayList<AppInfo>()
        val matcher = StringMatcher.getInstance()
        for (info in mApps.apps) {
            if (DefaultAppSearchAlgorithm.matches(info, queryTextLower, matcher) || (showHidden &&
                    HiddenAppsDatabase.isHidden(mContext, info.componentName, info.user))) {
                result.add(info)
            }
        }
        result.sortWith(mAppNameComparator)

        val resultKeys = ArrayList<ComponentKey>()
        for (appInfo in result) {
            resultKeys.add(appInfo.toComponentKey())
        }
        return resultKeys
    }
}
