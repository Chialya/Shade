package com.android.launcher3

import android.view.MotionEvent
import android.view.View
import com.android.launcher3.StylusEventHelper.StylusButtonListener

/**
 * Simple listener that performs a long click on the view after a stylus button press.
 */
open class SimpleOnStylusPressListener(private val mView: View) : StylusButtonListener {

    override fun onPressed(event: MotionEvent): Boolean {
        return mView.isLongClickable && mView.performLongClick()
    }

    override fun onReleased(event: MotionEvent): Boolean {
        return false
    }
}
