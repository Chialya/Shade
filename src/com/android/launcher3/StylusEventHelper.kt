package com.android.launcher3

import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration

/**
 * Helper for identifying when a stylus touches a view while the primary stylus button is pressed.
 * This can occur in [MotionEvent.ACTION_DOWN] or [MotionEvent.ACTION_MOVE].
 *
 * Constructs a helper for listening to stylus button presses and releases. Ensure that
 * [onMotionEvent] is called on the helper to correctly identify stylus events.
 *
 * @param mListener The listener to call for stylus events.
 * @param mView Optional view associated with the touch events.
 */
open class StylusEventHelper(
    private val mListener: StylusButtonListener,
    private val mView: View?
) {

    /**
     * Implement this interface to receive callbacks for a stylus button press and release.
     */
    interface StylusButtonListener {
        /**
         * Called when the stylus button is pressed.
         *
         * @param event The MotionEvent that the button press occurred for.
         * @return Whether the event was handled.
         */
        fun onPressed(event: MotionEvent): Boolean

        /**
         * Called when the stylus button is released after a button press. This is also called if
         * the event is canceled or the stylus is lifted off the screen.
         *
         * @param event The MotionEvent the button release occurred for.
         * @return Whether the event was handled.
         */
        fun onReleased(event: MotionEvent): Boolean
    }

    private var mIsButtonPressed = false

    @Suppress("DEPRECATION")
    private val mSlop: Float = if (mView != null) {
        ViewConfiguration.get(mView.context).scaledTouchSlop.toFloat()
    } else {
        ViewConfiguration.getTouchSlop().toFloat()
    }

    fun onMotionEvent(event: MotionEvent): Boolean {
        val stylusButtonPressed = isStylusButtonPressed(event)
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                mIsButtonPressed = stylusButtonPressed
                if (mIsButtonPressed) {
                    return mListener.onPressed(event)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (!Utilities.pointInView(mView!!, event.x, event.y, mSlop)) {
                    return false
                }
                if (!mIsButtonPressed && stylusButtonPressed) {
                    mIsButtonPressed = true
                    return mListener.onPressed(event)
                } else if (mIsButtonPressed && !stylusButtonPressed) {
                    mIsButtonPressed = false
                    return mListener.onReleased(event)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (mIsButtonPressed) {
                    mIsButtonPressed = false
                    return mListener.onReleased(event)
                }
            }
        }
        return false
    }

    /**
     * Whether a stylus button press is occurring.
     */
    fun inStylusButtonPressed(): Boolean {
        return mIsButtonPressed
    }

    companion object {
        /**
         * Identifies if the provided [MotionEvent] is a stylus with the primary stylus button
         * pressed.
         *
         * @param event The event to check.
         * @return Whether a stylus button press occurred.
         */
        private fun isStylusButtonPressed(event: MotionEvent): Boolean {
            return event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS &&
                    ((event.buttonState and MotionEvent.BUTTON_SECONDARY)
                            == MotionEvent.BUTTON_SECONDARY)
        }
    }
}
