/*
 * Copyright (C) 2017 The Android Open Source Project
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

package com.android.launcher3.notification

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.anim.PropertyListBuilder
import com.android.launcher3.anim.PropertyResetListener
import com.android.launcher3.util.Themes

/**
 * A [FrameLayout] that contains only icons of notifications.
 * If there are more than [MAX_FOOTER_NOTIFICATIONS] icons, we add a "..." overflow.
 */
open class NotificationFooterLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : FrameLayout(context, attrs, defStyle) {

    fun interface IconAnimationEndListener {
        fun onIconAnimationEnd(animatedNotification: NotificationInfo?)
    }

    private val mNotifications: MutableList<NotificationInfo> = ArrayList()
    private val mOverflowNotifications: MutableList<NotificationInfo> = ArrayList()
    private val mRtl: Boolean
    private val mBackgroundColor: Int

    @JvmField
    internal var mIconLayoutParams: LayoutParams
    private lateinit var mOverflowEllipsis: View
    private lateinit var mIconRow: LinearLayout
    private var mContainer: NotificationItemView? = null

    init {
        val res = resources
        mRtl = Utilities.isRtl(res)

        val iconSize = res.getDimensionPixelSize(R.dimen.notification_footer_icon_size)
        mIconLayoutParams = LayoutParams(iconSize, iconSize)
        mIconLayoutParams.gravity = Gravity.CENTER_VERTICAL
        // Compute margin start for each icon such that the icons between the first one
        // and the ellipsis are evenly spaced out.
        val paddingEnd = res.getDimensionPixelSize(R.dimen.notification_footer_icon_row_padding)
        val ellipsisSpace = res.getDimensionPixelSize(R.dimen.horizontal_ellipsis_offset) +
            res.getDimensionPixelSize(R.dimen.horizontal_ellipsis_size)
        val footerWidth = res.getDimensionPixelSize(R.dimen.bg_popup_item_width)
        val availableIconRowSpace = footerWidth - paddingEnd - ellipsisSpace -
            iconSize * MAX_FOOTER_NOTIFICATIONS
        mIconLayoutParams.marginStart = availableIconRowSpace / MAX_FOOTER_NOTIFICATIONS

        mBackgroundColor = Themes.getAttrColor(context, R.attr.popupColorPrimary)
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        mOverflowEllipsis = findViewById(R.id.overflow)
        mIconRow = findViewById(R.id.icon_row)
    }

    internal fun setContainer(container: NotificationItemView) {
        mContainer = container
    }

    /**
     * Keep track of the NotificationInfo, and then update the UI when
     * [commitNotificationInfos] is called.
     */
    fun addNotificationInfo(notificationInfo: NotificationInfo) {
        if (mNotifications.size < MAX_FOOTER_NOTIFICATIONS) {
            mNotifications.add(notificationInfo)
        } else {
            mOverflowNotifications.add(notificationInfo)
        }
    }

    /**
     * Adds icons and potentially overflow text for all of the NotificationInfo's
     * added using [addNotificationInfo].
     */
    fun commitNotificationInfos() {
        mIconRow.removeAllViews()

        for (i in mNotifications.indices) {
            val info = mNotifications[i]
            addNotificationIconForInfo(info)
        }
        updateOverflowEllipsisVisibility()
    }

    private fun updateOverflowEllipsisVisibility() {
        mOverflowEllipsis.visibility = if (mOverflowNotifications.isEmpty()) GONE else VISIBLE
    }

    /**
     * Creates an icon for the given NotificationInfo, and adds it to the icon row.
     * @return the icon view that was added
     */
    private fun addNotificationIconForInfo(info: NotificationInfo): View {
        val icon = View(context)
        icon.background = info.getIconForBackground(context, mBackgroundColor)
        icon.setOnClickListener(info)
        icon.tag = info
        icon.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        mIconRow.addView(icon, 0, mIconLayoutParams)
        return icon
    }

    fun animateFirstNotificationTo(toBounds: Rect, callback: IconAnimationEndListener) {
        val animation = AnimatorSet()
        val firstNotification = mIconRow.getChildAt(mIconRow.childCount - 1)

        val fromBounds = sTempRect
        firstNotification.getGlobalVisibleRect(fromBounds)
        val scale = toBounds.height().toFloat() / fromBounds.height()
        val moveAndScaleIcon: Animator = PropertyListBuilder().scale(scale)
            .translationY(toBounds.top - fromBounds.top +
                (fromBounds.height() * scale - fromBounds.height()) / 2)
            .build(firstNotification)
        moveAndScaleIcon.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                callback.onIconAnimationEnd(firstNotification.tag as NotificationInfo?)
                removeViewFromIconRow(firstNotification)
            }
        })
        animation.play(moveAndScaleIcon)

        // Shift all notifications (not the overflow) over to fill the gap.
        var gapWidth = mIconLayoutParams.width + mIconLayoutParams.marginStart
        if (mRtl) {
            gapWidth = -gapWidth
        }
        if (mOverflowNotifications.isNotEmpty()) {
            val notification = mOverflowNotifications.removeAt(0)
            mNotifications.add(notification)
            val iconFromOverflow = addNotificationIconForInfo(notification)
            animation.play(ObjectAnimator.ofFloat(iconFromOverflow, ALPHA, 0f, 1f))
        }
        val numIcons = mIconRow.childCount - 1 // All children besides the one leaving.
        // We have to reset the translation X to 0 when the new main notification
        // is removed from the footer.
        val propertyResetListener = PropertyResetListener(TRANSLATION_X, 0f)
        for (i in 0 until numIcons) {
            val child = mIconRow.getChildAt(i)
            val shiftChild: Animator =
                ObjectAnimator.ofFloat(child, TRANSLATION_X, gapWidth.toFloat())
            shiftChild.addListener(propertyResetListener)
            animation.play(shiftChild)
        }
        animation.start()
    }

    private fun removeViewFromIconRow(child: View) {
        mIconRow.removeView(child)
        mNotifications.remove(child.tag)
        updateOverflowEllipsisVisibility()
        if (mIconRow.childCount == 0) {
            // There are no more icons in the footer, so hide it.
            mContainer?.removeFooter()
        }
    }

    fun trimNotifications(notifications: List<String>) {
        if (!isAttachedToWindow || mIconRow.childCount == 0) {
            return
        }
        val overflowIterator = mOverflowNotifications.iterator()
        while (overflowIterator.hasNext()) {
            if (!notifications.contains(overflowIterator.next().notificationKey)) {
                overflowIterator.remove()
            }
        }
        for (i in mIconRow.childCount - 1 downTo 0) {
            val child = mIconRow.getChildAt(i)
            val childInfo = child.tag as NotificationInfo
            if (!notifications.contains(childInfo.notificationKey)) {
                removeViewFromIconRow(child)
            }
        }
    }

    companion object {
        private const val MAX_FOOTER_NOTIFICATIONS = 5

        private val sTempRect = Rect()
    }
}
