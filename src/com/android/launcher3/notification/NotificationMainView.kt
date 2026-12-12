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
import android.animation.ObjectAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.FloatProperty
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.anim.AnimationSuccessListener
import com.android.launcher3.anim.Interpolators.scrollInterpolatorForVelocity
import com.android.launcher3.touch.BaseSwipeDetector
import com.android.launcher3.touch.OverScroll
import com.android.launcher3.touch.SingleAxisSwipeDetector
import com.android.launcher3.util.Themes

/**
 * A [android.widget.FrameLayout] that contains a single notification,
 * e.g. icon + title + text.
 */
open class NotificationMainView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : FrameLayout(context, attrs, defStyle), SingleAxisSwipeDetector.Listener {

    private val mContentTranslateAnimator: ObjectAnimator =
        ObjectAnimator.ofFloat(this, CONTENT_TRANSLATION, 0f)

    var notificationInfo: NotificationInfo? = null
        private set
    private lateinit var mTextAndBackground: ViewGroup
    private var mBackgroundColor = 0
    private lateinit var mTitleView: TextView
    private lateinit var mTextView: TextView
    private lateinit var mIconView: View

    private var mSwipeDetector: SingleAxisSwipeDetector? = null

    override fun onFinishInflate() {
        super.onFinishInflate()

        mTextAndBackground = findViewById(R.id.text_and_background)
        val colorBackground = mTextAndBackground.background as ColorDrawable
        mBackgroundColor = colorBackground.color
        val rippleBackground = RippleDrawable(ColorStateList.valueOf(
            Themes.getAttrColor(context, android.R.attr.colorControlHighlight)),
            colorBackground, null)
        mTextAndBackground.background = rippleBackground
        mTitleView = mTextAndBackground.findViewById(R.id.title)
        mTextView = mTextAndBackground.findViewById(R.id.text)
        mIconView = findViewById(R.id.popup_item_icon)
    }

    fun setSwipeDetector(swipeDetector: SingleAxisSwipeDetector?) {
        mSwipeDetector = swipeDetector
    }

    /**
     * Sets the content of this view, animating it after a new icon shifts up if necessary.
     */
    fun applyNotificationInfo(mainNotification: NotificationInfo, animate: Boolean) {
        notificationInfo = mainNotification
        val listener = NotificationListener.getInstanceIfConnected()
        listener?.setNotificationsShown(arrayOf(mainNotification.notificationKey))
        val title = mainNotification.title
        val text = mainNotification.text
        if (!TextUtils.isEmpty(title) && !TextUtils.isEmpty(text)) {
            mTitleView.text = title.toString()
            mTextView.text = text.toString()
        } else {
            mTitleView.maxLines = 2
            mTitleView.text = if (TextUtils.isEmpty(title)) text.toString() else title.toString()
            mTextView.visibility = GONE
        }
        mIconView.background = mainNotification.getIconForBackground(context, mBackgroundColor)
        if (mainNotification.intent != null) {
            setOnClickListener(mainNotification)
        }
        setContentTranslation(0f)
        // Add a dummy ItemInfo so that logging populates the correct container and item types
        // instead of DEFAULT_CONTAINERTYPE and DEFAULT_ITEMTYPE, respectively.
        tag = NOTIFICATION_ITEM_INFO
        if (animate) {
            ObjectAnimator.ofFloat(mTextAndBackground, ALPHA, 0f, 1f).setDuration(150).start()
        }
    }

    fun setContentTranslation(translation: Float) {
        mTextAndBackground.translationX = translation
        mIconView.translationX = translation
    }

    fun setContentVisibility(visibility: Int) {
        mTextAndBackground.visibility = visibility
        mIconView.visibility = visibility
    }

    fun canChildBeDismissed(): Boolean = notificationInfo?.dismissable == true

    fun onChildDismissed() {
        val launcher = Launcher.getLauncher(context)
        launcher.popupDataProvider.cancelNotification(notificationInfo!!.notificationKey)
    }

    // SingleAxisSwipeDetector.Listener's
    override fun onDragStart(start: Boolean) {}

    override fun onDrag(displacement: Float): Boolean {
        setContentTranslation(if (canChildBeDismissed())
            displacement else OverScroll.dampedScroll(displacement, width).toFloat())
        mContentTranslateAnimator.cancel()
        return true
    }

    override fun onDragEnd(velocity: Float) {
        val willExit: Boolean
        val endTranslation: Float
        val startTranslation = mTextAndBackground.translationX

        if (!canChildBeDismissed()) {
            willExit = false
            endTranslation = 0f
        } else if (mSwipeDetector!!.isFling(velocity)) {
            willExit = true
            endTranslation = (if (velocity < 0) -width else width).toFloat()
        } else if (Math.abs(startTranslation) > width / 2) {
            willExit = true
            endTranslation = (if (startTranslation < 0) -width else width).toFloat()
        } else {
            willExit = false
            endTranslation = 0f
        }

        val duration = BaseSwipeDetector.calculateDuration(velocity,
            (endTranslation - startTranslation) / width)

        mContentTranslateAnimator.removeAllListeners()
        mContentTranslateAnimator.setDuration(duration).interpolator =
            scrollInterpolatorForVelocity(velocity)
        mContentTranslateAnimator.setFloatValues(startTranslation, endTranslation)
        mContentTranslateAnimator.addListener(object : AnimationSuccessListener() {
            override fun onAnimationSuccess(animator: Animator) {
                mSwipeDetector!!.finishedScrolling()
                if (willExit) {
                    onChildDismissed()
                }
            }
        })
        mContentTranslateAnimator.start()
    }

    companion object {
        private val CONTENT_TRANSLATION: FloatProperty<NotificationMainView> =
            object : FloatProperty<NotificationMainView>("contentTranslation") {
                override fun setValue(view: NotificationMainView, v: Float) {
                    view.setContentTranslation(v)
                }

                override fun get(view: NotificationMainView): Float =
                    view.mTextAndBackground.translationX
            }

        // This is used only to track the notification view, so that it can be properly logged.
        @JvmField
        val NOTIFICATION_ITEM_INFO = ItemInfo()
    }
}
