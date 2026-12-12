
package com.android.launcher3.util

import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.IBinder
import android.os.Message
import android.os.SystemClock
import android.util.Log
import android.view.animation.Interpolator
import com.android.launcher3.Utilities
import com.android.launcher3.Workspace
import com.android.launcher3.anim.Interpolators
import com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR
import kotlin.math.max

/**
 * Utility class to handle wallpaper scrolling along with workspace.
 */
open class WallpaperOffsetInterpolator(private val mWorkspace: Workspace) : BroadcastReceiver() {

    private val mIsRtl: Boolean = Utilities.isRtl(mWorkspace.resources)
    private val mHandler: Handler = OffsetHandler(mWorkspace.context)

    private var mRegistered = false
    private var mWindowToken: IBinder? = null
    private var mWallpaperIsLiveWallpaper = false

    private var mLockedToDefaultPage = false
    private var mNumScreens = 0

    /**
     * Locks the wallpaper offset to the offset in the default state of Launcher.
     */
    fun setLockToDefaultPage(lockToDefaultPage: Boolean) {
        mLockedToDefaultPage = lockToDefaultPage
    }

    fun isLockedToDefaultPage(): Boolean = mLockedToDefaultPage

    /**
     * Computes the wallpaper offset as an int ratio (out[0] / out[1])
     *
     * TODO: do different behavior if it's  a live wallpaper?
     */
    private fun wallpaperOffsetForScroll(scroll: Int, numScrollingPages: Int, out: kotlin.IntArray) {
        out[1] = 1

        // To match the default wallpaper behavior in the system, we default to either the left
        // or right edge on initialization
        if (mLockedToDefaultPage || numScrollingPages <= 1) {
            out[0] = if (mIsRtl) 1 else 0
            return
        }

        // Distribute the wallpaper parallax over a minimum of MIN_PARALLAX_PAGE_SPAN workspace
        // screens, not including the custom screen, and empty screens (if > MIN_PARALLAX_PAGE_SPAN)
        val numPagesForWallpaperParallax = if (mWallpaperIsLiveWallpaper) numScrollingPages
        else max(MIN_PARALLAX_PAGE_SPAN, numScrollingPages)

        // Offset by the custom screen
        val leftPageIndex: Int
        val rightPageIndex: Int
        if (mIsRtl) {
            rightPageIndex = 0
            leftPageIndex = rightPageIndex + numScrollingPages - 1
        } else {
            leftPageIndex = 0
            rightPageIndex = leftPageIndex + numScrollingPages - 1
        }

        // Calculate the scroll range
        val leftPageScrollX = mWorkspace.getScrollForPage(leftPageIndex)
        val rightPageScrollX = mWorkspace.getScrollForPage(rightPageIndex)
        val scrollRange = rightPageScrollX - leftPageScrollX
        if (scrollRange <= 0) {
            out[0] = 0
            return
        }

        // Sometimes the left parameter of the pages is animated during a layout transition;
        // this parameter offsets it to keep the wallpaper from animating as well
        var adjustedScroll = scroll - leftPageScrollX -
                mWorkspace.getLayoutTransitionOffsetForPage(0)
        adjustedScroll = Utilities.boundToRange(adjustedScroll, 0, scrollRange)
        out[1] = (numPagesForWallpaperParallax - 1) * scrollRange

        // The offset is now distributed 0..1 between the left and right pages that we care about,
        // so we just map that between the pages that we are using for parallax
        var rtlOffset = 0
        if (mIsRtl) {
            // In RTL, the pages are right aligned, so adjust the offset from the end
            rtlOffset = out[1] - (numScrollingPages - 1) * scrollRange
        }
        out[0] = rtlOffset + adjustedScroll * (numScrollingPages - 1)
    }

    fun wallpaperOffsetForScroll(scroll: Int): Float {
        wallpaperOffsetForScroll(scroll, getNumScreensExcludingEmpty(), sTempInt)
        return sTempInt[0].toFloat() / sTempInt[1]
    }

    private fun getNumScreensExcludingEmpty(): Int {
        val numScrollingPages = mWorkspace.childCount
        return if (numScrollingPages >= MIN_PARALLAX_PAGE_SPAN && mWorkspace.hasExtraEmptyScreen()) {
            numScrollingPages - 1
        } else {
            numScrollingPages
        }
    }

    fun syncWithScroll() {
        val numScreens = getNumScreensExcludingEmpty()
        wallpaperOffsetForScroll(mWorkspace.scrollX, numScreens, sTempInt)
        val msg = Message.obtain(mHandler, MSG_UPDATE_OFFSET, sTempInt[0], sTempInt[1],
            mWindowToken)
        if (numScreens != mNumScreens) {
            if (mNumScreens > 0) {
                // Don't animate if we're going from 0 screens
                msg.what = MSG_START_ANIMATION
            }
            mNumScreens = numScreens
            updateOffset()
        }
        msg.sendToTarget()
    }

