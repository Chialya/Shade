package com.android.launcher3.pageindicators

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.Property
import android.view.Gravity
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import com.android.launcher3.Insettable
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.uioverrides.WallpaperColorInfo

/**
 * A PageIndicator that briefly shows a fraction of a line when moving between pages
 *
 * The fraction is 1 / number of pages and the position is based on the progress of the page scroll.
 */
open class WorkspacePageIndicator @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle), Insettable, PageIndicator {

    private val mAnimators = arrayOfNulls<ValueAnimator>(ANIMATOR_COUNT)

    private val mDelayedLineFadeHandler = Handler(Looper.getMainLooper())
    private val mLauncher: Launcher

    private var mShouldAutoHide = true

    // The alpha of the line when it is showing.
    private var mActiveAlpha = 0
    // The alpha that the line is being animated to or already at (either 0 or mActiveAlpha).
    private var mToAlpha = 0
    // A float value representing the number of pages, to allow for an animation when it changes.
    private var mNumPagesFloat = 0f
    private var mCurrentScroll = 0
    private var mTotalScroll = 0
    private val mLinePaint: Paint
    private val mLineHeight: Int

    private val mHideLineRunnable = Runnable { animateLineToAlpha(0) }

    init {
        val res = context.resources
        mLinePaint = Paint()
        mLinePaint.alpha = 0

        mLauncher = Launcher.getLauncher(context)
        mLineHeight = res.getDimensionPixelSize(R.dimen.dynamic_grid_page_indicator_line_height)

        val darkText = WallpaperColorInfo.getInstance(context).supportsDarkText()
        mActiveAlpha = if (darkText) BLACK_ALPHA else WHITE_ALPHA
        mLinePaint.color = if (darkText) Color.BLACK else Color.WHITE
    }

    override fun onDraw(canvas: Canvas) {
        if (mTotalScroll == 0 || mNumPagesFloat == 0f) {
            return
        }

        // Compute and draw line rect.
        val progress = Utilities.boundToRange(mCurrentScroll.toFloat() / mTotalScroll, 0f, 1f)
        val availableWidth = width
        val lineWidth = (availableWidth / mNumPagesFloat).toInt()
        val lineLeft = (progress * (availableWidth - lineWidth)).toInt()
        val lineRight = lineLeft + lineWidth

        canvas.drawRoundRect(lineLeft.toFloat(), (height / 2 - mLineHeight / 2).toFloat(),
            lineRight.toFloat(), (height / 2 + mLineHeight / 2).toFloat(),
            mLineHeight.toFloat(), mLineHeight.toFloat(), mLinePaint)
    }

    override fun setScroll(currentScroll: Int, totalScroll: Int) {
        if (alpha == 0f) {
            return
        }
        // Only show the line when the pages actually move (or while dragging an item), not when
        // the home screen is merely re-laid out after an update; that made it flash briefly.
        if (currentScroll != mCurrentScroll || !mShouldAutoHide) {
            animateLineToAlpha(mActiveAlpha)
        }

        mCurrentScroll = currentScroll
        if (mTotalScroll == 0) {
            mTotalScroll = totalScroll
        } else if (mTotalScroll != totalScroll) {
            animateToTotalScroll(totalScroll)
        } else {
            invalidate()
        }

        if (mShouldAutoHide) {
            hideAfterDelay()
        }
    }

    private fun hideAfterDelay() {
        mDelayedLineFadeHandler.removeCallbacksAndMessages(null)
        mDelayedLineFadeHandler.postDelayed(mHideLineRunnable, LINE_FADE_DELAY.toLong())
    }

    override fun setActiveMarker(activePage: Int) {}

    override fun setMarkersCount(numMarkers: Int) {
        if (numMarkers.toFloat().compareTo(mNumPagesFloat) != 0) {
            setupAndRunAnimation(ObjectAnimator.ofFloat(this, NUM_PAGES, numMarkers.toFloat()),
                NUM_PAGES_ANIMATOR_INDEX)
        } else {
            mAnimators[NUM_PAGES_ANIMATOR_INDEX]?.let {
                it.cancel()
                mAnimators[NUM_PAGES_ANIMATOR_INDEX] = null
            }
        }
    }

    fun setShouldAutoHide(shouldAutoHide: Boolean) {
        mShouldAutoHide = shouldAutoHide
        if (shouldAutoHide && mLinePaint.alpha > 0) {
            hideAfterDelay()
        } else if (!shouldAutoHide) {
            mDelayedLineFadeHandler.removeCallbacksAndMessages(null)
        }
    }

