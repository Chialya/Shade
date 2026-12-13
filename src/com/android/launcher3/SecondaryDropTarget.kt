package com.android.launcher3

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID
import android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.UserHandle
import android.os.UserManager
import android.util.ArrayMap
import android.util.AttributeSet
import android.util.Log
import android.view.View
import android.widget.Toast
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.ItemInfoWithIcon.Companion.FLAG_SYSTEM_MASK
import com.android.launcher3.ItemInfoWithIcon.Companion.FLAG_SYSTEM_NO
import com.android.launcher3.Launcher.OnResumeCallback
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP
import com.android.launcher3.accessibility.LauncherAccessibilityDelegate.Companion.RECONFIGURE
import com.android.launcher3.accessibility.LauncherAccessibilityDelegate.Companion.UNINSTALL
import com.android.launcher3.compat.LauncherAppsCompat
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.logging.FileLog
import com.android.launcher3.util.Themes
import java.net.URISyntaxException

/**
 * Drop target which provides a secondary option for an item.
 *    For app targets: shows as uninstall
 *    For configurable widgets: shows as setup
 */
open class SecondaryDropTarget @JvmOverloads constructor(
    context: Context, attrs: AttributeSet?, defStyle: Int = 0
) : ButtonDropTarget(context, attrs, defStyle), OnAlarmListener {

    private val mUninstallDisabledCache = ArrayMap<UserHandle, Boolean>(1)

    private val mCacheExpireAlarm: Alarm = Alarm()

    protected var mCurrentAccessibilityAction = -1

    init {
        mCacheExpireAlarm.setOnAlarmListener(this)
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        setupUi(UNINSTALL)
    }

    protected open fun setupUi(action: Int) {
        if (action == mCurrentAccessibilityAction) {
            return
        }
        mCurrentAccessibilityAction = action

        if (action == UNINSTALL) {
            mHoverColor = resources.getColor(R.color.uninstall_target_hover_tint, null)
            setDrawable(R.drawable.ic_uninstall_shadow)
            updateText(R.string.uninstall_drop_target_label)
        } else {
            mHoverColor = Themes.getColorAccent(context)
            setDrawable(R.drawable.ic_setup_shadow)
            updateText(R.string.gadget_setup_text)
        }
    }

    override fun onAlarm(alarm: Alarm) {
        mUninstallDisabledCache.clear()
    }

    override fun getAccessibilityAction(): Int {
        return mCurrentAccessibilityAction
    }

    override fun supportsDrop(info: ItemInfo?): Boolean {
        return supportsAccessibilityDrop(info, getViewUnderDrag(info))
    }

    override fun supportsAccessibilityDrop(info: ItemInfo?, view: View?): Boolean {
        if (view is AppWidgetHostView) {
            if (getReconfigurableWidgetId(view) != INVALID_APPWIDGET_ID) {
                setupUi(RECONFIGURE)
                return true
            }
            return false
        }
        info!!

        setupUi(UNINSTALL)
        var uninstallDisabled = mUninstallDisabledCache[info.user]
        if (uninstallDisabled == null) {
            val userManager = context.getSystemService(Context.USER_SERVICE) as UserManager
            val restrictions = userManager.getUserRestrictions(info.user)
            uninstallDisabled =
                restrictions.getBoolean(UserManager.DISALLOW_APPS_CONTROL, false) ||
                        restrictions.getBoolean(UserManager.DISALLOW_UNINSTALL_APPS, false)
            mUninstallDisabledCache[info.user] = uninstallDisabled
        }
        // Cancel any pending alarm and set cache expiry after some time
        mCacheExpireAlarm.setAlarm(CACHE_EXPIRE_TIMEOUT)
        if (uninstallDisabled) {
            return false
        }

        if (info is ItemInfoWithIcon) {
            if ((info.runtimeStatusFlags and FLAG_SYSTEM_MASK) != 0) {
                return (info.runtimeStatusFlags and FLAG_SYSTEM_NO) != 0
            }
        }
        return getUninstallTarget(info) != null
    }

    /**
     * @return the component name that should be uninstalled or null.
     */
    private fun getUninstallTarget(item: ItemInfo?): ComponentName? {
        var intent: Intent? = null
        var user: UserHandle? = null
        if (item != null &&
            item.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
        ) {
            intent = item.getIntent()
            user = item.user
        }
        if (intent != null) {
            val info = LauncherAppsCompat.getInstance(mLauncher)
                .resolveActivity(intent, user)
            if (info != null &&
                (info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0
            ) {
                return info.componentName
            }
        }
        return null
    }

    override fun onDrop(d: DragObject, options: DragOptions) {
        // Defer onComplete
        d.dragSource = DeferredOnComplete(d.dragSource!!, context)
        super.onDrop(d, options)
    }

    override fun completeDrop(d: DragObject) {
        val target = performDropAction(getViewUnderDrag(d.dragInfo), d.dragInfo)
        val deferred = d.dragSource
        if (deferred is DeferredOnComplete) {
            if (target != null) {
                deferred.mPackageName = target.packageName
                mLauncher.addOnResumeCallback(deferred)
            } else {
                deferred.sendFailure()
            }
        }
    }

    private fun getViewUnderDrag(info: ItemInfo?): View? {
        if (info is LauncherAppWidgetInfo && info.container == CONTAINER_DESKTOP) {
            val dragInfo = mLauncher.workspace.dragInfo
            if (dragInfo != null) {
                return dragInfo.cell
            }
        }
        return null
    }

    /**
     * Verifies that the view is an reconfigurable widget and returns the corresponding widget Id,
     * otherwise return `INVALID_APPWIDGET_ID`
     */
    private fun getReconfigurableWidgetId(view: View?): Int {
        if (view !is AppWidgetHostView) {
            return INVALID_APPWIDGET_ID
        }
        val widgetInfo = view.appWidgetInfo
        if (widgetInfo == null || widgetInfo.configure == null) {
            return INVALID_APPWIDGET_ID
        }
        if ((LauncherAppWidgetProviderInfo.fromProviderInfo(context, widgetInfo)
                .widgetFeatures and WIDGET_FEATURE_RECONFIGURABLE) == 0
        ) {
            return INVALID_APPWIDGET_ID
        }
        return view.appWidgetId
    }

    /**
     * Performs the drop action and returns the target component for the dragObject or null if
     * the action was not performed.
     */
    protected open fun performDropAction(view: View?, info: ItemInfo?): ComponentName? {
        if (mCurrentAccessibilityAction == RECONFIGURE) {
            val widgetId = getReconfigurableWidgetId(view)
            if (widgetId != INVALID_APPWIDGET_ID) {
                mLauncher.appWidgetHost.startConfigActivity(mLauncher, widgetId, -1)
            }
            return null
        }
        // else: mCurrentAccessibilityAction == UNINSTALL

        val cn = getUninstallTarget(info)
        if (cn == null) {
            // System applications cannot be installed. For now, show a toast explaining that.
            // We may give them the option of disabling apps this way.
            Toast.makeText(mLauncher, R.string.uninstall_system_app_text, Toast.LENGTH_SHORT).show()
            return null
        }
        try {
            val i = Intent.parseUri(mLauncher.getString(R.string.delete_package_intent), 0)
                .setData(Uri.fromParts("package", cn.packageName, cn.className))
                .putExtra(Intent.EXTRA_USER, info!!.user)
            mLauncher.startActivity(i)
            FileLog.d(TAG, "start uninstall activity " + cn.packageName)
            return cn
        } catch (e: URISyntaxException) {
            Log.e(TAG, "Failed to parse intent to start uninstall activity for item=$info")
            return null
        }
    }

    override fun onAccessibilityDrop(view: View?, item: ItemInfo?) {
        performDropAction(view, item)
    }

    /**
     * A wrapper around [DragSource] which delays the [onDropCompleted] action until
     * [onLauncherResume]
     */
    private inner class DeferredOnComplete(
        private val mOriginal: DragSource,
        private val mContext: Context
    ) : DragSource, OnResumeCallback {

        var mPackageName: String? = null
        private var mDragObject: DragObject? = null

        override fun onDropCompleted(target: View?, d: DragObject, success: Boolean) {
            mDragObject = d
        }

        override fun onLauncherResume() {
            val dragObject = mDragObject!!
            // We use MATCH_UNINSTALLED_PACKAGES as the app can be on SD card as well.
            if (LauncherAppsCompat.getInstance(mContext)
                    .getApplicationInfo(
                        mPackageName, PackageManager.MATCH_UNINSTALLED_PACKAGES,
                        dragObject.dragInfo!!.user
                    ) == null
            ) {
                dragObject.dragSource = mOriginal
                mOriginal.onDropCompleted(this@SecondaryDropTarget, dragObject, true)
            } else {
                sendFailure()
            }
        }

        fun sendFailure() {
            val dragObject = mDragObject!!
            dragObject.dragSource = mOriginal
            dragObject.cancelled = true
            mOriginal.onDropCompleted(this@SecondaryDropTarget, dragObject, false)
        }
    }

    companion object {
        private const val TAG = "SecondaryDropTarget"

        private const val CACHE_EXPIRE_TIMEOUT: Long = 5000
    }
}
