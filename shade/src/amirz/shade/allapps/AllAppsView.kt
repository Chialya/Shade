package amirz.shade.allapps

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.EdgeEffect
import androidx.recyclerview.widget.RecyclerView
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.allapps.AllAppsContainerView
import amirz.shade.search.AllAppsSearchBackground
import amirz.shade.search.EditText
import amirz.shade.util.AppReloader

class AllAppsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AllAppsContainerView(context, attrs, defStyleAttr) {
    private val mController = AllAppsSpring(this)
    private val mHandler = Handler(Looper.getMainLooper())
    private var mQueuedOpenHiddenApps = false

    private val mOpenHiddenApps = Runnable {
        val v = findViewById<EditText>(R.id.fallback_search_view_text)
        if (TextUtils.isEmpty(v.text) && AppReloader.get(context).hiddenApps().isNotEmpty()) {
            dispatchTouchEvent(MotionEvent.obtain(SystemClock.uptimeMillis(),
                SystemClock.uptimeMillis(),
                MotionEvent.ACTION_UP,
                0f, 0f, 0))
            v.setText(R.string.search_hidden)
            requestFocus()
        }
    }

    public override fun setDampedScrollShift(shift: Float) {
        checkShouldOpenHiddenApps(shift)

        var maxShift = searchView.height * 0.5f
        val oldShift = Utilities.boundToRange(shift, -maxShift, maxShift)
        if (shift < 0f) {
            maxShift *= -1f
        }
        val fact = shift / maxShift
        val newShift = fact / (fact + 1f) * maxShift
        super.setDampedScrollShift(0.3f * oldShift + 0.7f * newShift)
    }

    private fun checkShouldOpenHiddenApps(scrollShift: Float) {
        val shift = -scrollShift
        val threshold = searchView.height * OPEN_HIDDEN_APPS_THRES
        if (mQueuedOpenHiddenApps) {
            if (shift < threshold) {
                mHandler.removeCallbacks(mOpenHiddenApps)
                mQueuedOpenHiddenApps = false
            }
        } else {
            if (shift >= threshold) {
                mHandler.postDelayed(mOpenHiddenApps, OPEN_HIDDEN_APPS_MS)
                mQueuedOpenHiddenApps = true
            }
        }
    }

    override fun createEdgeEffectFactory(): RecyclerView.EdgeEffectFactory =
        object : RecyclerView.EdgeEffectFactory() {
            override fun createEdgeEffect(view: RecyclerView, direction: Int): EdgeEffect =
                when (direction) {
                    RecyclerView.EdgeEffectFactory.DIRECTION_TOP -> mController.createSide(+1f)
                    RecyclerView.EdgeEffectFactory.DIRECTION_BOTTOM -> mController.createSide(-1f)
                    else -> super.createEdgeEffect(view, direction)
                }
        }

    override fun setupHeader() {
        super.setupHeader()
        floatingHeaderView.reset(false)
        val bg = findViewById<AllAppsSearchBackground>(R.id.fallback_search_view)
        bg.setShadowAlpha(0)
        addElevationController(bg.getElevationController())
    }

    companion object {
        private const val OPEN_HIDDEN_APPS_THRES = 0.5f
        private const val OPEN_HIDDEN_APPS_MS = 400L
    }
}
