/*
 * Copyright (C) 2014 The Android Open Source Project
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

package com.android.launcher3.widget

import android.content.Context
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.SizeF
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.View
import android.view.View.OnClickListener
import com.android.launcher3.ItemInfoWithIcon
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.R
import com.android.launcher3.graphics.DrawableFactory
import com.android.launcher3.icons.IconCache
import com.android.launcher3.icons.IconCache.ItemInfoUpdateReceiver
import com.android.launcher3.model.PackageItemInfo
import com.android.launcher3.touch.ItemClickHandler
import com.android.launcher3.util.Themes

class PendingAppWidgetHostView(
    context: Context, info: LauncherAppWidgetInfo,
    cache: IconCache, disabledForSafeMode: Boolean
) : LauncherAppWidgetHostView(ContextThemeWrapper(context, R.style.WidgetContainerTheme)),
    OnClickListener, ItemInfoUpdateReceiver {

    private val mRect = Rect()
    private var mDefaultView: View? = null
    private var mClickListener: OnClickListener? = null
    private val mInfo: LauncherAppWidgetInfo = info
    private val mStartState: Int = info.restoreStatus
    private val mDisabledForSafeMode: Boolean = disabledForSafeMode

    private var mCenterDrawable: Drawable? = null
    private var mSettingIconDrawable: Drawable? = null

    private var mDrawableSizeChanged = false

    private val mPaint: TextPaint = TextPaint()
    private var mSetupTextLayout: Layout? = null

    init {
        mPaint.color = Themes.getAttrColor(getContext(), android.R.attr.textColorPrimary)
        mPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_PX,
            mLauncher.deviceProfile.iconTextSizePx.toFloat(), resources.displayMetrics)
        setBackgroundResource(R.drawable.pending_widget_bg)
        setWillNotDraw(false)

        elevation = resources.getDimension(R.dimen.pending_widget_elevation)
        updateAppWidget(null)
        setOnClickListener(ItemClickHandler.INSTANCE)

        val pending = info.pendingItemInfo
        if (pending == null) {
            val newPending = PackageItemInfo(info.providerName!!.packageName)
            newPending.user = info.user
            info.pendingItemInfo = newPending
            cache.updateIconInBackground(this, newPending)
        } else {
            reapplyItemInfo(pending)
        }
    }

    override fun updateAppWidgetSize(newOptions: Bundle, sizes: List<SizeF>) {
        // No-op
    }

    override fun getDefaultView(): View {
        var view = mDefaultView
        if (view == null) {
            view = mInflater.inflate(R.layout.appwidget_not_ready, this, false)
            mDefaultView = view
            view.setOnClickListener(this)
            applyState()
        }
        return view!!
    }

    override fun setOnClickListener(l: OnClickListener?) {
        mClickListener = l
    }

    fun isReinflateIfNeeded(): Boolean = mStartState != mInfo.restoreStatus

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        mDrawableSizeChanged = true
    }

    override fun reapplyItemInfo(info: ItemInfoWithIcon) {
        mCenterDrawable?.callback = null
        mCenterDrawable = null
        if (info.iconBitmap != null) {
            // The view displays three modes,
            //   1) App icon in the center
            //   2) Preload icon in the center
            //   3) Setup icon in the center and app icon in the top right corner.
            val drawableFactory = DrawableFactory.INSTANCE.get(context)
            val center: Drawable
            if (mDisabledForSafeMode) {
                val disabledIcon = drawableFactory.newIcon(context, info)
                disabledIcon.setIsDisabled(true)
                center = disabledIcon
                mSettingIconDrawable = null
            } else if (isReadyForClickSetup) {
                center = drawableFactory.newIcon(context, info)
                mSettingIconDrawable = context.getDrawable(R.drawable.ic_setting)!!.mutate()
                updateSettingColor(info.iconColor)
            } else {
                center = DrawableFactory.INSTANCE.get(context)
                    .newPendingIcon(context, info)
                mSettingIconDrawable = null
                mCenterDrawable = center
                applyState()
            }
            mCenterDrawable = center
            center.callback = this
            mDrawableSizeChanged = true
        }
        invalidate()
    }

    private fun updateSettingColor(dominantColor: Int) {
        // Make the dominant color bright.
        val hsv = FloatArray(3)
        Color.colorToHSV(dominantColor, hsv)
        hsv[1] = Math.min(hsv[1], MIN_SATUNATION)
        hsv[2] = 1f
        mSettingIconDrawable!!.colorFilter =
            BlendModeColorFilter(Color.HSVToColor(hsv), BlendMode.SRC_IN)
    }

    override fun verifyDrawable(who: Drawable): Boolean =
        (who === mCenterDrawable) || super.verifyDrawable(who)

    fun applyState() {
        mCenterDrawable?.level = Math.max(mInfo.installProgress, 0)
    }

    override fun onClick(v: View) {
        // AppWidgetHostView blocks all click events on the root view. Instead handle click events
        // on the content and pass it along.
        mClickListener?.onClick(this)
    }

    /**
     * A pending widget is ready for setup after the provider is installed and
     *   1) Widget id is not valid: the widget id is not yet bound to the provider, probably
     *                              because the launcher doesn't have appropriate permissions.
     *                              Note that we would still have an allocated id as that does not
     *                              require any permissions and can be done during view inflation.
     *   2) UI is not ready: the id is valid and the bound. But the widget has a configure activity
     *                       which needs to be called once.
     */
    val isReadyForClickSetup: Boolean
        get() = !mInfo.hasRestoreFlag(LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY) &&
                (mInfo.hasRestoreFlag(LauncherAppWidgetInfo.FLAG_UI_NOT_READY) ||
                        mInfo.hasRestoreFlag(LauncherAppWidgetInfo.FLAG_ID_NOT_VALID))

    private fun updateDrawableBounds() {
        val grid = mLauncher.deviceProfile
        val paddingTop = paddingTop
        val paddingBottom = paddingBottom
        val paddingLeft = paddingLeft
        val paddingRight = paddingRight
        val center = mCenterDrawable!!

        val minPadding = resources.getDimensionPixelSize(R.dimen.pending_widget_min_padding)

        val availableWidth = width - paddingLeft - paddingRight - 2 * minPadding
        val availableHeight = height - paddingTop - paddingBottom - 2 * minPadding

        val setting = mSettingIconDrawable
        if (setting == null) {
            val maxSize = grid.iconSizePx
            val size = Math.min(maxSize, Math.min(availableWidth, availableHeight))

            mRect.set(0, 0, size, size)
            mRect.offsetTo((width - mRect.width()) / 2, (height - mRect.height()) / 2)
            center.bounds = mRect
        } else {
            var iconSize = Math.max(0, Math.min(availableWidth, availableHeight)).toFloat()

            // Use twice the setting size factor, as the setting is drawn at a corner and the
            // icon is drawn in the center.
            val settingIconScaleFactor = 1 + SETUP_ICON_SIZE_FACTOR * 2
            val maxSize = Math.max(availableWidth, availableHeight)
            if (iconSize * settingIconScaleFactor > maxSize) {
                // There is an overlap
                iconSize = maxSize / settingIconScaleFactor
            }

            val actualIconSize = Math.min(iconSize, grid.iconSizePx.toFloat()).toInt()

            // Icon top when we do not draw the text
            var iconTop = (height - actualIconSize) / 2
            mSetupTextLayout = null

            if (availableWidth > 0) {
                // Recreate the setup text.
                val setupText = resources.getText(R.string.gadget_setup_text)
                val layout = StaticLayout.Builder
                    .obtain(setupText, 0, setupText.length, mPaint, availableWidth)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .build()
                mSetupTextLayout = layout
                val textHeight = layout.height

                // Extra icon size due to the setting icon
                val minHeightWithText = textHeight + actualIconSize * settingIconScaleFactor +
                        grid.iconDrawablePaddingPx

                if (minHeightWithText < availableHeight) {
                    // We can draw the text as well
                    iconTop = (height - textHeight -
                            grid.iconDrawablePaddingPx - actualIconSize) / 2
                } else {
                    // We can't draw the text. Let the iconTop be same as before.
                    mSetupTextLayout = null
                }
            }

            mRect.set(0, 0, actualIconSize, actualIconSize)
            mRect.offset((width - actualIconSize) / 2, iconTop)
            center.bounds = mRect

            mRect.left = paddingLeft + minPadding
            mRect.right = mRect.left + (SETUP_ICON_SIZE_FACTOR * actualIconSize).toInt()
            mRect.top = paddingTop + minPadding
            mRect.bottom = mRect.top + (SETUP_ICON_SIZE_FACTOR * actualIconSize).toInt()
            setting.bounds = mRect

            if (mSetupTextLayout != null) {
                // Set up position for dragging the text
                mRect.left = paddingLeft + minPadding
                mRect.top = center.bounds.bottom + grid.iconDrawablePaddingPx
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        val center = mCenterDrawable ?: return // Nothing to draw

        if (mDrawableSizeChanged) {
            updateDrawableBounds()
            mDrawableSizeChanged = false
        }

        center.draw(canvas)
        mSettingIconDrawable?.draw(canvas)
        val layout = mSetupTextLayout
        if (layout != null) {
            canvas.save()
            canvas.translate(mRect.left.toFloat(), mRect.top.toFloat())
            layout.draw(canvas)
            canvas.restore()
        }
    }

    private companion object {
        const val SETUP_ICON_SIZE_FACTOR = 2f / 5
        const val MIN_SATUNATION = 0.7f
    }
}
