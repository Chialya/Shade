package amirz.shade.customization

import android.content.Context
import android.view.View
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.popup.SystemShortcut
import com.android.launcher3.popup.SystemShortcutFactory
import com.android.launcher3.util.PackageManagerHelper

@Suppress("unused", "UNUSED_PARAMETER")
class ShadeShortcutFactory(context: Context) : SystemShortcutFactory(
    BottomSheetShortcut(),
    SystemShortcut.Widgets(),
    SystemShortcut.Install()
) {
    private class BottomSheetShortcut :
        SystemShortcut<Launcher>(R.drawable.ic_info_no_shadow, R.string.app_info_drop_target_label) {

        override fun getOnClickListener(launcher: Launcher, itemInfo: ItemInfo): View.OnClickListener {
            val onClickMore = View.OnClickListener { v -> onClickMore(launcher, itemInfo, v) }
            return object : View.OnClickListener {
                private var cbs: InfoBottomSheet? = null

                override fun onClick(v: View) {
                    if (cbs == null) {
                        dismissMenu(launcher)
                        cbs = (launcher.layoutInflater.inflate(
                            R.layout.app_info_bottom_sheet,
                            launcher.dragLayer,
                            false) as InfoBottomSheet).also {
                            it.setOnAppInfoClick(onClickMore)
                            it.populateAndShow(itemInfo)
                        }
                    }
                }
            }
        }

        private fun dismissMenu(launcher: Launcher) {
            dismissTaskMenuView(launcher)
        }

        private fun onClickMore(launcher: Launcher, itemInfo: ItemInfo, view: View) {
            dismissMenu(launcher)
            val sourceBounds = launcher.getViewBounds(view)
            val opts = launcher.appTransitionManager
                .getActivityLaunchOptions(launcher, view).toBundle()
            PackageManagerHelper(launcher).startDetailsActivityForInfo(itemInfo, sourceBounds, opts)
        }
    }
}
