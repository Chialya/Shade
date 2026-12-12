package com.android.launcher3.popup

import android.app.ActivityOptions
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageView
import android.widget.TextView
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.BaseDraggingActivity
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.WorkspaceItemInfo
import com.android.launcher3.util.InstantAppResolver
import com.android.launcher3.util.PackageManagerHelper
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.widget.WidgetsBottomSheet

/**
 * Represents a system shortcut for a given app. The shortcut should have a label and icon, and an
 * onClickListener that depends on the item that the shortcut services.
 *
 * Example system shortcuts, defined as inner classes, include Widgets and AppInfo.
 * @param <T>
 */
abstract class SystemShortcut<T : BaseDraggingActivity> : ItemInfo {
    private val mIconResId: Int
    private val mLabelResId: Int
    private val mIcon: Icon?
    private val mLabel: CharSequence?
    private val mContentDescription: CharSequence?
    private val mAccessibilityActionId: Int

    constructor(iconResId: Int, labelResId: Int) : super() {
        mIconResId = iconResId
        mLabelResId = labelResId
        mAccessibilityActionId = labelResId
        mIcon = null
        mLabel = null
        mContentDescription = null
    }

    constructor(
        icon: Icon?, label: CharSequence?, contentDescription: CharSequence?,
        accessibilityActionId: Int
    ) : super() {
        mIcon = icon
        mLabel = label
        mContentDescription = contentDescription
        mAccessibilityActionId = accessibilityActionId
        mIconResId = 0
        mLabelResId = 0
    }

    constructor(other: SystemShortcut<*>) : super() {
        mIconResId = other.mIconResId
        mLabelResId = other.mLabelResId
        mIcon = other.mIcon
        mLabel = other.mLabel
        mContentDescription = other.mContentDescription
        mAccessibilityActionId = other.mAccessibilityActionId
    }

    /**
     * Should be in the left group of icons in app's context menu header.
     */
    open fun isLeftGroup(): Boolean = false

    fun setIconAndLabelFor(iconView: View, labelView: TextView) {
        if (mIcon != null) {
            mIcon.loadDrawableAsync(iconView.context,
                Icon.OnDrawableLoadedListener { d -> iconView.background = d },
                Handler(Looper.getMainLooper()))
        } else {
            iconView.setBackgroundResource(mIconResId)
        }

        if (mLabel != null) {
            labelView.text = mLabel
        } else {
            labelView.setText(mLabelResId)
        }
    }

    fun setIconAndContentDescriptionFor(view: ImageView) {
        if (mIcon != null) {
            mIcon.loadDrawableAsync(view.context,
                Icon.OnDrawableLoadedListener { d -> view.setImageDrawable(d) },
                Handler(Looper.getMainLooper()))
        } else {
            view.setImageResource(mIconResId)
        }

        view.contentDescription = getContentDescription(view.context)
    }

    private fun getContentDescription(context: Context): CharSequence =
        mContentDescription ?: context.getText(mLabelResId)

    fun createAccessibilityAction(context: Context): AccessibilityNodeInfo.AccessibilityAction =
        AccessibilityNodeInfo.AccessibilityAction(mAccessibilityActionId,
            getContentDescription(context))

    fun hasHandlerForAction(action: Int): Boolean = mAccessibilityActionId == action

    abstract fun getOnClickListener(activity: T, itemInfo: ItemInfo): View.OnClickListener?

    open class Widgets : SystemShortcut<Launcher>(
        R.drawable.ic_widget, R.string.widget_button_text) {

        override fun getOnClickListener(launcher: Launcher, itemInfo: ItemInfo): View.OnClickListener? {
            val component = itemInfo.targetComponent ?: return null
            val widgets = launcher.popupDataProvider.getWidgetsForPackageUser(
                PackageUserKey(component.packageName, itemInfo.user)) ?: return null
            return View.OnClickListener {
                AbstractFloatingView.closeAllOpenViews(launcher)
                val widgetsBottomSheet = launcher.layoutInflater.inflate(
                    R.layout.widgets_bottom_sheet, launcher.dragLayer, false) as WidgetsBottomSheet
                widgetsBottomSheet.populateAndShow(itemInfo)
            }
        }
    }

    open class AppInfo : SystemShortcut<BaseDraggingActivity>(
        R.drawable.ic_info_no_shadow, R.string.app_info_drop_target_label) {

        override fun getOnClickListener(
            activity: BaseDraggingActivity, itemInfo: ItemInfo
        ): View.OnClickListener? {
            return View.OnClickListener { view ->
                dismissTaskMenuView(activity)
                val sourceBounds = activity.getViewBounds(view)
                PackageManagerHelper(activity).startDetailsActivityForInfo(
                    itemInfo, sourceBounds, ActivityOptions.makeBasic().toBundle())
            }
        }
    }

    open class Install : SystemShortcut<BaseDraggingActivity>(
        R.drawable.ic_install_no_shadow, R.string.install_drop_target_label) {

        override fun getOnClickListener(
            activity: BaseDraggingActivity, itemInfo: ItemInfo
        ): View.OnClickListener? {
            val supportsWebUI = itemInfo is WorkspaceItemInfo &&
                itemInfo.hasStatusFlag(WorkspaceItemInfo.FLAG_SUPPORTS_WEB_UI)
            var isInstantApp = false
            if (itemInfo is com.android.launcher3.AppInfo) {
                isInstantApp = InstantAppResolver.newInstance(activity).isInstantApp(itemInfo)
            }
            val enabled = supportsWebUI || isInstantApp
            if (!enabled) {
                return null
            }
            return createOnClickListener(activity, itemInfo)
        }

        fun createOnClickListener(
            activity: BaseDraggingActivity, itemInfo: ItemInfo
        ): View.OnClickListener {
            return View.OnClickListener { view ->
                val intent = PackageManagerHelper(view.context).getMarketIntent(
                    itemInfo.targetComponent!!.packageName)
                activity.startActivitySafely(view, intent, itemInfo, null)
                AbstractFloatingView.closeAllOpenViews(activity)
            }
        }
    }

    companion object {
        @JvmStatic
        fun dismissTaskMenuView(activity: BaseDraggingActivity) {
            AbstractFloatingView.closeOpenViews(activity, true,
                AbstractFloatingView.TYPE_ALL and AbstractFloatingView.TYPE_REBIND_SAFE.inv())
        }
    }
}
