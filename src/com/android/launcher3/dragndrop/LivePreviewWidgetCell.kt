package com.android.launcher3.dragndrop

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.RemoteViews
import com.android.launcher3.BaseActivity
import com.android.launcher3.LauncherAppWidgetProviderInfo
import com.android.launcher3.widget.WidgetCell

/**
 * Extension of [WidgetCell] which supports generating previews from [RemoteViews]
 */
class LivePreviewWidgetCell @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : WidgetCell(context, attrs, defStyle) {

    private var mPreview: RemoteViews? = null

    fun setPreview(view: RemoteViews?) {
        mPreview = view
    }

    override fun ensurePreview() {
        val previewViews = mPreview
        if (previewViews != null && mActiveRequest == null) {
            val preview = generateFromRemoteViews(
                mActivity, previewViews, mItem.widgetInfo!!, mPresetPreviewSize, IntArray(1))
            if (preview != null) {
                applyPreview(preview)
                return
            }
        }
        super.ensurePreview()
    }

    companion object {
        /**
         * Generates a bitmap by inflating {@param views}.
         * @see com.android.launcher3.WidgetPreviewLoader.generateWidgetPreview
         *
         * TODO: Consider moving this to the background thread.
         */
        @JvmStatic
        fun generateFromRemoteViews(activity: BaseActivity, views: RemoteViews,
                info: LauncherAppWidgetProviderInfo, previewSize: Int,
                preScaledWidthOut: IntArray): Bitmap? {

            val dp = activity.deviceProfile
            var viewWidth = dp.cellWidthPx * info.spanX
            var viewHeight = dp.cellHeightPx * info.spanY

            val v: View
            try {
                v = views.apply(activity, FrameLayout(activity))
                v.measure(MeasureSpec.makeMeasureSpec(viewWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(viewHeight, MeasureSpec.EXACTLY))

                viewWidth = v.measuredWidth
                viewHeight = v.measuredHeight
                v.layout(0, 0, viewWidth, viewHeight)
            } catch (e: Exception) {
                return null
            }

            preScaledWidthOut[0] = viewWidth
            val bitmapWidth: Int
            val bitmapHeight: Int
            val scale: Float
            if (viewWidth > previewSize) {
                scale = previewSize.toFloat() / viewWidth
                bitmapWidth = previewSize
                bitmapHeight = (viewHeight * scale).toInt()
            } else {
                scale = 1f
                bitmapWidth = viewWidth
                bitmapHeight = viewHeight
            }

            val preview = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
            val c = Canvas(preview)
            c.scale(scale, scale)
            v.draw(c)
            c.setBitmap(null)
            return preview
        }
    }
}
