package amirz.shade.search

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import com.android.launcher3.BaseRecyclerView
import com.android.launcher3.LauncherAppState
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.icons.ShadowGenerator

open class AllAppsSearchBackground @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr), View.OnClickListener {
    private var mShadowBitmap: Bitmap? = null
    private var mBaseBitmap: Bitmap? = null
    private val mPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mDestRect = RectF()
    private val mSrcRect = Rect()
    private lateinit var mEditText: EditText

    private var mRadius = Float.NaN

    // ToDo: Set during runtime.
    private var mColor = 0
    private var mShadowAlpha = 0

    private val mOnScrollListener = object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            setShadowAlpha((recyclerView as BaseRecyclerView).getCurrentScrollY())
        }
    }

    init {
        setOnClickListener(this)
    }

    override fun onClick(v: View) {
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        super.onTouchEvent(ev)
        return mEditText.onTouchEvent(ev)
    }

    public override fun onFinishInflate() {
        super.onFinishInflate()
        mEditText = findViewById(R.id.fallback_search_view_text)
    }

    override fun draw(canvas: Canvas) {
        if (mShadowAlpha > 0) {
            val shadow = mShadowBitmap ?: createBitmap(
                resources.getDimension(R.dimen.hotseat_qsb_scroll_shadow_blur_radius),
                resources.getDimension(R.dimen.hotseat_qsb_scroll_key_shadow_offset), 0)
                .also { mShadowBitmap = it }
            mPaint.alpha = mShadowAlpha
            drawOnCanvas(shadow, canvas)
            mPaint.alpha = 255
        }
        val base = mBaseBitmap ?: run {
            val iconBitmapSize = LauncherAppState.getIDP(context).iconBitmapSize
            createBitmap(iconBitmapSize / 96f, iconBitmapSize / 48f, mColor)
        }.also { mBaseBitmap = it }
        drawOnCanvas(base, canvas)
        super.draw(canvas)
    }

    protected fun drawOnCanvas(bitmap: Bitmap, canvas: Canvas) {
        val layoutHeight = height - paddingTop - paddingBottom
        val layoutWidth = layoutHeight + 20
        val bmWidth = bitmap.width
        val bmHeight = bitmap.height
        mSrcRect.top = 0
        mSrcRect.bottom = bmHeight
        mDestRect.top = paddingTop - (bmHeight - layoutHeight) / 2f
        mDestRect.bottom = bmHeight + mDestRect.top

        val horizontalMargin = (bmWidth - layoutWidth) / 2f
        val bmMidX = bmWidth / 2

        // Left part.
        val leftStart = paddingLeft - horizontalMargin
        drawWithDimensions(bitmap, canvas, 0, bmMidX + 1, leftStart, leftStart + bmMidX + 1)

        // Right part.
        val rightEnd = width - paddingRight + horizontalMargin
        drawWithDimensions(bitmap, canvas, bmMidX - 1, bmWidth, rightEnd - bmMidX - 1, rightEnd)

        // Middle part.
        drawWithDimensions(bitmap, canvas, bmMidX - 5, bmMidX + 5, leftStart + bmMidX, rightEnd - bmMidX)
    }

    private fun drawWithDimensions(
        bitmap: Bitmap,
        canvas: Canvas,
        srcLeft: Int,
        srcRight: Int,
        destLeft: Float,
        destRight: Float
    ) {
        mSrcRect.left = srcLeft
        mSrcRect.right = srcRight
        mDestRect.left = destLeft
        mDestRect.right = destRight
        canvas.drawBitmap(bitmap, mSrcRect, mDestRect, mPaint)
    }

    private fun createBitmap(shadowBlur: Float, keyShadowDistance: Float, color: Int): Bitmap {
        val height = height - paddingTop - paddingBottom
        val width = height + 20
        val builder = ShadowGenerator.Builder(color)
        builder.shadowBlur = shadowBlur
        builder.keyShadowDistance = keyShadowDistance
        builder.keyShadowAlpha = builder.ambientShadowAlpha
        val pill = builder.createPill(width, height, if (mRadius.isNaN()) height / 2f else mRadius)
        if (Color.alpha(color) < 0xFF) {
            val canvas = Canvas(pill)
            val paint = Paint()
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            canvas.drawRoundRect(builder.bounds, height / 2f, height / 2f, paint)
            paint.xfermode = null
            paint.color = color
            canvas.drawRoundRect(builder.bounds, height / 2f, height / 2f, paint)
            canvas.setBitmap(null)
        }
        return pill.copy(Bitmap.Config.HARDWARE, false)
    }

    fun setColor(color: Int) {
        if (mColor != color) {
            mColor = color
            mBaseBitmap = null
            invalidate()
        }
    }

    fun setRadius(radius: Float) {
        if (mRadius != radius) {
            mRadius = radius
            mShadowBitmap = null
            mBaseBitmap = null
            invalidate()
        }
    }

    fun getElevationController(): RecyclerView.OnScrollListener = mOnScrollListener

    fun setShadowAlpha(newAlpha: Int) {
        val normalizedAlpha = Utilities.boundToRange(newAlpha, 0, 255)
        if (mShadowAlpha != normalizedAlpha) {
            mShadowAlpha = normalizedAlpha
            invalidate()
        }
    }
}
