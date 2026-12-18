/*
 * Copyright (C) 2008 The Android Open Source Project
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

package com.android.launcher3

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.text.TextUtils.TruncateAt
import android.util.AttributeSet
import android.util.Property
import android.util.TypedValue
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewDebug
import android.widget.TextView
import com.android.launcher3.Launcher.OnResumeCallback
import com.android.launcher3.accessibility.LauncherAccessibilityDelegate
import amirz.shade.customization.DotColorPref
import amirz.shade.customization.LabelPrefs
import com.android.launcher3.dot.DotInfo
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.graphics.DrawableFactory
import com.android.launcher3.graphics.IconPalette
import com.android.launcher3.graphics.IconShape
import com.android.launcher3.graphics.PreloadIconDrawable
import com.android.launcher3.icons.DotRenderer
import com.android.launcher3.icons.GraphicsUtils.setColorAlphaBound
import com.android.launcher3.icons.IconCache.IconLoadRequest
import com.android.launcher3.icons.IconCache.ItemInfoUpdateReceiver
import com.android.launcher3.model.PackageItemInfo
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.IconLabelDotView
import java.text.NumberFormat
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * TextView that draws a bubble behind the text. We cannot use a LineBackgroundSpan
 * because we want to make the bubble taller than the text and TextView's clip is
 * too aggressive.
 */
