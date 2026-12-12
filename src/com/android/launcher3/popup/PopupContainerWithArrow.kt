/*
 * Copyright (C) 2016 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.launcher3.popup

import android.animation.AnimatorSet
import android.animation.LayoutTransition
import android.content.Context
import android.graphics.Point
import android.graphics.PointF
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.Log
import android.util.Pair
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.BubbleTextView
import com.android.launcher3.DragSource
import com.android.launcher3.DropTarget
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.ItemInfo
import com.android.launcher3.ItemInfoWithIcon
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.Utilities.squaredHypot
import com.android.launcher3.Utilities.squaredTouchSlop
import com.android.launcher3.accessibility.LauncherAccessibilityDelegate
import com.android.launcher3.accessibility.ShortcutMenuAccessibilityDelegate
import com.android.launcher3.dot.DotInfo
import com.android.launcher3.dragndrop.DragController
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.notification.NotificationInfo
import com.android.launcher3.notification.NotificationItemView
import com.android.launcher3.notification.NotificationKeyData
import com.android.launcher3.popup.PopupDataProvider.PopupDataChangeListener
import com.android.launcher3.popup.PopupPopulator.MAX_SHORTCUTS
import com.android.launcher3.popup.PopupPopulator.MAX_SHORTCUTS_IF_NOTIFICATIONS
import com.android.launcher3.shortcuts.DeepShortcutView
import com.android.launcher3.shortcuts.ShortcutDragPreviewProvider
import com.android.launcher3.testing.TestProtocol
import com.android.launcher3.touch.ItemClickHandler
import com.android.launcher3.touch.ItemLongClickListener
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.util.ShortcutUtil
import java.util.function.Predicate

/**
 * A container for shortcuts to deep links and notifications associated with an app.
 */
