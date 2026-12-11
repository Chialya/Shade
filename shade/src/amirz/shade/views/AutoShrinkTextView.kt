package amirz.shade.views

import android.content.Context
import android.text.TextPaint
import android.util.AttributeSet
import android.util.TypedValue
import android.widget.LinearLayout
import kotlin.math.max
import kotlin.math.min

class AutoShrinkTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : DoubleShadowTextView(context, attrs, defStyleAttr) {
    private val mPaintCopy = TextPaint()
    private var mTextSize = Float.NaN

    override fun onTextChanged(text: CharSequence?, start: Int, lengthBefore: Int, lengthAfter: Int) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter)
        if (width > 0) {
            resizeText()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (width > 0) {
            resizeText()
        }
    }

    private fun resizeText() {
        val textSize = textSize
        if (mTextSize.isNaN()) {
            mTextSize = textSize
            mPaintCopy.set(paint)
        }
        val w = (parent as LinearLayout).width - totalPaddingLeft - totalPaddingRight
        val ratio = min(1f, w * 0.96f / mPaintCopy.measureText(text.toString()))
        val newTextSize = mTextSize * max(MIN_SHRINK, ratio)
        if (newTextSize != textSize) {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, newTextSize)
        }
    }

    companion object {
        private const val MIN_SHRINK = 0.8f
    }
}