open class BubbleTextView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : TextView(context, attrs, defStyle), ItemInfoUpdateReceiver, OnResumeCallback,
    IconLabelDotView {

    private val mActivity: ActivityContext = ActivityContext.lookupContext(context)

    /** Returns the icon for this view. */
    var icon: Drawable? = null
        private set
    private val mCenterVertically: Boolean

    private val mDisplay: Int

    private val mLongPressHelper: CheckLongPressHelper
    private val mStylusEventHelper: StylusEventHelper
    private val mSlop: Float = ViewConfiguration.get(getContext()).scaledTouchSlop.toFloat()

    private val mLayoutHorizontal: Boolean
    val iconSize: Int

    @ViewDebug.ExportedProperty(category = "launcher")
    private var mIsIconVisible = true
    private var mArchivedBadge: Drawable? = null
    @ViewDebug.ExportedProperty(category = "launcher")
    private var mTextColor = 0
    @ViewDebug.ExportedProperty(category = "launcher")
    private var mTextAlpha = 1f

    @ViewDebug.ExportedProperty(category = "launcher")
    private var mDotInfo: DotInfo? = null
    private var mDotRenderer: DotRenderer? = null
    @ViewDebug.ExportedProperty(category = "launcher", deepExport = true)
    private val mDotParams: DotRenderer.DrawParams
    private var mDotScaleAnim: Animator? = null
    private var mForceHideDot = false

    @ViewDebug.ExportedProperty(category = "launcher")
    private var mStayPressed = false
    @ViewDebug.ExportedProperty(category = "launcher")
    private var mIgnorePressedStateChange = false
    @ViewDebug.ExportedProperty(category = "launcher")
    private var mDisableRelayout = false

    @ViewDebug.ExportedProperty(category = "launcher")
    private val mIgnorePaddingTouch: Boolean

    private var mIconLoadRequest: IconLoadRequest? = null

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.BubbleTextView, defStyle, 0)
        mLayoutHorizontal = a.getBoolean(R.styleable.BubbleTextView_layoutHorizontal, false)

        mDisplay = a.getInteger(R.styleable.BubbleTextView_iconDisplay, DISPLAY_WORKSPACE)
        val defaultIconSize: Int
        if (mDisplay == DISPLAY_WORKSPACE) {
            val grid = mActivity.wallpaperDeviceProfile
            setTextSize(TypedValue.COMPLEX_UNIT_PX, grid.iconTextSizePx.toFloat())
            compoundDrawablePadding = grid.iconDrawablePaddingPx
            defaultIconSize = grid.iconSizePx
            mIgnorePaddingTouch = true
        } else if (mDisplay == DISPLAY_ALL_APPS) {
            val grid = mActivity.deviceProfile
            setTextSize(TypedValue.COMPLEX_UNIT_PX, grid.allAppsIconTextSizePx)
            compoundDrawablePadding = grid.allAppsIconDrawablePaddingPx
            defaultIconSize = grid.allAppsIconSizePx
            if (LabelPrefs.drawerTwoLines(context)) maxLines = 2
            mIgnorePaddingTouch = true
        } else if (mDisplay == DISPLAY_FOLDER) {
            val grid = mActivity.deviceProfile
            setTextSize(TypedValue.COMPLEX_UNIT_PX, grid.folderChildTextSizePx.toFloat())
            compoundDrawablePadding = grid.folderChildDrawablePaddingPx
            defaultIconSize = grid.folderChildIconSizePx
            mIgnorePaddingTouch = true
        } else {
            // widget_selection or shortcut_popup
            defaultIconSize = mActivity.deviceProfile.iconSizePx
            mIgnorePaddingTouch = false
        }

        mCenterVertically = a.getBoolean(R.styleable.BubbleTextView_centerVertically, false)

        iconSize = a.getDimensionPixelSize(
            R.styleable.BubbleTextView_iconSizeOverride, defaultIconSize)
        a.recycle()

        mLongPressHelper = CheckLongPressHelper(this)
        mStylusEventHelper = StylusEventHelper(SimpleOnStylusPressListener(this), this)

        mDotParams = DotRenderer.DrawParams()

        ellipsize = TruncateAt.END
        setAccessibilityDelegate(mActivity.accessibilityDelegate)
        setTextAlpha(1f)
    }

    override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        // Disable marques when not focused to that, so that updating text does not cause relayout.
        ellipsize = if (focused) TruncateAt.MARQUEE else TruncateAt.END
        super.onFocusChanged(focused, direction, previouslyFocusedRect)
    }

    /**
     * Resets the view so it can be recycled.
     */
    open fun reset() {
        mDotInfo = null
        mDotParams.color = Color.TRANSPARENT
        cancelDotScaleAnim()
        mDotParams.scale = 0f
        mForceHideDot = false
    }

    private fun cancelDotScaleAnim() {
        mDotScaleAnim?.cancel()
    }

    private fun animateDotScale(vararg dotScales: Float) {
        cancelDotScaleAnim()
        val anim = ObjectAnimator.ofFloat(this, DOT_SCALE_PROPERTY, *dotScales)
        mDotScaleAnim = anim
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                mDotScaleAnim = null
            }
        })
        anim.start()
    }

    override fun setAccessibilityDelegate(delegate: AccessibilityDelegate?) {
        if (delegate is LauncherAccessibilityDelegate) {
            super.setAccessibilityDelegate(delegate)
        } else {
            // NO-OP
            // Workaround for b/129745295 where RecyclerView is setting our Accessibility
            // delegate incorrectly. There are no cases when we shouldn't be using the
            // LauncherAccessibilityDelegate for BubbleTextView.
        }
    }

    @JvmOverloads
    fun applyFromWorkspaceItem(info: WorkspaceItemInfo, promiseStateChanged: Boolean = false) {
        applyIconAndLabel(info)
        tag = info
        if (promiseStateChanged || info.hasPromiseIconUi()) {
            applyPromiseState(promiseStateChanged)
        }

        applyDotState(info, false /* animate */)
    }

    fun applyFromApplicationInfo(info: AppInfo) {
        applyIconAndLabel(info)

        // We don't need to check the info since it's not a WorkspaceItemInfo
        super.setTag(info)

        // Verify high res immediately
        verifyHighRes()

        if (info is PromiseAppInfo) {
            applyProgressLevel(info.level)
        }
        applyDotState(info, false /* animate */)
    }

    fun applyFromPackageItemInfo(info: PackageItemInfo) {
        applyIconAndLabel(info)
        // We don't need to check the info since it's not a WorkspaceItemInfo
        super.setTag(info)

        // Verify high res immediately
        verifyHighRes()
    }

    private fun applyIconAndLabel(info: ItemInfoWithIcon) {
        val iconDrawable = DrawableFactory.INSTANCE.get(context).newIcon(context, info)
        mDotParams.color = IconPalette.getMutedColor(info.iconColor, 0.54f)

        setIcon(iconDrawable)
        text = info.title
        if (info.contentDescription != null) {
            contentDescription = if (info.isDisabled)
                context.getString(R.string.disabled_app_label, info.contentDescription)
            else info.contentDescription
        }
    }

    /**
     * Overrides the default long press timeout.
     */
    fun setLongPressTimeoutFactor(longPressTimeoutFactor: Float) {
        mLongPressHelper.setLongPressTimeoutFactor(longPressTimeoutFactor)
    }

    override fun refreshDrawableState() {
        if (!mIgnorePressedStateChange) {
            super.refreshDrawableState()
        }
    }

    override fun onCreateDrawableState(extraSpace: Int): IntArray {
        val drawableState = super.onCreateDrawableState(extraSpace + 1)
        if (mStayPressed) {
            mergeDrawableStates(drawableState, STATE_PRESSED)
        }
        return drawableState
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        // ignore events if they happen in padding area
        if (event.action == MotionEvent.ACTION_DOWN && mIgnorePaddingTouch &&
            (event.y < paddingTop ||
                    event.x < paddingLeft ||
                    event.y > height - paddingBottom ||
                    event.x > width - paddingRight)
        ) {
            return false
        }

        // Call the superclass onTouchEvent first, because sometimes it changes the state to
        // isPressed() on an ACTION_UP
        var result = super.onTouchEvent(event)

        // Check for a stylus button press, if it occurs cancel any long press checks.
        if (mStylusEventHelper.onMotionEvent(event)) {
            mLongPressHelper.cancelLongPress()
            result = true
        }

        when (event.action) {
            MotionEvent.ACTION_DOWN ->
                // If we're in a stylus button press, don't check for long press.
                if (!mStylusEventHelper.inStylusButtonPressed()) {
                    mLongPressHelper.postCheckForLongPress()
                }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> mLongPressHelper.cancelLongPress()
            MotionEvent.ACTION_MOVE ->
                if (!Utilities.pointInView(this, event.x, event.y, mSlop)) {
                    mLongPressHelper.cancelLongPress()
                }
        }
        return result
    }

    fun setStayPressed(stayPressed: Boolean) {
        mStayPressed = stayPressed
        refreshDrawableState()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        icon?.setVisible(isVisible, false)
    }

    override fun onLauncherResume() {
        // Reset the pressed state of icon that was locked in the press state while activity
        // was launching
        setStayPressed(false)
    }

    fun clearPressedBackground() {
        isPressed = false
        setStayPressed(false)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        // Unlike touch events, keypress event propagate pressed state change immediately,
        // without waiting for onClickHandler to execute. Disable pressed state changes here
        // to avoid flickering.
        mIgnorePressedStateChange = true
        val result = super.onKeyUp(keyCode, event)
        mIgnorePressedStateChange = false
        refreshDrawableState()
        return result
    }

    @Suppress("WrongCall")
    protected fun drawWithoutDot(canvas: Canvas) {
        super.onDraw(canvas)
    }

    public override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        drawDotIfNecessary(canvas)
        drawArchivedBadge(canvas)
    }

    /** Kleines Wolken-Symbol unten rechts am Icon, wenn die App archiviert ist. */
    private fun drawArchivedBadge(canvas: Canvas) {
        if ((tag as? ItemInfoWithIcon)?.isArchived != true) return
        val badge = mArchivedBadge ?: context.getDrawable(R.drawable.ic_archived_cloud)?.also {
            mArchivedBadge = it
        } ?: return
        val r = Rect()
        getIconBounds(r)
        val size = (iconSize * 0.36f).roundToInt()
        val right = r.right
        val bottom = r.bottom
        badge.setBounds(right - size, bottom - size, right, bottom)
        canvas.translate(scrollX.toFloat(), scrollY.toFloat())
        badge.draw(canvas)
        canvas.translate(-scrollX.toFloat(), -scrollY.toFloat())
    }

    /**
     * Draws the notification dot in the top right corner of the icon bounds.
     * @param canvas The canvas to draw to.
     */
    protected fun drawDotIfNecessary(canvas: Canvas) {
        if (!mForceHideDot && (hasDot() || mDotParams.scale > 0)) {
            getIconBounds(mDotParams.iconBounds)
            Utilities.scaleRectAboutCenter(
                mDotParams.iconBounds, IconShape.getNormalizationScale())
            val scrollX = scrollX
            val scrollY = scrollY
            canvas.translate(scrollX.toFloat(), scrollY.toFloat())
            // Feste Punktfarbe aus den Einstellungen; „Automatisch“ lässt die Icon-Farbe stehen.
            val autoColor = mDotParams.color
            DotColorPref.override(context)?.let { mDotParams.color = it }
            mDotRenderer!!.draw(canvas, mDotParams)
            mDotParams.color = autoColor
            canvas.translate(-scrollX.toFloat(), -scrollY.toFloat())
        }
    }

    override fun setForceHideDot(forceHideDot: Boolean) {
        if (mForceHideDot == forceHideDot) {
            return
        }
        mForceHideDot = forceHideDot

        if (forceHideDot) {
            invalidate()
        } else if (hasDot()) {
            animateDotScale(0f, 1f)
        }
    }

    private fun hasDot(): Boolean = mDotInfo != null

    fun getIconBounds(outBounds: Rect) {
        getIconBounds(this, outBounds, iconSize)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (mCenterVertically) {
            val fm = paint.fontMetrics
            val cellHeightPx = iconSize + compoundDrawablePadding +
                    ceil((fm.bottom - fm.top).toDouble()).toInt()
            val height = MeasureSpec.getSize(heightMeasureSpec)
            setPadding(paddingLeft, (height - cellHeightPx) / 2, paddingRight, paddingBottom)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun setTextColor(color: Int) {
        mTextColor = color
        super.setTextColor(getModifiedColor())
    }

    override fun setTextColor(colors: ColorStateList) {
        mTextColor = colors.defaultColor
        if (mTextAlpha.compareTo(1f) == 0) {
            super.setTextColor(colors)
        } else {
            super.setTextColor(getModifiedColor())
        }
    }

    fun shouldTextBeVisible(): Boolean {
        // Text should be visible everywhere but the hotseat.
        val tag = if (parent is FolderIcon) (parent as View).tag else tag
        val info = tag as? ItemInfo
        return info == null || info.container != LauncherSettings.Favorites.CONTAINER_HOTSEAT
    }

    fun setTextVisibility(visible: Boolean) {
        setTextAlpha(if (visible) 1f else 0f)
    }

    private fun setTextAlpha(alpha: Float) {
        mTextAlpha = alpha
        super.setTextColor(getModifiedColor())
    }

    private fun getModifiedColor(): Int {
        if (mTextAlpha == 0f) {
            // Special case to prevent text shadows in high contrast mode
            return Color.TRANSPARENT
        }
        return setColorAlphaBound(mTextColor, (Color.alpha(mTextColor) * mTextAlpha).roundToInt())
    }

    /**
     * Creates an animator to fade the text in or out.
     * @param fadeIn Whether the text should fade in or fade out.
     */
    fun createTextAlphaAnimator(fadeIn: Boolean): ObjectAnimator {
        val toAlpha = if (shouldTextBeVisible() && fadeIn) 1f else 0f
        return ObjectAnimator.ofFloat(this, TEXT_ALPHA_PROPERTY, toAlpha)
    }

    override fun cancelLongPress() {
        super.cancelLongPress()

        mLongPressHelper.cancelLongPress()
    }

    fun applyPromiseState(promiseStateChanged: Boolean) {
        val info = tag as? WorkspaceItemInfo ?: return
        val isPromise = info.hasPromiseIconUi()
        val progressLevel = if (isPromise) {
            if (info.hasStatusFlag(WorkspaceItemInfo.FLAG_INSTALL_SESSION_ACTIVE))
                info.installProgress else 0
        } else 100

        val preloadDrawable = applyProgressLevel(progressLevel)
        if (preloadDrawable != null && promiseStateChanged) {
            preloadDrawable.maybePerformFinishedAnimation()
        }
    }

    fun applyProgressLevel(progressLevel: Int): PreloadIconDrawable? {
        val info = tag as? ItemInfoWithIcon ?: return null
        contentDescription = if (progressLevel >= 100) {
            info.contentDescription ?: ""
        } else if (progressLevel > 0) {
            context.getString(R.string.app_downloading_title, info.title,
                NumberFormat.getPercentInstance().format(progressLevel * 0.01))
        } else {
            context.getString(R.string.app_waiting_download_title, info.title)
        }
        val currentIcon = icon
        if (currentIcon != null) {
            val preloadDrawable: PreloadIconDrawable
            if (currentIcon is PreloadIconDrawable) {
                preloadDrawable = currentIcon
                preloadDrawable.level = progressLevel
            } else {
                preloadDrawable = DrawableFactory.INSTANCE.get(context)
                    .newPendingIcon(context, info)
                preloadDrawable.level = progressLevel
                setIcon(preloadDrawable)
            }
            return preloadDrawable
        }
        return null
    }

    fun applyDotState(itemInfo: ItemInfo, animate: Boolean) {
        if (icon is FastBitmapDrawable) {
            val wasDotted = mDotInfo != null
            mDotInfo = mActivity.getDotInfoForItem(itemInfo)
            val isDotted = mDotInfo != null
            val newDotScale = if (isDotted) 1f else 0f
            mDotRenderer = if (mDisplay == DISPLAY_ALL_APPS) {
                mActivity.deviceProfile.mDotRendererAllApps
            } else {
                mActivity.deviceProfile.mDotRendererWorkSpace
            }
            if (wasDotted || isDotted) {
                // Animate when a dot is first added or when it is removed.
                if (animate && (wasDotted xor isDotted) && isShown) {
                    animateDotScale(newDotScale)
                } else {
                    cancelDotScaleAnim()
                    mDotParams.scale = newDotScale
                    invalidate()
                }
            }
            if (itemInfo.contentDescription != null) {
                contentDescription = if (itemInfo.isDisabled) {
                    context.getString(R.string.disabled_app_label, itemInfo.contentDescription)
                } else if (hasDot()) {
                    val count = mDotInfo!!.notificationCount
                    context.resources.getQuantityString(
                        R.plurals.dotted_app_label, count, itemInfo.contentDescription, count)
                } else {
                    itemInfo.contentDescription
                }
            }
        }
    }

    /**
     * Sets the icon for this view based on the layout direction.
     */
    private fun setIcon(icon: Drawable?) {
        if (mIsIconVisible) {
            applyCompoundDrawables(icon)
        }
        this.icon = icon
        icon?.setVisible(windowVisibility == VISIBLE && isShown, false)
    }

    override fun setIconVisible(visible: Boolean) {
        mIsIconVisible = visible
        val icon = if (visible) this.icon else ColorDrawable(Color.TRANSPARENT)
        applyCompoundDrawables(icon)
    }

    protected open fun applyCompoundDrawables(icon: Drawable?) {
        // If we had already set an icon before, disable relayout as the icon size is the
        // same as before.
        mDisableRelayout = this.icon != null

        icon!!.setBounds(0, 0, iconSize, iconSize)
        if (mLayoutHorizontal) {
            setCompoundDrawablesRelative(icon, null, null, null)
        } else {
            setCompoundDrawables(null, icon, null, null)
        }
        mDisableRelayout = false
    }

    override fun requestLayout() {
        if (!mDisableRelayout) {
            super.requestLayout()
        }
    }

    /**
     * Applies the item info if it is same as what the view is pointing to currently.
     */
    override fun reapplyItemInfo(info: ItemInfoWithIcon) {
        if (tag === info) {
            mIconLoadRequest = null
            mDisableRelayout = true

            // Optimization: Starting in N, pre-uploads the bitmap to RenderThread.
            info.iconBitmap!!.prepareToDraw()

            if (info is AppInfo) {
                applyFromApplicationInfo(info)
            } else if (info is WorkspaceItemInfo) {
                applyFromWorkspaceItem(info)
                mActivity.invalidateParent(info)
            } else if (info is PackageItemInfo) {
                applyFromPackageItemInfo(info)
            }

            mDisableRelayout = false
        }
    }

    /**
     * Verifies that the current icon is high-res otherwise posts a request to load the icon.
     */
    fun verifyHighRes() {
        mIconLoadRequest?.cancel()
        mIconLoadRequest = null
        val info = tag as? ItemInfoWithIcon ?: return
        if (info.usingLowResIcon()) {
            mIconLoadRequest = LauncherAppState.getInstance(context).iconCache
                .updateIconInBackground(this@BubbleTextView, info)
        }
    }

    companion object {
        private const val DISPLAY_WORKSPACE = 0
        private const val DISPLAY_ALL_APPS = 1
        private const val DISPLAY_FOLDER = 2

        private val STATE_PRESSED = intArrayOf(android.R.attr.state_pressed)

        private val DOT_SCALE_PROPERTY: Property<BubbleTextView, Float> =
            object : Property<BubbleTextView, Float>(Float::class.javaPrimitiveType, "dotScale") {
                override fun get(bubbleTextView: BubbleTextView): Float =
                    bubbleTextView.mDotParams.scale

                override fun set(bubbleTextView: BubbleTextView, value: Float) {
                    bubbleTextView.mDotParams.scale = value
                    bubbleTextView.invalidate()
                }
            }

        @JvmField
        val TEXT_ALPHA_PROPERTY: Property<BubbleTextView, Float> =
            object : Property<BubbleTextView, Float>(Float::class.java, "textAlpha") {
                override fun get(bubbleTextView: BubbleTextView): Float =
                    bubbleTextView.mTextAlpha

                override fun set(bubbleTextView: BubbleTextView, alpha: Float) {
                    bubbleTextView.setTextAlpha(alpha)
                }
            }

        @JvmStatic
        fun getIconBounds(iconView: View, outBounds: Rect, iconSize: Int) {
            val top = iconView.paddingTop
            val left = (iconView.width - iconSize) / 2
            val right = left + iconSize
            val bottom = top + iconSize
            outBounds.set(left, top, right, bottom)
        }
    }
}
