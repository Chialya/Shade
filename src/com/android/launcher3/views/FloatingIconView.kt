/*
 * Copyright (C) 2019 The Android Open Source Project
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
package com.android.launcher3.views

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.CancellationSignal
import android.util.AttributeSet
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver.OnGlobalLayoutListener
import android.widget.ImageView
import androidx.annotation.UiThread
import androidx.annotation.WorkerThread
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.android.launcher3.BubbleTextView
import com.android.launcher3.InsettableFrameLayout.LayoutParams
import com.android.launcher3.ItemInfo
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAnimUtils.DRAWABLE_ALPHA
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.Utilities.getBadge
import com.android.launcher3.Utilities.getFullDrawable
import com.android.launcher3.Utilities.mapToRange
import com.android.launcher3.anim.Interpolators.LINEAR
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.dragndrop.DragLayer
import com.android.launcher3.dragndrop.FolderAdaptiveIcon
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.graphics.IconShape
import com.android.launcher3.graphics.ShiftedBitmapDrawable
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.popup.SystemShortcut
import com.android.launcher3.shortcuts.DeepShortcutView
import com.android.launcher3.states.RotationHelper
import com.android.launcher3.util.Executors.MODEL_EXECUTOR

/**
 * A view that is created to look like another view with the purpose of creating fluid animations.
 */
