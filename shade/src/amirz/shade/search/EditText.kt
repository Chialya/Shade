package amirz.shade.search

import android.content.Context
import android.graphics.Rect
import android.text.TextUtils
import android.util.AttributeSet
import android.view.View
import com.android.launcher3.ExtendedEditText
import com.android.launcher3.util.UiThreadHelper

class EditText : ExtendedEditText {
    private var mHint: CharSequence? = null

    // ctor chaining breaks the touch handling
    constructor(context: Context) : super(context)

    // ctor chaining breaks the touch handling
    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)

    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) :
            super(context, attrs, defStyleAttr)

    fun setSpannedHint(hint: CharSequence?) {
        mHint = hint
        setHint(hint)
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        hint = if (gainFocus) null else mHint
    }

    override fun reset() {
        if (!TextUtils.isEmpty(text)) {
            setText("")
        }
        if (isFocused) {
            focusSearch(View.FOCUS_DOWN)?.requestFocus()
        }
    }

    override fun hideKeyboard() {
        UiThreadHelper.hideKeyboardSync(context, windowToken)
    }
}
