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

import android.app.Notification
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import android.widget.TextView
import com.android.launcher3.R
import com.android.launcher3.graphics.IconPalette
import com.android.launcher3.popup.PopupContainerWithArrow
import com.android.launcher3.touch.SingleAxisSwipeDetector
import com.android.launcher3.touch.SingleAxisSwipeDetector.Companion.HORIZONTAL
import com.android.launcher3.util.Themes

/**
 * Utility class to manage notification UI
 */
open class NotificationItemView(private val mContainer: PopupContainerWithArrow) {

    private val mContext: Context = mContainer.context

    private val mHeaderText: TextView = mContainer.findViewById(R.id.notification_text)
    private val mHeaderCount: TextView = mContainer.findViewById(R.id.notification_count)
    private val mMainView: NotificationMainView = mContainer.findViewById(R.id.main_view)
    private val mFooter: NotificationFooterLayout = mContainer.findViewById(R.id.footer)
    private val mSwipeDetector: SingleAxisSwipeDetector
    private val mIconView: View = mContainer.findViewById(R.id.popup_item_icon)

    private val mHeader: View = mContainer.findViewById(R.id.header)
    private val mDivider: View = mContainer.findViewById(R.id.divider)

    private var mGutter: View? = null

    private var mIgnoreTouch = false
    private var mAnimatingNextIcon = false
    private var mNotificationHeaderTextColor = Notification.COLOR_DEFAULT

    init {
        mSwipeDetector = SingleAxisSwipeDetector(mContext, mMainView, HORIZONTAL)
        mSwipeDetector.setDetectableScrollConditions(SingleAxisSwipeDetector.DIRECTION_BOTH, false)
        mMainView.setSwipeDetector(mSwipeDetector)
        mFooter.setContainer(this)
    }

    fun addGutter() {
        if (mGutter == null) {
            mGutter = mContainer.inflateAndAdd<View>(R.layout.notification_gutter, mContainer)
        }
    }

    fun removeFooter() {
        if (mContainer.indexOfChild(mFooter) >= 0) {
            mContainer.removeView(mFooter)
            mContainer.removeView(mDivider)
        }
    }

    fun inverseGutterMargin() {
        val lp = mGutter!!.layoutParams as MarginLayoutParams
        val top = lp.topMargin
        lp.topMargin = lp.bottomMargin
        lp.bottomMargin = top
    }

    fun removeAllViews() {
        mContainer.removeView(mMainView)
        mContainer.removeView(mHeader)

        if (mContainer.indexOfChild(mFooter) >= 0) {
            mContainer.removeView(mFooter)
            mContainer.removeView(mDivider)
        }

        if (mGutter != null) {
            mContainer.removeView(mGutter)
        }
    }

    fun updateHeader(notificationCount: Int, iconColor: Int) {
        mHeaderCount.text = if (notificationCount <= 1) "" else notificationCount.toString()
        if (Color.alpha(iconColor) > 0) {
            if (mNotificationHeaderTextColor == Notification.COLOR_DEFAULT) {
                mNotificationHeaderTextColor =
                    IconPalette.resolveContrastColor(mContext, iconColor,
                        Themes.getAttrColor(mContext, R.attr.popupColorPrimary))
            }
            mHeaderText.setTextColor(mNotificationHeaderTextColor)
            mHeaderCount.setTextColor(mNotificationHeaderTextColor)
        }
    }

    fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            sTempRect.set(mMainView.left, mMainView.top, mMainView.right, mMainView.bottom)
            mIgnoreTouch = !sTempRect.contains(ev.x.toInt(), ev.y.toInt())
            if (!mIgnoreTouch) {
                mContainer.parent.requestDisallowInterceptTouchEvent(true)
            }
        }
        if (mIgnoreTouch) {
            return false
        }
        if (mMainView.notificationInfo == null) {
            // The notification hasn't been populated yet.
            return false
        }

        mSwipeDetector.onTouchEvent(ev)
        return mSwipeDetector.isDraggingOrSettling
    }

    fun onTouchEvent(ev: MotionEvent): Boolean {
        if (mIgnoreTouch) {
            return false
        }
        if (mMainView.notificationInfo == null) {
            // The notification hasn't been populated yet.
            return false
        }
        return mSwipeDetector.onTouchEvent(ev)
    }

    fun applyNotificationInfos(notificationInfos: List<NotificationInfo>) {
        if (notificationInfos.isEmpty()) {
            return
        }

        val mainNotification = notificationInfos[0]
        mMainView.applyNotificationInfo(mainNotification, false)

        for (i in 1 until notificationInfos.size) {
            mFooter.addNotificationInfo(notificationInfos[i])
        }
        mFooter.commitNotificationInfos()
    }

    fun trimNotifications(notificationKeys: List<String>) {
        val dismissedMainNotification = !notificationKeys.contains(
            mMainView.notificationInfo!!.notificationKey)
        if (dismissedMainNotification && !mAnimatingNextIcon) {
            // Animate the next icon into place as the new main notification.
            mAnimatingNextIcon = true
            mMainView.setContentVisibility(View.INVISIBLE)
            mMainView.setContentTranslation(0f)
            mIconView.getGlobalVisibleRect(sTempRect)
            mFooter.animateFirstNotificationTo(sTempRect) { newMainNotification ->
                if (newMainNotification != null) {
                    mMainView.applyNotificationInfo(newMainNotification, true)
                    mMainView.setContentVisibility(View.VISIBLE)
                }
                mAnimatingNextIcon = false
            }
        } else {
            mFooter.trimNotifications(notificationKeys)
        }
    }

    companion object {
        private val sTempRect = Rect()
    }
}