class FloatingIconView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), Animator.AnimatorListener, ClipPathView,
    OnGlobalLayoutListener {

    private var mEndRunnable: Runnable? = null
    private var mLoadIconSignal: CancellationSignal? = null

    private val mLauncher: Launcher = Launcher.getLauncher(context)
    private val mBlurSizeOutline: Int =
        resources.getDimensionPixelSize(R.dimen.blur_size_medium_outline)
    private val mIsRtl: Boolean = Utilities.isRtl(resources)

    private var mIsVerticalBarLayout = false
    private var mIsAdaptiveIcon = false
    private var mIsOpening = false

    private var mIconLoadResult: IconLoadResult? = null

    private var mBadge: Drawable? = null
    private var mForeground: Drawable? = null
    private var mBackground: Drawable? = null
    private var mRotation = 0f
    private var mRevealAnimator: ValueAnimator? = null
    private val mStartRevealRect = Rect()
    private val mEndRevealRect = Rect()
    private var mClipPath: Path? = null
    private var mTaskCornerRadius = 0f

    private var mOriginalIcon: View? = null
    private var mPositionOut: RectF? = null
    private var mOnTargetChangeRunnable: Runnable? = null

    private val mOutline = Rect()
    private val mFinalDrawableBounds = Rect()

    private var mFadeAnimatorSet: AnimatorSet? = null
    private val mListenerView: ListenerView = ListenerView(context, attrs)

    private val mFgSpringY: SpringAnimation
    private var mFgTransY = 0f
    private val mFgSpringX: SpringAnimation
    private var mFgTransX = 0f

    init {
        mFgSpringX = SpringAnimation(this, mFgTransXProperty)
            .setSpring(SpringForce()
                .setDampingRatio(SpringForce.DAMPING_RATIO_LOW_BOUNCY)
                .setStiffness(SpringForce.STIFFNESS_LOW))
        mFgSpringY = SpringAnimation(this, mFgTransYProperty)
            .setSpring(SpringForce()
                .setDampingRatio(SpringForce.DAMPING_RATIO_LOW_BOUNCY)
                .setStiffness(SpringForce.STIFFNESS_LOW))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!mIsOpening) {
            viewTreeObserver.addOnGlobalLayoutListener(this)
            mLauncher.rotationHelper.setCurrentTransitionRequest(RotationHelper.REQUEST_LOCK)
        }
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnGlobalLayoutListener(this)
        super.onDetachedFromWindow()
    }

    /**
     * Positions this view to match the size and location of {@param rect}.
     * @param alpha The alpha to set this view.
     * @param progress A value from [0, 1] that represents the animation progress.
     * @param shapeProgressStart The progress value at which to start the shape reveal.
     * @param cornerRadius The corner radius of {@param rect}.
     */
    fun update(
        rect: RectF, alpha: Float, progress: Float, shapeProgressStart: Float,
        cornerRadius: Float, isOpening: Boolean
    ) {
        setAlpha(alpha)

        val lp = layoutParams as LayoutParams
        val dX = if (mIsRtl)
            rect.left - (mLauncher.deviceProfile.widthPx - lp.marginStart - lp.width)
        else
            rect.left - lp.marginStart
        val dY = rect.top - lp.topMargin
        translationX = dX
        translationY = dY

        val minSize = Math.min(lp.width, lp.height).toFloat()
        val scaleX = rect.width() / minSize
        val scaleY = rect.height() / minSize
        val scale = Math.max(1f, Math.min(scaleX, scaleY))

        pivotX = 0f
        pivotY = 0f
        setScaleX(scale)
        setScaleY(scale)

        // shapeRevealProgress = 1 when progress = shapeProgressStart + SHAPE_PROGRESS_DURATION
        val toMax = if (isOpening) 1 / SHAPE_PROGRESS_DURATION else 1f
        val shapeRevealProgress = Utilities.boundToRange(mapToRange(
            Math.max(shapeProgressStart, progress), shapeProgressStart, 1f, 0f, toMax,
            LINEAR), 0f, 1f)

        if (mIsVerticalBarLayout) {
            mOutline.right = (rect.width() / scale).toInt()
        } else {
            mOutline.bottom = (rect.height() / scale).toInt()
        }

        mTaskCornerRadius = cornerRadius / scale
        if (mIsAdaptiveIcon) {
            if (!isOpening && progress >= shapeProgressStart) {
                var revealAnimator = mRevealAnimator
                if (revealAnimator == null) {
                    revealAnimator = IconShape.getShape().createRevealAnimator(
                        this, mStartRevealRect, mOutline, mTaskCornerRadius, !isOpening)
                            as ValueAnimator
                    mRevealAnimator = revealAnimator
                    revealAnimator.addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            mRevealAnimator = null
                        }
                    })
                    revealAnimator.start()
                    // We pause here so we can set the current fraction ourselves.
                    revealAnimator.pause()
                }
                revealAnimator.setCurrentFraction(shapeRevealProgress)
            }

            val drawableScale =
                (if (mIsVerticalBarLayout) mOutline.width() else mOutline.height()) / minSize
            setBackgroundDrawableBounds(drawableScale)
            if (isOpening) {
                // Center align foreground
                val height = mFinalDrawableBounds.height()
                val width = mFinalDrawableBounds.width()
                val diffY = if (mIsVerticalBarLayout) 0
                else (((height * drawableScale) - height) / 2).toInt()
                val diffX = if (mIsVerticalBarLayout)
                    (((width * drawableScale) - width) / 2).toInt()
                else 0
                sTmpRect.set(mFinalDrawableBounds)
                sTmpRect.offset(diffX, diffY)
                mForeground!!.bounds = sTmpRect
            } else {
                // Spring the foreground relative to the icon's movement within the DragLayer.
                val diffX = (dX / mLauncher.deviceProfile.availableWidthPx *
                        FG_TRANS_X_FACTOR).toInt()
                val diffY = (dY / mLauncher.deviceProfile.availableHeightPx *
                        FG_TRANS_Y_FACTOR).toInt()

                mFgSpringX.animateToFinalPosition(diffX.toFloat())
                mFgSpringY.animateToFinalPosition(diffY.toFloat())
            }
        }
        invalidate()
        invalidateOutline()
    }

    override fun onAnimationEnd(animator: Animator) {
        mLoadIconSignal?.cancel()
        val endRunnable = mEndRunnable
        if (endRunnable != null) {
            endRunnable.run()
        } else {
            // End runnable also ends the reveal animator, so we manually handle it here.
            mRevealAnimator?.end()
        }
    }

    /**
     * Sets the size and position of this view to match {@param v}.
     *
     * @param v The view to copy
     * @param positionOut Rect that will hold the size and position of v.
     */
    private fun matchPositionOf(
        launcher: Launcher, v: View, isOpening: Boolean,
        positionOut: RectF
    ) {
        val rotation = getLocationBoundsForView(launcher, v, isOpening, positionOut)
        val lp = LayoutParams(
            Math.round(positionOut.width()),
            Math.round(positionOut.height()))
        updatePosition(rotation, positionOut, lp)
        layoutParams = lp
    }

    private fun updatePosition(rotation: Float, position: RectF, lp: LayoutParams) {
        mRotation = rotation
        mPositionOut!!.set(position)
        lp.ignoreInsets = true
        // Position the floating view exactly on top of the original
        lp.topMargin = Math.round(position.top)
        if (mIsRtl) {
            lp.marginStart = Math.round(mLauncher.deviceProfile.widthPx - position.right)
        } else {
            lp.marginStart = Math.round(position.left)
        }
        // Set the properties here already to make sure they are available when running the first
        // animation frame.
        val left = if (mIsRtl)
            mLauncher.deviceProfile.widthPx - lp.marginStart - lp.width
        else
            lp.leftMargin
        layout(left, lp.topMargin, left + lp.width, lp.topMargin + lp.height)
    }

    /**
     * Sets the drawables of the {@param originalView} onto this view.
     *
     * @param originalView The View that the FloatingIconView will replace.
     * @param drawable The drawable of the original view.
     * @param badge The badge of the original view.
     * @param iconOffset The amount of offset needed to match this view with the original view.
     */
    @UiThread
    private fun setIcon(originalView: View, drawable: Drawable?, badge: Drawable?, iconOffset: Int) {
        mBadge = badge

        mIsAdaptiveIcon = drawable is AdaptiveIconDrawable
        if (drawable is AdaptiveIconDrawable) {
            val isFolderIcon = drawable is FolderAdaptiveIcon

            val background: Drawable = drawable.background ?: ColorDrawable(Color.TRANSPARENT)
            mBackground = background
            val foreground: Drawable = drawable.foreground ?: ColorDrawable(Color.TRANSPARENT)
            mForeground = foreground

            val lp = layoutParams as LayoutParams
            val originalHeight = lp.height
            val originalWidth = lp.width

            val blurMargin = mBlurSizeOutline / 2
            mFinalDrawableBounds.set(0, 0, originalWidth, originalHeight)

            if (!isFolderIcon) {
                mFinalDrawableBounds.inset(iconOffset - blurMargin, iconOffset - blurMargin)
            }
            foreground.bounds = mFinalDrawableBounds
            background.bounds = mFinalDrawableBounds

            mStartRevealRect.set(0, 0, originalWidth, originalHeight)

            val b = mBadge
            if (b != null) {
                b.bounds = mStartRevealRect
                if (!mIsOpening && !isFolderIcon) {
                    DRAWABLE_ALPHA.set(b, 0)
                }
            }

            if (isFolderIcon) {
                (originalView as FolderIcon).getPreviewBounds(sTmpRect)
                val bgStroke = originalView.backgroundStrokeWidth
                if (foreground is ShiftedBitmapDrawable) {
                    foreground.shiftX = foreground.shiftX - sTmpRect.left - bgStroke
                    foreground.shiftY = foreground.shiftY - sTmpRect.top - bgStroke
                }
                if (b is ShiftedBitmapDrawable) {
                    b.shiftX = b.shiftX - sTmpRect.left - bgStroke
                    b.shiftY = b.shiftY - sTmpRect.top - bgStroke
                }
            } else {
                Utilities.scaleRectAboutCenter(mStartRevealRect,
                    IconShape.getNormalizationScale())
            }

            val aspectRatio = mLauncher.deviceProfile.aspectRatio
            if (mIsVerticalBarLayout) {
                lp.width = Math.max(lp.width.toFloat(), lp.height * aspectRatio).toInt()
            } else {
                lp.height = Math.max(lp.height.toFloat(), lp.width * aspectRatio).toInt()
            }

            val left = if (mIsRtl)
                mLauncher.deviceProfile.widthPx - lp.marginStart - lp.width
            else
                lp.leftMargin
            layout(left, lp.topMargin, left + lp.width, lp.topMargin + lp.height)

            val scale = Math.max(lp.height.toFloat() / originalHeight,
                lp.width.toFloat() / originalWidth)
            val bgDrawableStartScale: Float
            if (mIsOpening) {
                bgDrawableStartScale = 1f
                mOutline.set(0, 0, originalWidth, originalHeight)
            } else {
                bgDrawableStartScale = scale
                mOutline.set(0, 0, lp.width, lp.height)
            }
            setBackgroundDrawableBounds(bgDrawableStartScale)
            mEndRevealRect.set(0, 0, lp.width, lp.height)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(mOutline, mTaskCornerRadius)
                }
            }
            clipToOutline = true
        } else {
            setBackground(drawable)
            clipToOutline = false
        }

        invalidate()
        invalidateOutline()
    }

    /**
     * Checks if the icon result is loaded. If true, we set the icon immediately. Else, we add a
     * callback to set the icon once the icon result is loaded.
     */
    private fun checkIconResult(originalView: View) {
        val cancellationSignal = CancellationSignal()

        val result = mIconLoadResult
        if (result == null) {
            Log.w(TAG, "No icon load result found in checkIconResult")
            return
        }

        synchronized(result) {
            if (result.isIconLoaded) {
                setIcon(originalView, result.drawable, result.badge, result.iconOffset)
                hideOriginalView(originalView)
            } else {
                result.onIconLoaded = Runnable {
                    if (cancellationSignal.isCanceled) {
                        return@Runnable
                    }

                    setIcon(originalView, result.drawable, result.badge, result.iconOffset)
                    visibility = VISIBLE
                    hideOriginalView(originalView)
                }
                mLoadIconSignal = cancellationSignal
            }
        }
    }

    private fun hideOriginalView(originalView: View?) {
        if (originalView is IconLabelDotView) {
            originalView.setIconVisible(false)
            originalView.setForceHideDot(true)
        } else {
            originalView!!.visibility = INVISIBLE
        }
    }

    private fun setBackgroundDrawableBounds(scale: Float) {
        sTmpRect.set(mFinalDrawableBounds)
        Utilities.scaleRectAboutCenter(sTmpRect, scale)
        // Since the drawable is at the top of the view, we need to offset to keep it centered.
        if (mIsVerticalBarLayout) {
            sTmpRect.offsetTo((mFinalDrawableBounds.left * scale).toInt(), sTmpRect.top)
        } else {
            sTmpRect.offsetTo(sTmpRect.left, (mFinalDrawableBounds.top * scale).toInt())
        }
        mBackground!!.bounds = sTmpRect
    }

    override fun setClipPath(clipPath: Path?) {
        mClipPath = clipPath
        invalidate()
    }

    override fun draw(canvas: Canvas) {
        val count = canvas.save()
        canvas.rotate(mRotation,
            mFinalDrawableBounds.exactCenterX(), mFinalDrawableBounds.exactCenterY())
        mClipPath?.let { canvas.clipPath(it) }
        super.draw(canvas)
        mBackground?.draw(canvas)
        val fg = mForeground
        if (fg != null) {
            val count2 = canvas.save()
            canvas.translate(mFgTransX, mFgTransY)
            fg.draw(canvas)
            canvas.restoreToCount(count2)
        }
        mBadge?.draw(canvas)
        canvas.restoreToCount(count)
    }

    fun fastFinish() {
        mLoadIconSignal?.cancel()
        val endRunnable = mEndRunnable
        if (endRunnable != null) {
            endRunnable.run()
            mEndRunnable = null
        }
        val fade = mFadeAnimatorSet
        if (fade != null) {
            fade.end()
            mFadeAnimatorSet = null
        }
    }

    override fun onAnimationStart(animator: Animator) {
        if (mIconLoadResult?.isIconLoaded == true) {
            visibility = VISIBLE
        }
        if (!mIsOpening) {
            // When closing an app, we want the item on the workspace to be invisible immediately
            hideOriginalView(mOriginalIcon)
        }
    }

    override fun onAnimationCancel(animator: Animator) {}

    override fun onAnimationRepeat(animator: Animator) {}

    override fun onGlobalLayout() {
        val original = mOriginalIcon!!
        val positionOut = mPositionOut
        if (original.isAttachedToWindow && positionOut != null) {
            val rotation = getLocationBoundsForView(mLauncher, original, mIsOpening, sTmpRectF)
            if (rotation != mRotation || sTmpRectF != positionOut) {
                updatePosition(rotation, sTmpRectF, layoutParams as LayoutParams)
                mOnTargetChangeRunnable?.run()
            }
        }
    }

    fun setOnTargetChangeListener(onTargetChangeListener: Runnable?) {
        mOnTargetChangeRunnable = onTargetChangeListener
    }

    private fun createFadeAnimation(originalView: View, dragLayer: DragLayer): AnimatorSet {
        val fade = AnimatorSet()
        fade.duration = FADE_DURATION_MS.toLong()
        fade.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationStart(animation: Animator) {
                originalView.visibility = VISIBLE
            }

            override fun onAnimationEnd(animation: Animator) {
                finish(dragLayer)
            }
        })

        val b = mBadge
        if (b != null) {
            val badgeFade = ObjectAnimator.ofInt(b, DRAWABLE_ALPHA, 255)
            badgeFade.addUpdateListener { invalidate() }
            fade.play(badgeFade)
        }

        if (originalView is IconLabelDotView) {
            val view: IconLabelDotView = originalView
            fade.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    view.setIconVisible(true)
                    view.setForceHideDot(false)
                }
            })
        }

        if (originalView is BubbleTextView) {
            val btv: BubbleTextView = originalView
            fade.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationStart(animation: Animator) {
                    btv.setIconVisible(true)
                    btv.setForceHideDot(true)
                }
            })
            fade.play(ObjectAnimator.ofInt(btv.icon, DRAWABLE_ALPHA, 0, 255))
        } else if (originalView !is FolderIcon) {
            fade.play(ObjectAnimator.ofFloat(originalView, ALPHA, 0f, 1f))
        }

        return fade
    }

    private fun finish(dragLayer: DragLayer) {
        (dragLayer.parent as ViewGroup).removeView(this)
        dragLayer.removeView(mListenerView)
        recycle()
        mLauncher.viewCache.recycleView(R.layout.floating_icon_view, this)
    }

    private fun recycle() {
        translationX = 0f
        translationY = 0f
        scaleX = 1f
        scaleY = 1f
        alpha = 1f
        background = null
        mLoadIconSignal?.cancel()
        mLoadIconSignal = null
        mEndRunnable = null
        mIsAdaptiveIcon = false
        mForeground = null
        mBackground = null
        mClipPath = null
        mFinalDrawableBounds.setEmpty()
        mRevealAnimator?.cancel()
        mRevealAnimator = null
        mFadeAnimatorSet?.cancel()
        mPositionOut = null
        mFadeAnimatorSet = null
        mListenerView.setListener(null)
        mOriginalIcon = null
        mOnTargetChangeRunnable = null
        mTaskCornerRadius = 0f
        mOutline.setEmpty()
        mFgTransY = 0f
        mFgSpringX.cancel()
        mFgTransX = 0f
        mFgSpringY.cancel()
        mBadge = null
        sTmpObjArray[0] = null
        mIconLoadResult = null
    }

    class IconLoadResult(@JvmField val itemInfo: ItemInfo) {
        @JvmField var drawable: Drawable? = null
        @JvmField var badge: Drawable? = null
        @JvmField var iconOffset = 0
        @JvmField var onIconLoaded: Runnable? = null
        @JvmField var isIconLoaded = false
    }

    companion object {
        private val TAG = FloatingIconView::class.java.simpleName

        // Manages loading the icon on a worker thread
        private var sIconLoadResult: IconLoadResult? = null

        const val SHAPE_PROGRESS_DURATION = 0.10f
        private const val FADE_DURATION_MS = 200
        private val sTmpRect = Rect()
        private val sTmpRectF = RectF()
        private val sTmpObjArray = arrayOfNulls<Any>(1)

        // We spring the foreground drawable relative to the icon's movement in the DragLayer.
        // We then use these two factor values to scale the movement of the fg within this view.
        private const val FG_TRANS_X_FACTOR = 60
        private const val FG_TRANS_Y_FACTOR = 75

        private val mFgTransYProperty =
            object : FloatPropertyCompat<FloatingIconView>("FloatingViewFgTransY") {
                override fun getValue(view: FloatingIconView): Float = view.mFgTransY

                override fun setValue(view: FloatingIconView, transY: Float) {
                    view.mFgTransY = transY
                    view.invalidate()
                }
            }

        private val mFgTransXProperty =
            object : FloatPropertyCompat<FloatingIconView>("FloatingViewFgTransX") {
                override fun getValue(view: FloatingIconView): Float = view.mFgTransX

                override fun setValue(view: FloatingIconView, transX: Float) {
                    view.mFgTransX = transX
                    view.invalidate()
                }
            }

        /**
         * Gets the location bounds of a view and returns the overall rotation.
         * - For DeepShortcutView, we return the bounds of the icon view.
         * - For BubbleTextView, we return the icon bounds.
         */
        private fun getLocationBoundsForView(
            launcher: Launcher, view: View, isOpening: Boolean,
            outRect: RectF
        ): Float {
            var v: View? = view
            var ignoreTransform = !isOpening
            if (v is DeepShortcutView) {
                v = v.bubbleText
                ignoreTransform = false
            } else if (v!!.parent is DeepShortcutView) {
                v = (v.parent as DeepShortcutView).iconView
                ignoreTransform = false
            }
            if (v == null) {
                return 0f
            }

            val iconBounds = Rect()
            when (v) {
                is BubbleTextView -> v.getIconBounds(iconBounds)
                is FolderIcon -> v.getPreviewBounds(iconBounds)
                else -> iconBounds.set(0, 0, v.width, v.height)
            }

            val points = floatArrayOf(iconBounds.left.toFloat(), iconBounds.top.toFloat(),
                iconBounds.right.toFloat(), iconBounds.bottom.toFloat())
            val rotation = floatArrayOf(0f)
            Utilities.getDescendantCoordRelativeToAncestor(v, launcher.dragLayer, points,
                false, ignoreTransform, rotation)
            outRect.set(
                Math.min(points[0], points[2]),
                Math.min(points[1], points[3]),
                Math.max(points[0], points[2]),
                Math.max(points[1], points[3]))
            return rotation[0]
        }

        /**
         * Loads the icon and saves the results to [sIconLoadResult].
         * Runs onIconLoaded callback (if any), which signifies that the FloatingIconView is
         * ready to display the icon. Otherwise, the FloatingIconView will grab the results when its
         * initialized.
         *
         * @param originalView The View that the FloatingIconView will replace.
         * @param info ItemInfo of the originalView
         * @param pos The position of the view.
         */
        @WorkerThread
        private fun getIconResult(
            l: Launcher, originalView: View, info: ItemInfo, pos: RectF,
            iconLoadResult: IconLoadResult
        ) {
            var drawable: Drawable?
            var badge: Drawable? = null
            val supportsAdaptiveIcons = BaseFlags.ADAPTIVE_ICON_WINDOW_ANIM.get()
            val btvIcon = (originalView as? BubbleTextView)?.icon
            if (info is SystemShortcut<*>) {
                drawable = when (originalView) {
                    is ImageView -> originalView.drawable
                    is DeepShortcutView -> originalView.iconView.background
                    else -> originalView.background
                }
            } else {
                val isFolderIcon = originalView is FolderIcon
                val width = if (isFolderIcon) originalView.width else pos.width().toInt()
                val height = if (isFolderIcon) originalView.height else pos.height().toInt()
                if (supportsAdaptiveIcons) {
                    drawable = getFullDrawable(l, info, width, height, false, sTmpObjArray)
                    if (drawable is AdaptiveIconDrawable) {
                        badge = getBadge(l, info, sTmpObjArray[0])
                    } else {
                        // The drawable we get back is not an adaptive icon, so we need to use the
                        // BubbleTextView icon that is already legacy treated.
                        drawable = btvIcon
                    }
                } else {
                    drawable = if (originalView is BubbleTextView) {
                        // Similar to DragView, we simply use the BubbleTextView icon here.
                        btvIcon
                    } else {
                        getFullDrawable(l, info, width, height, false, sTmpObjArray)
                    }
                }
            }

            drawable = drawable?.constantState?.newDrawable()
            val iconOffset = getOffsetForIconBounds(l, drawable, pos)
            synchronized(iconLoadResult) {
                iconLoadResult.drawable = drawable
                iconLoadResult.badge = badge
                iconLoadResult.iconOffset = iconOffset
                val onLoaded = iconLoadResult.onIconLoaded
                if (onLoaded != null) {
                    l.mainExecutor.execute(onLoaded)
                    iconLoadResult.onIconLoaded = null
                }
                iconLoadResult.isIconLoaded = true
            }
        }

        @WorkerThread
        private fun getOffsetForIconBounds(l: Launcher, drawable: Drawable?, position: RectF): Int {
            if (drawable !is AdaptiveIconDrawable) {
                return 0
            }
            val blurSizeOutline =
                l.resources.getDimensionPixelSize(R.dimen.blur_size_medium_outline)

            val bounds = Rect(0, 0, position.width().toInt() + blurSizeOutline,
                position.height().toInt() + blurSizeOutline)
            bounds.inset(blurSizeOutline / 2, blurSizeOutline / 2)

            LauncherIcons.obtain(l).use { li ->
                Utilities.scaleRectAboutCenter(bounds, li.getNormalizer().getScale(drawable, null,
                    null, null))
            }

            bounds.inset(
                (-bounds.width() * AdaptiveIconDrawable.getExtraInsetFraction()).toInt(),
                (-bounds.height() * AdaptiveIconDrawable.getExtraInsetFraction()).toInt()
            )

            return bounds.left
        }

        /**
         * Loads the icon drawable on a worker thread to reduce latency between swapping views.
         */
        @UiThread
        @JvmStatic
        fun fetchIcon(l: Launcher, v: View, info: ItemInfo, isOpening: Boolean): IconLoadResult {
            val result = IconLoadResult(info)
            MODEL_EXECUTOR.handler.postAtFrontOfQueue {
                val position = RectF()
                getLocationBoundsForView(l, v, isOpening, position)
                getIconResult(l, v, info, position, result)
            }

            sIconLoadResult = result
            return result
        }

        /**
         * Creates a floating icon view for {@param originalView}.
         * @param originalView The view to copy
         * @param hideOriginal If true, it will hide {@param originalView} while this view is
         *                     visible. Else, we will not draw anything in this view.
         * @param positionOut Rect that will hold the size and position of v.
         * @param isOpening True if this view replaces the icon for app open animation.
         */
        @JvmStatic
        fun getFloatingIconView(
            launcher: Launcher, originalView: View,
            hideOriginal: Boolean, positionOut: RectF, isOpening: Boolean
        ): FloatingIconView {
            val dragLayer: DragLayer = launcher.dragLayer
            val parent = dragLayer.parent as ViewGroup
            val view: FloatingIconView = launcher.viewCache.getView(R.layout.floating_icon_view,
                launcher, parent)
            view.recycle()

            // Get the drawable on the background thread
            val shouldLoadIcon = originalView.tag is ItemInfo && hideOriginal
            if (shouldLoadIcon) {
                val cached = sIconLoadResult
                if (cached != null && cached.itemInfo === originalView.tag) {
                    view.mIconLoadResult = cached
                } else {
                    view.mIconLoadResult = fetchIcon(launcher, originalView,
                        originalView.tag as ItemInfo, isOpening)
                }
            }
            sIconLoadResult = null

            view.mIsVerticalBarLayout = launcher.deviceProfile.isVerticalBarLayout
            view.mIsOpening = isOpening
            view.mOriginalIcon = originalView
            view.mPositionOut = positionOut

            // Match the position of the original view.
            view.matchPositionOf(launcher, originalView, isOpening, positionOut)

            // We need to add it to the overlay, but keep it invisible until animation starts..
            view.visibility = INVISIBLE
            parent.addView(view)
            dragLayer.addView(view.mListenerView)
            view.mListenerView.setListener { view.fastFinish() }

            view.mEndRunnable = Runnable {
                view.mEndRunnable = null

                if (hideOriginal) {
                    if (isOpening) {
                        if (originalView is BubbleTextView) {
                            originalView.setIconVisible(true)
                            originalView.setForceHideDot(false)
                        } else {
                            originalView.visibility = VISIBLE
                        }
                        view.finish(dragLayer)
                    } else {
                        val fade = view.createFadeAnimation(originalView, dragLayer)
                        view.mFadeAnimatorSet = fade
                        fade.start()
                    }
                } else {
                    view.finish(dragLayer)
                }
            }

            // Must be called after matchPositionOf so that we know what size to load.
            // Must be called after the fastFinish listener and end runnable is created so that
            // the icon is not left in a hidden state.
            if (shouldLoadIcon) {
                view.checkIconResult(originalView)
            }

            return view
        }
    }
}
