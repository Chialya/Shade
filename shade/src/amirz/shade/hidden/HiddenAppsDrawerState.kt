package amirz.shade.hidden

import android.content.Context
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import amirz.shade.util.AppReloader

class HiddenAppsDrawerState private constructor(private val mContext: Context) {
    var isRevealed: Boolean = false
        set(revealed) {
            if (field != revealed) {
                field = revealed
                MODEL_EXECUTOR.execute {
                    val reloader = AppReloader.get(mContext)
                    reloader.reload(reloader.hiddenApps())
                }
            }
        }

    fun toggleRevealed() {
        isRevealed = !isRevealed
    }

    companion object {
        private var sInstance: HiddenAppsDrawerState? = null

        @JvmStatic
        @Synchronized
        fun getInstance(context: Context): HiddenAppsDrawerState =
            sInstance ?: HiddenAppsDrawerState(context).also { sInstance = it }
    }
}
