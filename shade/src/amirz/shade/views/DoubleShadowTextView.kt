package amirz.shade.views

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.widget.TextClock
import android.widget.TextView
import androidx.appcompat.widget.AppCompatTextView
import com.android.launcher3.R
import com.android.launcher3.views.DoubleShadowBubbleTextView
import kotlin.math.max

open class DoubleShadowTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatTextView(context, attrs, defStyleAttr) {
    @JvmField
    val mPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var mDate: AutoUpdateTextClock? = null
    @JvmField
    var mShadowInfo = DoubleShadowBubbleTextView.ShadowInfo(context, attrs, defStyleAttr)
    private var mForwardEvents: TextView? = null

    init {
        initDefaultShadowLayer()

        // Might replace this with an attribute later.
        if (contentDescription != null && context.getString(R.string.date_content_description) ==
                contentDescription.toString()) {
            mDate = AutoUpdateTextClock(this, null)
        }
    }

    private fun initDefaultShadowLayer() {
        setShadowLayer(max(mShadowInfo.keyShadowBlur + mShadowInfo.keyShadowOffset,
            mShadowInfo.ambientShadowBlur), 0f, 0f, mShadowInfo.keyShadowColor)
    }

    public override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mDate?.registerReceiver()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mDate?.unregisterReceiver()
    }

    // Used by AutoUpdateTextClock.
    fun updateText(text: CharSequence?) {
        setText(text)
        contentDescription = text
    }

    public override fun onDraw(canvas: Canvas) {
        if (mShadowInfo.skipDoubleShadow(this)) {
            super.onDraw(canvas)
            return
        }

        paint.setShadowLayer(mShadowInfo.ambientShadowBlur, 0f, 0f,
            mShadowInfo.ambientShadowColor)
        super.onDraw(canvas)
        paint.setShadowLayer(mShadowInfo.keyShadowBlur, 0f, mShadowInfo.keyShadowOffset,
            mShadowInfo.keyShadowColor)
        super.onDraw(canvas)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val forward = mForwardEvents
        if (forward != null) {
            val onTouchConsumed = forward.onTouchEvent(event)
            if (!onTouchConsumed) {
                return false
            }
        }
        return super.onTouchEvent(event)
    }

    fun cloneTextView(tv: TextView): DoubleShadowTextView {
        val dstv = DoubleShadowTextView(context)
        if (tv is TextClock) {
            dstv.mDate = AutoUpdateTextClock(dstv, tv.format24Hour)
        } else {
            dstv.text = tv.text
        }

        dstv.mShadowInfo = mShadowInfo
        dstv.initDefaultShadowLayer()
        dstv.mForwardEvents = tv
        dstv.setOnClickListener { tv.performClick() }
        dstv.setTextSize(TypedValue.COMPLEX_UNIT_PX, tv.textSize)

        val minPadding = context.resources.getDimensionPixelSize(R.dimen.text_vertical_padding)
        dstv.setPadding(tv.paddingLeft, max(tv.paddingTop, minPadding),
            tv.paddingRight, max(tv.paddingBottom, minPadding))
        dstv.letterSpacing = letterSpacing
        dstv.setTextColor(textColors)
        dstv.maxLines = maxLines
        dstv.ellipsize = ellipsize
        dstv.typeface = typeface
        dstv.setHorizontallyScrolling(true)
        return dstv
    }
}