    private fun updateOffset() {
        val numPagesForWallpaperParallax = if (mWallpaperIsLiveWallpaper) {
            mNumScreens
        } else {
            max(MIN_PARALLAX_PAGE_SPAN, mNumScreens)
        }
        Message.obtain(mHandler, MSG_SET_NUM_PARALLAX, numPagesForWallpaperParallax, 0,
            mWindowToken).sendToTarget()
    }

    fun jumpToFinal() {
        Message.obtain(mHandler, MSG_JUMP_TO_FINAL, mWindowToken).sendToTarget()
    }

    fun setWindowToken(token: IBinder?) {
        mWindowToken = token
        if (mWindowToken == null && mRegistered) {
            mWorkspace.context.unregisterReceiver(this)
            mRegistered = false
        } else if (mWindowToken != null && !mRegistered) {
            mWorkspace.context
                .registerReceiver(this, IntentFilter(Intent.ACTION_WALLPAPER_CHANGED))
            onReceive(mWorkspace.context, null)
            mRegistered = true
        }
    }

    override fun onReceive(context: Context, intent: Intent?) {
        mWallpaperIsLiveWallpaper =
            WallpaperManager.getInstance(mWorkspace.context).wallpaperInfo != null
        updateOffset()
    }

    private class OffsetHandler(context: Context) : Handler(UI_HELPER_EXECUTOR.looper) {

        private val mInterpolator: Interpolator = Interpolators.DEACCEL_1_5
        private val mWM: WallpaperManager = WallpaperManager.getInstance(context)

        private var mCurrentOffset = 0.5f // to force an initial update
        private var mAnimating = false
        private var mAnimationStartTime: Long = 0
        private var mAnimationStartOffset = 0f

        private var mFinalOffset = 0f
        private var mOffsetX = 0f

        override fun handleMessage(msg: Message) {
            val token = msg.obj as IBinder? ?: return

            when (msg.what) {
                MSG_START_ANIMATION, MSG_UPDATE_OFFSET, MSG_APPLY_OFFSET -> {
                    if (msg.what == MSG_START_ANIMATION) {
                        mAnimating = true
                        mAnimationStartOffset = mCurrentOffset
                        mAnimationStartTime = msg.`when`
                    }
                    if (msg.what != MSG_APPLY_OFFSET) {
                        // Follow through
                        mFinalOffset = msg.arg1.toFloat() / msg.arg2
                    }
                    // Follow through
                    val oldOffset = mCurrentOffset
                    if (mAnimating) {
                        val durationSinceAnimation =
                            SystemClock.uptimeMillis() - mAnimationStartTime
                        val t0 = durationSinceAnimation / ANIMATION_DURATION.toFloat()
                        val t1 = mInterpolator.getInterpolation(t0)
                        mCurrentOffset = mAnimationStartOffset +
                                (mFinalOffset - mAnimationStartOffset) * t1
                        mAnimating = durationSinceAnimation < ANIMATION_DURATION
                    } else {
                        mCurrentOffset = mFinalOffset
                    }

                    if (mCurrentOffset.compareTo(oldOffset) != 0) {
                        setOffsetSafely(token)
                        // Force the wallpaper offset steps to be set again, because another app
                        // might have changed them
                        mWM.setWallpaperOffsetSteps(mOffsetX, 1.0f)
                    }
                    if (mAnimating) {
                        // If we are animating, keep updating the offset
                        Message.obtain(this, MSG_APPLY_OFFSET, token).sendToTarget()
                    }
                }
                MSG_SET_NUM_PARALLAX -> {
                    // Set wallpaper offset steps (1 / (number of screens - 1))
                    mOffsetX = 1.0f / (msg.arg1 - 1)
                    mWM.setWallpaperOffsetSteps(mOffsetX, 1.0f)
                }
                MSG_JUMP_TO_FINAL -> {
                    if (mCurrentOffset.compareTo(mFinalOffset) != 0) {
                        mCurrentOffset = mFinalOffset
                        setOffsetSafely(token)
                    }
                    mAnimating = false
                }
            }
        }

        private fun setOffsetSafely(token: IBinder) {
            try {
                mWM.setWallpaperOffsets(token, mCurrentOffset, 0.5f)
            } catch (e: IllegalArgumentException) {
                Log.e(TAG, "Error updating wallpaper offset: $e")
            }
        }
    }

    private companion object {
        val sTempInt = kotlin.IntArray(2)

        const val TAG = "WPOffsetInterpolator"
        const val ANIMATION_DURATION = 250

        // Don't use all the wallpaper for parallax until you have at least this many pages
        const val MIN_PARALLAX_PAGE_SPAN = 4

        const val MSG_START_ANIMATION = 1
        const val MSG_UPDATE_OFFSET = 2
        const val MSG_APPLY_OFFSET = 3
        const val MSG_SET_NUM_PARALLAX = 4
        const val MSG_JUMP_TO_FINAL = 5
    }
}
