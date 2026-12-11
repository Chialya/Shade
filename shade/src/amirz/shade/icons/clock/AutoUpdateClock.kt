package amirz.shade.icons.clock

import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import com.android.launcher3.FastBitmapDrawable
import com.android.launcher3.ItemInfoWithIcon
import java.util.TimeZone

internal class AutoUpdateClock(
    info: ItemInfoWithIcon,
    private var mLayers: ClockLayers?
) : FastBitmapDrawable(info), Runnable {

    private fun rescheduleUpdate() {
        val millisInSecond = 1000L
        unscheduleSelf(this)
        val uptimeMillis = SystemClock.uptimeMillis()
        scheduleSelf(this, uptimeMillis - uptimeMillis % millisInSecond + millisInSecond)
    }

    // Used only by Google Clock
    fun updateLayers(layers: ClockLayers?) {
        mLayers = layers
        layers?.mDrawable?.bounds = bounds
        invalidateSelf()
    }

    fun setTimeZone(timeZone: TimeZone) {
        val layers = mLayers ?: return
        layers.setTimeZone(timeZone)
        invalidateSelf()
    }

    public override fun drawInternal(canvas: Canvas, rect: Rect) {
        val layers = mLayers
        if (layers == null) {
            super.drawInternal(canvas, rect)
        } else {
            canvas.drawBitmap(layers.bitmap!!, null, rect, mPaint)
            layers.updateAngles()
            canvas.scale(layers.scale, layers.scale,
                rect.exactCenterX() + layers.offset,
                rect.exactCenterY() + layers.offset)
            canvas.clipPath(layers.mDrawable!!.iconMask)
            layers.mDrawable!!.foreground.draw(canvas)
            rescheduleUpdate()
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        mLayers?.mDrawable?.bounds = bounds
    }

    override fun run() {
        if (mLayers!!.updateAngles()) {
            invalidateSelf()
        } else {
            rescheduleUpdate()
        }
    }
}
