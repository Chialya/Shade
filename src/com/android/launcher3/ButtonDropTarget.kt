/*
 * Copyright (C) 2010 The Android Open Source Project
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

import android.animation.AnimatorSet
import android.animation.FloatArrayEvaluator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.Property
import android.view.LayoutInflater
import android.view.View
import android.view.View.OnClickListener
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityEvent
import android.widget.PopupWindow
import android.widget.TextView
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.anim.Interpolators
import com.android.launcher3.dragndrop.DragController
import com.android.launcher3.dragndrop.DragLayer
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.dragndrop.DragView
import com.android.launcher3.util.Themes
import com.android.launcher3.util.Thunk

/**
 * Implements a DropTarget.
 */
abstract class ButtonDropTarget @JvmOverloads constructor(
    context: Context, attrs: AttributeSet?, defStyle: Int = 0
) : TextView(context, attrs, defStyle), DropTarget, DragController.DragListener, OnClickListener {

    @JvmField
    protected val mLauncher: Launcher = Launcher.getLauncher(context)

    private val mBottomDragPadding: Int =
        resources.getDimensionPixelSize(R.dimen.drop_target_drag_padding)

    @JvmField
    protected var mDropTargetBar: DropTargetBar? = null

    /** Whether this drop target is active for the current drag */
    @JvmField
    protected var mActive = false

    /** Whether an accessible drag is in progress */
    private var mAccessibleDrag = false

    /** An item must be dragged at least this many pixels before this drop target is enabled. */
    private val mDragDistanceThreshold: Int =
        resources.getDimensionPixelSize(R.dimen.drag_distanceThreshold)

    /** The paint applied to the drag view on hover */
    @JvmField
    protected var mHoverColor = 0

    @JvmField
    protected var mText: CharSequence? = null

    @JvmField
    protected var mOriginalTextColor: ColorStateList? = null

    @JvmField
    protected var mDrawable: Drawable? = null

    private var mTextVisible = true

    private var mToolTip: PopupWindow? = null
    private var mToolTipLocation = 0

    private var mCurrentColorAnim: AnimatorSet? = null

    @Thunk
    @JvmField
    var mSrcFilter: ColorMatrix? = null

    @Thunk
    @JvmField
    var mDstFilter: ColorMatrix? = null

    @Thunk
    @JvmField
    var mCurrentFilter: ColorMatrix? = null

    override fun onFinishInflate() {
        super.onFinishInflate()
        mText = text
        mOriginalTextColor = textColors
        contentDescription = mText
    }

    protected fun updateText(resId: Int) {
        setText(resId)
        mText = text
        contentDescription = mText
    }

    protected fun setDrawable(resId: Int) {
        // We do not set the drawable in the xml as that inflates two drawables corresponding to
        // drawableLeft and drawableStart.
        if (mTextVisible) {
            setCompoundDrawablesRelativeWithIntrinsicBounds(resId, 0, 0, 0)
            mDrawable = compoundDrawablesRelative[0]
        } else {
            setCompoundDrawablesRelativeWithIntrinsicBounds(0, resId, 0, 0)
            mDrawable = compoundDrawablesRelative[1]
        }
    }

    fun setDropTargetBar(dropTargetBar: DropTargetBar?) {
        mDropTargetBar = dropTargetBar
    }

    private fun hideTooltip() {
        mToolTip?.let {
            it.dismiss()
            mToolTip = null
        }
    }

    final override fun onDragEnter(d: DragObject) {
        if (!d.accessibleDrag && !mTextVisible) {
            // Show tooltip
            hideTooltip()

            val message = LayoutInflater.from(context).inflate(
                R.layout.drop_target_tool_tip, null
            ) as TextView
            message.text = mText

            val toolTip = PopupWindow(message, WRAP_CONTENT, WRAP_CONTENT)
            mToolTip = toolTip
            var x = 0
            var y = 0
            if (mToolTipLocation != TOOLTIP_DEFAULT) {
                y = -measuredHeight
                message.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
                x = if (mToolTipLocation == TOOLTIP_LEFT) {
                    -measuredWidth - message.measuredWidth / 2
                } else {
                    measuredWidth / 2 + message.measuredWidth / 2
                }
            }
            toolTip.showAsDropDown(this, x, y)
        }

        d.dragView!!.setColor(mHoverColor)
        animateTextColor(mHoverColor)
        d.stateAnnouncer?.cancel()
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED)
    }

    override fun onDragOver(d: DragObject) {
        // Do nothing
    }

    protected fun resetHoverColor() {
        animateTextColor(mOriginalTextColor!!.defaultColor)
    }

    private fun animateTextColor(targetColor: Int) {
        mCurrentColorAnim?.cancel()

        val colorAnim = AnimatorSet()
        mCurrentColorAnim = colorAnim
        colorAnim.duration = DragView.COLOR_CHANGE_DURATION.toLong()

        if (mSrcFilter == null) {
            mSrcFilter = ColorMatrix()
            mDstFilter = ColorMatrix()
            mCurrentFilter = ColorMatrix()
        }
        val srcFilter = mSrcFilter!!
        val dstFilter = mDstFilter!!
        val currentFilter = mCurrentFilter!!

        val defaultTextColor = mOriginalTextColor!!.defaultColor
        Themes.setColorChangeOnMatrix(defaultTextColor, getTextColor(), srcFilter)
        Themes.setColorChangeOnMatrix(defaultTextColor, targetColor, dstFilter)

        val anim1 = ValueAnimator.ofObject(
            FloatArrayEvaluator(currentFilter.array),
            srcFilter.array, dstFilter.array
        )
        anim1.addUpdateListener {
            mDrawable!!.colorFilter = ColorMatrixColorFilter(currentFilter)
            invalidate()
        }

        colorAnim.play(anim1)
        colorAnim.play(ObjectAnimator.ofArgb(this, TEXT_COLOR, targetColor))
        colorAnim.start()
    }

    final override fun onDragExit(d: DragObject) {
        hideTooltip()

        if (!d.dragComplete) {
            d.dragView!!.setColor(0)
            resetHoverColor()
        } else {
            // Restore the hover color
            d.dragView!!.setColor(mHoverColor)
        }
    }

    override fun onDragStart(dragObject: DragObject, options: DragOptions) {
        mActive = supportsDrop(dragObject.dragInfo)
        mDrawable!!.colorFilter = null
        mCurrentColorAnim?.let {
            it.cancel()
            mCurrentColorAnim = null
        }
        setTextColor(mOriginalTextColor)
        visibility = if (mActive) View.VISIBLE else View.GONE

        mAccessibleDrag = options.isAccessibleDrag
        setOnClickListener(if (mAccessibleDrag) this else null)
    }

    final override fun acceptDrop(dragObject: DragObject): Boolean {
        return supportsDrop(dragObject.dragInfo)
    }

    protected abstract fun supportsDrop(info: ItemInfo?): Boolean

    abstract fun supportsAccessibilityDrop(info: ItemInfo?, view: View?): Boolean

    override fun isDropEnabled(): Boolean {
        return mActive && (mAccessibleDrag ||
                mLauncher.dragController.distanceDragged >= mDragDistanceThreshold)
    }

    override fun onDragEnd() {
        mActive = false
        setOnClickListener(null)
    }

    /**
     * On drop animate the dropView to the icon.
     */
    override fun onDrop(d: DragObject, options: DragOptions) {
        if (options.isFlingToDelete) {
            // FlingAnimation handles the animation and then calls completeDrop().
            return
        }
        val dragLayer: DragLayer = mLauncher.dragLayer
        val from = Rect()
        dragLayer.getViewRectRelativeToSelf(d.dragView!!, from)

        val to = getIconRect(d)
        val scale = to.width().toFloat() / from.width()
        mDropTargetBar!!.deferOnDragEnd()

        val onAnimationEndRunnable = Runnable {
            completeDrop(d)
            mDropTargetBar!!.onDragEnd()
            mLauncher.stateManager.goToState(LauncherState.NORMAL)
        }

        dragLayer.animateView(
            d.dragView!!, from, to, scale, 1f, 1f, 0.1f, 0.1f,
            DRAG_VIEW_DROP_DURATION,
            Interpolators.DEACCEL_2, Interpolators.LINEAR, onAnimationEndRunnable,
            DragLayer.ANIMATION_END_DISAPPEAR, null
        )
    }

    abstract fun getAccessibilityAction(): Int

    override fun prepareAccessibilityDrop() {}

    abstract fun onAccessibilityDrop(view: View?, item: ItemInfo?)

    abstract fun completeDrop(d: DragObject)

    override fun getHitRectRelativeToDragLayer(outRect: Rect) {
        super.getHitRect(outRect)
        outRect.bottom += mBottomDragPadding

        sTempCords[0] = 0
        sTempCords[1] = 0
        mLauncher.dragLayer.getDescendantCoordRelativeToSelf(this, sTempCords)
        outRect.offsetTo(sTempCords[0], sTempCords[1])
    }

    fun getIconRect(dragObject: DragObject): Rect {
        val viewWidth = dragObject.dragView!!.measuredWidth
        val viewHeight = dragObject.dragView!!.measuredHeight
        val drawableWidth = mDrawable!!.intrinsicWidth
        val drawableHeight = mDrawable!!.intrinsicHeight
        val dragLayer: DragLayer = mLauncher.dragLayer

        // Find the rect to animate to (the view is center aligned)
        val to = Rect()
        dragLayer.getViewRectRelativeToSelf(this, to)

        val width = drawableWidth
        val height = drawableHeight

        val left: Int
        val right: Int

        if (Utilities.isRtl(resources)) {
            right = to.right - paddingRight
            left = right - width
        } else {
            left = to.left + paddingLeft
            right = left + width
        }

        val top = to.top + (measuredHeight - height) / 2
        val bottom = top + height

        to.set(left, top, right, bottom)

        // Center the destination rect about the trash icon
        val xOffset = -(viewWidth - width) / 2
        val yOffset = -(viewHeight - height) / 2
        to.offset(xOffset, yOffset)

        return to
    }

    override fun onClick(v: View) {
        mLauncher.accessibilityDelegate.handleAccessibleDrop(this, null, null)
    }

    fun getTextColor(): Int {
        return textColors.defaultColor
    }

    fun setTextVisible(isVisible: Boolean) {
        val newText = if (isVisible) mText else ""
        if (mTextVisible != isVisible || !TextUtils.equals(newText, text)) {
            mTextVisible = isVisible
            text = newText
            if (mTextVisible) {
                setCompoundDrawablesRelativeWithIntrinsicBounds(mDrawable, null, null, null)
            } else {
                setCompoundDrawablesRelativeWithIntrinsicBounds(null, mDrawable, null, null)
            }
        }
    }

    fun setToolTipLocation(location: Int) {
        mToolTipLocation = location
        hideTooltip()
    }

    fun isTextTruncated(availableWidth: Int): Boolean {
        val width = availableWidth - (paddingLeft + paddingRight + mDrawable!!.intrinsicWidth
                + compoundDrawablePadding)
        val displayedText = TextUtils.ellipsize(
            mText, paint, width.toFloat(),
            TextUtils.TruncateAt.END
        )
        return mText != displayedText
    }

    companion object {
        private val TEXT_COLOR: Property<ButtonDropTarget, Int> =
            object : Property<ButtonDropTarget, Int>(Int::class.javaPrimitiveType, "textColor") {

                override fun get(target: ButtonDropTarget): Int {
                    return target.getTextColor()
                }

                override fun set(target: ButtonDropTarget, value: Int) {
                    target.setTextColor(value)
                }
            }

        private val sTempCords = IntArray(2)
        private const val DRAG_VIEW_DROP_DURATION = 285

        const val TOOLTIP_DEFAULT = 0
        const val TOOLTIP_LEFT = 1
        const val TOOLTIP_RIGHT = 2
    }
}