    private fun animateLineToAlpha(alpha: Int) {
        if (alpha == mToAlpha) {
            // Ignore the new animation if it is going to the same alpha as the current animation.
            return
        }
        mToAlpha = alpha
        setupAndRunAnimation(ObjectAnimator.ofInt(this, PAINT_ALPHA, alpha),
            LINE_ALPHA_ANIMATOR_INDEX)
    }

    private fun animateToTotalScroll(totalScroll: Int) {
        setupAndRunAnimation(ObjectAnimator.ofInt(this, TOTAL_SCROLL, totalScroll),
            TOTAL_SCROLL_ANIMATOR_INDEX)
    }

    /**
     * Starts the given animator and stores it in the provided index in [mAnimators] until
     * the animation ends.
     *
     * If an animator is already at the index (i.e. it is already playing), it is canceled and
     * replaced with the new animator.
     */
    private fun setupAndRunAnimation(animator: ValueAnimator, animatorIndex: Int) {
        mAnimators[animatorIndex]?.cancel()
        mAnimators[animatorIndex] = animator
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                mAnimators[animatorIndex] = null
            }
        })
        animator.duration = LINE_ANIMATE_DURATION.toLong()
        animator.start()
    }

    /**
     * Pauses all currently running animations.
     */
    fun pauseAnimations() {
        for (i in 0 until ANIMATOR_COUNT) {
            mAnimators[i]?.pause()
        }
    }

    /**
     * Force-ends all currently running or paused animations.
     */
    fun skipAnimationsToEnd() {
        for (i in 0 until ANIMATOR_COUNT) {
            mAnimators[i]?.end()
        }
    }

    override fun setInsets(insets: Rect) {
        val grid = mLauncher.deviceProfile
        val lp = layoutParams as FrameLayout.LayoutParams

        if (grid.isVerticalBarLayout) {
            val padding = grid.workspacePadding
            lp.leftMargin = padding.left + grid.workspaceCellPaddingXPx
            lp.rightMargin = padding.right + grid.workspaceCellPaddingXPx
            lp.bottomMargin = padding.bottom
        } else {
            lp.rightMargin = 0
            lp.leftMargin = 0
            lp.gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
            lp.bottomMargin = grid.hotseatBarSizePx + insets.bottom
        }
        layoutParams = lp
    }

    companion object {
        private val LINE_ANIMATE_DURATION = ViewConfiguration.getScrollBarFadeDuration()
        private val LINE_FADE_DELAY = ViewConfiguration.getScrollDefaultDelay()
        const val WHITE_ALPHA = (0.70f * 255).toInt()
        const val BLACK_ALPHA = (0.65f * 255).toInt()

        private const val LINE_ALPHA_ANIMATOR_INDEX = 0
        private const val NUM_PAGES_ANIMATOR_INDEX = 1
        private const val TOTAL_SCROLL_ANIMATOR_INDEX = 2
        private const val ANIMATOR_COUNT = 3

        private val PAINT_ALPHA: Property<WorkspacePageIndicator, Int> =
            object : Property<WorkspacePageIndicator, Int>(Int::class.javaObjectType, "paint_alpha") {
                override fun get(obj: WorkspacePageIndicator): Int = obj.mLinePaint.alpha

                override fun set(obj: WorkspacePageIndicator, alpha: Int) {
                    obj.mLinePaint.alpha = alpha
                    obj.invalidate()
                }
            }

        private val NUM_PAGES: Property<WorkspacePageIndicator, Float> =
            object : Property<WorkspacePageIndicator, Float>(Float::class.javaObjectType, "num_pages") {
                override fun get(obj: WorkspacePageIndicator): Float = obj.mNumPagesFloat

                override fun set(obj: WorkspacePageIndicator, numPages: Float) {
                    obj.mNumPagesFloat = numPages
                    obj.invalidate()
                }
            }

        private val TOTAL_SCROLL: Property<WorkspacePageIndicator, Int> =
            object : Property<WorkspacePageIndicator, Int>(Int::class.javaObjectType, "total_scroll") {
                override fun get(obj: WorkspacePageIndicator): Int = obj.mTotalScroll

                override fun set(obj: WorkspacePageIndicator, totalScroll: Int) {
                    obj.mTotalScroll = totalScroll
                    obj.invalidate()
                }
            }
    }
}