open class PopupContainerWithArrow @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : ArrowPopup(context, attrs, defStyleAttr), DragSource,
    DragController.DragListener, View.OnLongClickListener,
    View.OnTouchListener, PopupDataChangeListener {

    private val mShortcuts: MutableList<DeepShortcutView> = ArrayList()
    private val mInterceptTouchDown = PointF()
    @JvmField
    protected val mIconLastTouchPos = Point()

    private val mStartDragThreshold: Int =
        resources.getDimensionPixelSize(R.dimen.deep_shortcuts_start_drag_threshold)
    private val mAccessibilityDelegate: LauncherAccessibilityDelegate =
        ShortcutMenuAccessibilityDelegate(mLauncher)

    private var mOriginalIcon: BubbleTextView? = null
    private var mNotificationItemView: NotificationItemView? = null
    private var mNumNotifications = 0

    private var mSystemShortcutContainer: ViewGroup? = null

    override fun getAccessibilityDelegate(): LauncherAccessibilityDelegate = mAccessibilityDelegate

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mLauncher.popupDataProvider.setChangeListener(this)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mLauncher.popupDataProvider.setChangeListener(null)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            mInterceptTouchDown.set(ev.x, ev.y)
        }
        if (mNotificationItemView?.onInterceptTouchEvent(ev) == true) {
            return true
        }
        // Stop sending touch events to deep shortcut views if user moved beyond touch slop.
        return squaredHypot(mInterceptTouchDown.x - ev.x, mInterceptTouchDown.y - ev.y) >
            squaredTouchSlop(context)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val notificationItemView = mNotificationItemView
        if (notificationItemView != null) {
            return notificationItemView.onTouchEvent(ev) || super.onTouchEvent(ev)
        }
        return super.onTouchEvent(ev)
    }

    override fun isOfType(type: Int): Boolean = (type and TYPE_ACTION_POPUP) != 0

    fun getItemClickListener(): OnClickListener = OnClickListener { view ->
        ItemClickHandler.INSTANCE.onClick(view)
        close(true)
    }

    override fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            val dl = getPopupContainer()
            if (!dl.isEventOverView(this, ev)) {
                close(true)

                // We let touches on the original icon go through so that users can launch
                // the app with one tap if they don't find a shortcut they want.
                val originalIcon = mOriginalIcon
                return originalIcon == null || !dl.isEventOverView(originalIcon, ev)
            }
        }
        return false
    }

    override fun onInflationComplete(isReversed: Boolean) {
        if (isReversed) {
            mNotificationItemView?.inverseGutterMargin()
        }

        // Update dividers
        val count = childCount
        var lastView: DeepShortcutView? = null
        for (i in 0 until count) {
            val view = getChildAt(i)
            if (view.visibility == VISIBLE && view is DeepShortcutView) {
                lastView?.setDividerVisibility(VISIBLE)
                lastView = view
                lastView.setDividerVisibility(INVISIBLE)
            }
        }
    }

    protected open fun populateAndShow(
        icon: BubbleTextView, item: ItemInfo, factory: SystemShortcutFactory
    ) {
        if (TestProtocol.sDebugTracing) {
            Log.d(TestProtocol.NO_CONTEXT_MENU, "populateAndShow")
        }
        val popupDataProvider = mLauncher.popupDataProvider
        populateAndShow(icon,
            popupDataProvider.getShortcutCountForItem(item),
            popupDataProvider.getNotificationKeysForItem(item),
            factory.getEnabledShortcuts(mLauncher, item))
    }

    fun getSystemShortcutContainerForTesting(): ViewGroup? = mSystemShortcutContainer

    protected open fun populateAndShow(
        originalIcon: BubbleTextView, shortcutCount: Int,
        notificationKeys: List<NotificationKeyData>, systemShortcuts: List<SystemShortcut<*>>
    ) {
        mNumNotifications = notificationKeys.size
        mOriginalIcon = originalIcon

        // Add views
        if (mNumNotifications > 0) {
            // Add notification entries
            View.inflate(context, R.layout.notification_content, this)
            val notificationItemView = NotificationItemView(this)
            mNotificationItemView = notificationItemView
            if (mNumNotifications == 1) {
                notificationItemView.removeFooter()
            }
            updateNotificationHeader()
        }
        val viewsToFlip = childCount
        mSystemShortcutContainer = this

        if (shortcutCount > 0) {
            mNotificationItemView?.addGutter()

            for (i in shortcutCount downTo 1) {
                mShortcuts.add(inflateAndAdd(R.layout.deep_shortcut, this))
            }
            updateHiddenShortcuts()

            if (systemShortcuts.isNotEmpty()) {
                val container: ViewGroup = inflateAndAdd(R.layout.system_shortcut_icons, this)
                mSystemShortcutContainer = container
                for (shortcut in systemShortcuts) {
                    initializeSystemShortcut(
                        R.layout.system_shortcut_icon_only, container, shortcut)
                }
            }
        } else if (systemShortcuts.isNotEmpty()) {
            mNotificationItemView?.addGutter()

            for (shortcut in systemShortcuts) {
                initializeSystemShortcut(R.layout.system_shortcut, this, shortcut)
            }
        }

        reorderAndShow(viewsToFlip)

        val originalItemInfo = originalIcon.tag as ItemInfo
        accessibilityPaneTitle = getTitleForAccessibility()

        mLauncher.dragController.addDragListener(this)
        originalIcon.setForceHideDot(true)

        // All views are added. Animate layout from now on.
        layoutTransition = LayoutTransition()

        // Load the shortcuts on a background thread and update the container as it animates.
        MODEL_EXECUTOR.handler.postAtFrontOfQueue(PopupPopulator.createUpdateRunnable(
            mLauncher, originalItemInfo, Handler(Looper.getMainLooper()),
            this, mShortcuts, notificationKeys))
    }

    private fun getTitleForAccessibility(): String {
        return context.getString(if (mNumNotifications == 0)
            R.string.action_deep_shortcut
        else
            R.string.shortcuts_menu_with_notifications_description)
    }

    override fun getAccessibilityTarget(): Pair<View, String> = Pair.create(this, "")

    override fun getTargetObjectLocation(outPos: Rect) {
        val originalIcon = mOriginalIcon!!
        getPopupContainer().getDescendantRectRelativeToSelf(originalIcon, outPos)
        outPos.top += originalIcon.paddingTop
        outPos.left += originalIcon.paddingLeft
        outPos.right -= originalIcon.paddingRight
        val icon = originalIcon.icon
        outPos.bottom = outPos.top + (icon?.bounds?.height() ?: originalIcon.height)
    }

    fun applyNotificationInfos(notificationInfos: List<NotificationInfo>) {
        mNotificationItemView!!.applyNotificationInfos(notificationInfos)
    }

    private fun updateHiddenShortcuts() {
        val allowedCount =
            if (mNotificationItemView != null) MAX_SHORTCUTS_IF_NOTIFICATIONS else MAX_SHORTCUTS
        val originalHeight = resources.getDimensionPixelSize(R.dimen.bg_popup_item_height)
        val itemHeight = if (mNotificationItemView != null)
            resources.getDimensionPixelSize(R.dimen.bg_popup_item_condensed_height)
        else
            originalHeight
        val iconScale = itemHeight.toFloat() / originalHeight

        val total = mShortcuts.size
        for (i in 0 until total) {
            val view = mShortcuts[i]
            view.visibility = if (i >= allowedCount) GONE else VISIBLE
            view.layoutParams.height = itemHeight
            view.iconView.scaleX = iconScale
            view.iconView.scaleY = iconScale
        }
    }

    private fun updateDividers() {
        val count = childCount
        var lastView: DeepShortcutView? = null
        for (i in 0 until count) {
            val view = getChildAt(i)
            if (view.visibility == VISIBLE && view is DeepShortcutView) {
                lastView?.setDividerVisibility(VISIBLE)
                lastView = view
                lastView.setDividerVisibility(INVISIBLE)
            }
        }
    }

    override fun onWidgetsBound() {
        val originalIcon = mOriginalIcon!!
        val container = mSystemShortcutContainer!!
        val itemInfo = originalIcon.tag as ItemInfo
        val widgetInfo = SystemShortcut.Widgets()
        val onClickListener = widgetInfo.getOnClickListener(mLauncher, itemInfo)
        var widgetsView: View? = null
        val count = container.childCount
        for (i in 0 until count) {
            val systemShortcutView = container.getChildAt(i)
            if (systemShortcutView.tag is SystemShortcut.Widgets) {
                widgetsView = systemShortcutView
                break
            }
        }

        if (onClickListener != null && widgetsView == null) {
            // We didn't have any widgets cached but now there are some, so enable the shortcut.
            if (container !== this) {
                initializeSystemShortcut(
                    R.layout.system_shortcut_icon_only, container, widgetInfo)
            } else {
                // If using the expanded system shortcut (as opposed to just the icon), we need to
                // reopen the container to ensure measurements etc. all work out. While this could
                // be quite janky, in practice the user would typically see a small flicker as the
                // animation restarts partway through, and this is a very rare edge case anyway.
                close(false)
                showForIcon(originalIcon)
            }
        } else if (onClickListener == null && widgetsView != null) {
            // No widgets exist, but we previously added the shortcut so remove it.
            if (container !== this) {
                container.removeView(widgetsView)
            } else {
                close(false)
                showForIcon(originalIcon)
            }
        }
    }

    private fun initializeSystemShortcut(resId: Int, container: ViewGroup, info: SystemShortcut<*>) {
        val view: View = inflateAndAdd(
            resId, container, getInsertIndexForSystemShortcut(container, info))
        if (view is DeepShortcutView) {
            // Expanded system shortcut, with both icon and text shown on white background.
            info.setIconAndLabelFor(view.iconView, view.bubbleText)
        } else if (view is ImageView) {
            // Only the system shortcut icon shows on a gray background header.
            info.setIconAndContentDescriptionFor(view)
        }
        view.tag = info
        @Suppress("UNCHECKED_CAST")
        view.setOnClickListener((info as SystemShortcut<Launcher>).getOnClickListener(mLauncher,
            mOriginalIcon!!.tag as ItemInfo))
    }

    /**
     * Returns an index for inserting a shortcut into a container.
     */
    private fun getInsertIndexForSystemShortcut(
        container: ViewGroup, shortcut: SystemShortcut<*>
    ): Int {
        val separator = container.findViewById<View>(R.id.separator)

        return if (separator != null && shortcut.isLeftGroup())
            container.indexOfChild(separator)
        else
            container.childCount
    }

    /**
     * Determines when the deferred drag should be started.
     *
     * Current behavior:
     * - Start the drag if the touch passes a certain distance from the original touch down.
     */
    fun createPreDragCondition(): DragOptions.PreDragCondition {
        return object : DragOptions.PreDragCondition {

            override fun shouldStartDrag(distanceDragged: Double): Boolean =
                distanceDragged > mStartDragThreshold

            override fun onPreDragStart(dragObject: DropTarget.DragObject) {
                val originalIcon = mOriginalIcon!!
                if (mIsAboveIcon) {
                    // Hide only the icon, keep the text visible.
                    originalIcon.setIconVisible(false)
                    originalIcon.visibility = VISIBLE
                } else {
                    // Hide both the icon and text.
                    originalIcon.visibility = INVISIBLE
                }
            }

            override fun onPreDragEnd(dragObject: DropTarget.DragObject, dragStarted: Boolean) {
                val originalIcon = mOriginalIcon!!
                originalIcon.setIconVisible(true)
                if (dragStarted) {
                    // Make sure we keep the original icon hidden while it is being dragged.
                    originalIcon.visibility = INVISIBLE
                } else {
                    if (!mIsAboveIcon) {
                        // Show the icon but keep the text hidden.
                        originalIcon.visibility = VISIBLE
                        originalIcon.setTextVisibility(false)
                    }
                }
            }
        }
    }

    /**
     * Updates the notification header if the original icon's dot updated.
     */
    override fun onNotificationDotsUpdated(updatedDots: Predicate<PackageUserKey>) {
        val itemInfo = mOriginalIcon!!.tag as ItemInfo
        val packageUser = PackageUserKey.fromItemInfo(itemInfo)
        if (packageUser != null && updatedDots.test(packageUser)) {
            updateNotificationHeader()
        }
    }

    private fun updateNotificationHeader() {
        val itemInfo = mOriginalIcon!!.tag as ItemInfoWithIcon
        val dotInfo = mLauncher.getDotInfoForItem(itemInfo)
        if (mNotificationItemView != null && dotInfo != null) {
            mNotificationItemView!!.updateHeader(dotInfo.notificationCount, itemInfo.iconColor)
        }
    }

    override fun trimNotifications(updatedDots: Map<PackageUserKey, DotInfo>) {
        val notificationItemView = mNotificationItemView ?: return
        val originalInfo = mOriginalIcon!!.tag as ItemInfo
        val dotInfo = PackageUserKey.fromItemInfo(originalInfo)?.let { updatedDots[it] }
        if (dotInfo == null || dotInfo.notificationKeys.isEmpty()) {
            // No more notifications, remove the notification views and expand all shortcuts.
            notificationItemView.removeAllViews()
            mNotificationItemView = null
            updateHiddenShortcuts()
            updateDividers()
        } else {
            notificationItemView.trimNotifications(
                NotificationKeyData.extractKeysOnly(dotInfo.notificationKeys))
        }
    }

    override fun onDropCompleted(target: View?, d: DragObject?, success: Boolean) {}

    override fun onDragStart(dragObject: DropTarget.DragObject?, options: DragOptions?) {
        // Either the original icon or one of the shortcuts was dragged.
        // Hide the container, but don't remove it yet because that interferes with touch events.
        mDeferContainerRemoval = true
        animateClose()
    }

    override fun onDragEnd() {
        if (!mIsOpen) {
            if (mOpenCloseAnimator != null) {
                // Close animation is running.
                mDeferContainerRemoval = false
            } else {
                // Close animation is not running.
                if (mDeferContainerRemoval) {
                    closeComplete()
                }
            }
        }
    }

    override fun onCreateCloseAnimation(anim: AnimatorSet) {
        val originalIcon = mOriginalIcon!!
        // Animate original icon's text back in.
        anim.play(originalIcon.createTextAlphaAnimator(true /* fadeIn */))
        originalIcon.setForceHideDot(false)
    }

    override fun closeComplete() {
        val originalIcon = mOriginalIcon!!
        val openPopup = getOpen(mLauncher)
        if (openPopup == null || openPopup.mOriginalIcon !== originalIcon) {
            originalIcon.setTextVisibility(originalIcon.shouldTextBeVisible())
            originalIcon.setForceHideDot(false)
        }
        super.closeComplete()
    }

    override fun onTouch(v: View, ev: MotionEvent): Boolean {
        // Touched a shortcut, update where it was touched so we can drag from there on long click.
        when (ev.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE ->
                mIconLastTouchPos.set(ev.x.toInt(), ev.y.toInt())
        }
        return false
    }

    override fun onLongClick(v: View): Boolean {
        if (!ItemLongClickListener.canStartDrag(mLauncher)) return false
        // Return early if not the correct view
        val sv = v.parent as? DeepShortcutView ?: return false

        // Long clicked on a shortcut.
        sv.setWillDrawIcon(false)

        // Move the icon to align with the center-top of the touch point
        val iconShift = Point()
        iconShift.x = mIconLastTouchPos.x - sv.iconCenter.x
        iconShift.y = mIconLastTouchPos.y - mLauncher.deviceProfile.iconSizePx

        val dv = mLauncher.workspace.beginDragShared(sv.iconView,
            this, sv.finalInfo,
            ShortcutDragPreviewProvider(sv.iconView, iconShift), DragOptions())
        dv.animateShift(-iconShift.x, -iconShift.y)

        // TODO: support dragging from within folder without having to close it
        AbstractFloatingView.closeOpenContainer(mLauncher, AbstractFloatingView.TYPE_FOLDER)
        return false
    }

    companion object {
        /**
         * Shows the notifications and deep shortcuts associated with `icon`.
         * @return the container if shown or null.
         */
        @JvmStatic
        fun showForIcon(icon: BubbleTextView): PopupContainerWithArrow? {
            if (TestProtocol.sDebugTracing) {
                Log.d(TestProtocol.NO_CONTEXT_MENU, "showForIcon")
            }
            val launcher = Launcher.getLauncher(icon.context)
            if (getOpen(launcher) != null) {
                // There is already an items container open, so don't open this one.
                icon.clearFocus()
                return null
            }
            val itemInfo = icon.tag as ItemInfo
            if (!ShortcutUtil.supportsShortcuts(itemInfo)) {
                return null
            }

            val container = launcher.layoutInflater.inflate(
                R.layout.popup_container, launcher.dragLayer, false) as PopupContainerWithArrow
            container.populateAndShow(icon, itemInfo, SystemShortcutFactory.INSTANCE.get(launcher))
            return container
        }

        /**
         * Returns a PopupContainerWithArrow which is already open or null
         */
        @JvmStatic
        fun getOpen(launcher: Launcher): PopupContainerWithArrow? =
            getOpenView(launcher, TYPE_ACTION_POPUP)
    }
}
