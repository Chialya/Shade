package amirz.unread.media

import android.os.Handler
import android.os.Looper
import android.view.View

internal class MultiClickListener(private val mDelay: Int) : Runnable {
    private val mHandler = Handler(Looper.getMainLooper())
    private var mListeners: Array<out OnClickListener> = emptyArray()
    private var mNewListeners: Array<out OnClickListener> = mListeners
    private var mUnprocessedTaps = 0
    private var mView: View? = null

    fun setListeners(vararg listeners: OnClickListener) {
        mNewListeners = listeners
        // Defer update if there are unprocessed taps.
        if (mUnprocessedTaps == 0) {
            mListeners = listeners
        }
    }

    fun onClick(v: View) {
        if (mListeners.isNotEmpty()) {
            mView = v

            // Intermediate click callback.
            mListeners[mUnprocessedTaps++].onClick(v, false)

            // Final click callback.
            mHandler.removeCallbacks(this)
            if (mUnprocessedTaps == mListeners.size) {
                run()
            } else {
                mHandler.postDelayed(this, mDelay.toLong())
            }
        }
    }

    override fun run() {
        // Unprocessed tap count cannot become higher than the listeners count.
        mListeners[mUnprocessedTaps - 1].onClick(mView!!, true)
        mUnprocessedTaps = 0

        // Update the listeners after the taps have been processed.
        mListeners = mNewListeners
    }

    fun interface OnClickListener {
        fun onClick(v: View, finalClick: Boolean)
    }
}
