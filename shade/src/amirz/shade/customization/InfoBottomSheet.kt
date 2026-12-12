@file:Suppress("DEPRECATION")

package amirz.shade.customization

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.FragmentManager
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.RecyclerView
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.THREAD_POOL_EXECUTOR
import com.android.launcher3.widget.WidgetsBottomSheet

class InfoBottomSheet @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : WidgetsBottomSheet(context, attrs, defStyleAttr) {
    private val mFragmentManager: FragmentManager = Launcher.getLauncher(context).supportFragmentManager
    private var mOnAppInfoClick: View.OnClickListener? = null

    fun setOnAppInfoClick(onclick: View.OnClickListener) {
        mOnAppInfoClick = onclick
    }

    override fun populateAndShow(itemInfo: ItemInfo) {
        super.populateAndShow(itemInfo)

        val title = findViewById<TextView>(R.id.title)
        title.text = itemInfo.title
        title.setOnLongClickListener {
            val cm = context.getSystemService(ClipboardManager::class.java)
            if (cm != null) {
                val str = itemInfo.targetComponent!!.flattenToString()
                cm.setPrimaryClip(ClipData.newPlainText(CLIP_LABEL, str))
            }
            false
        }

        // Use a proxy so we can update the reference at runtime.
        val l = View.OnClickListener { v -> mOnAppInfoClick!!.onClick(v) }

        val fragment = mFragmentManager.findFragmentById(R.id.sheet_prefs) as PrefsFragment
        fragment.loadForApp(itemInfo, l) { handleClose(true) }
    }

    public override fun onDetachedFromWindow() {
        val pf = mFragmentManager.findFragmentById(R.id.sheet_prefs)
        if (pf != null) {
            mFragmentManager.beginTransaction()
                .remove(pf)
                .commitAllowingStateLoss()
        }
        super.onDetachedFromWindow()
    }

    override fun onWidgetsBound() {}

    class PrefsFragment : PreferenceFragmentCompat(), Preference.OnPreferenceClickListener {
        private var mContext: Context? = null
        private var mComponent: ComponentName? = null
        private var mKey: ComponentKey? = null
        private var mOnMoreClick: View.OnClickListener? = null
        private var mAnimatedClose: Runnable? = null

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            mContext = activity
        }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            addPreferencesFromResource(R.xml.app_info_preferences)
        }

        override fun onCreateRecyclerView(
            inflater: LayoutInflater,
            parent: ViewGroup,
            savedInstanceState: Bundle?
        ): RecyclerView {
            val view = super.onCreateRecyclerView(inflater, parent, savedInstanceState)
            view.overScrollMode = View.OVER_SCROLL_NEVER
            return view
        }

        override fun onResume() {
            super.onResume()
            val close = mAnimatedClose
            if (close != null && !isEnabled()) {
                close.run()
            }
        }

        private fun isEnabled(): Boolean {
            val key = mKey ?: return false
            try {
                return LauncherAppsCompat.getInstance(Launcher.getLauncher(mContext))
                    .isActivityEnabledForProfile(key.componentName, key.user)
            } catch (ignored: Exception) {
            }
            return false
        }

        fun loadForApp(
            itemInfo: ItemInfo,
            onMoreClick: View.OnClickListener,
            animatedClose: Runnable
        ) {
            val component = itemInfo.targetComponent
            mComponent = component
            mKey = ComponentKey(component, itemInfo.user)
            mOnMoreClick = onMoreClick
            mAnimatedClose = animatedClose

            THREAD_POOL_EXECUTOR.execute {
                val context = mContext!!
                val extractor = MetadataExtractor(context, component!!)
                val source = extractor.getSource()
                val lastUpdate: CharSequence = extractor.getLastUpdate()
                val version: CharSequence = context.getString(
                    R.string.app_info_version_value,
                    extractor.getVersionName(),
                    extractor.versionCode)
                val marketIntent = extractor.marketIntent

                MAIN_EXECUTOR.execute {
                    val sourcePref = findPreference<Preference>(KEY_SOURCE)!!
                    val lastUpdatePref = findPreference<Preference>(KEY_LAST_UPDATE)!!
                    val versionPref = findPreference<Preference>(KEY_VERSION)!!
                    val morePref = findPreference<Preference>(KEY_MORE)!!

                    sourcePref.summary = source
                    lastUpdatePref.summary = lastUpdate
                    versionPref.summary = version
                    morePref.onPreferenceClickListener = this

                    if (marketIntent != null) {
                        sourcePref.setOnPreferenceClickListener { tryStartActivity(marketIntent) }
                    }
                }
            }
        }

        private fun tryStartActivity(intent: android.content.Intent): Boolean {
            val launcher = Launcher.getLauncher(mContext)
            val opts = launcher.appTransitionManager
                .getActivityLaunchOptions(launcher, view)
                .toBundle()
            try {
                launcher.startActivity(intent, opts)
            } catch (ignored: Exception) {
            }
            return false
        }

        override fun onPreferenceClick(preference: Preference): Boolean {
            mOnMoreClick!!.onClick(view)
            return false
        }

        private companion object {
            const val KEY_SOURCE = "pref_app_info_source"
            const val KEY_LAST_UPDATE = "pref_app_info_last_update"
            const val KEY_VERSION = "pref_app_info_version"
            const val KEY_MORE = "pref_app_info_more"
        }
    }

    private companion object {
        const val CLIP_LABEL = "ComponentName"
    }
}
