package com.android.launcher3

import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.View
import android.view.ViewDebug
import android.view.ViewGroup
import android.widget.FrameLayout

open class InsettableFrameLayout(context: Context, attrs: AttributeSet?) :
    FrameLayout(context, attrs), Insettable {

    @ViewDebug.ExportedProperty(category = "launcher")
    @JvmField
    protected var mInsets = Rect()

    val insets: Rect
        get() = mInsets

    fun setFrameLayoutChildInsets(child: View, newInsets: Rect, oldInsets: Rect) {
        val lp = child.layoutParams as LayoutParams

        if (child is Insettable) {
            child.setInsets(newInsets)
        } else if (!lp.ignoreInsets) {
            lp.topMargin += newInsets.top - oldInsets.top
            lp.leftMargin += newInsets.left - oldInsets.left
            lp.rightMargin += newInsets.right - oldInsets.right
            lp.bottomMargin += newInsets.bottom - oldInsets.bottom
        }
        child.layoutParams = lp
    }

    override fun setInsets(insets: Rect) {
        val n = childCount
        for (i in 0 until n) {
            val child = getChildAt(i)
            setFrameLayoutChildInsets(child, insets, mInsets)
        }
        mInsets.set(insets)
    }

    override fun generateLayoutParams(attrs: AttributeSet): LayoutParams {
        return LayoutParams(context, attrs)
    }

    override fun generateDefaultLayoutParams(): LayoutParams {
        return LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    // Override to allow type-checking of LayoutParams.
    override fun checkLayoutParams(p: ViewGroup.LayoutParams?): Boolean {
        return p is LayoutParams
    }

    override fun generateLayoutParams(p: ViewGroup.LayoutParams): LayoutParams {
        return LayoutParams(p)
    }

    open class LayoutParams : FrameLayout.LayoutParams {
        @JvmField var ignoreInsets = false

        constructor(c: Context, attrs: AttributeSet?) : super(c, attrs) {
            val a = c.obtainStyledAttributes(attrs, R.styleable.InsettableFrameLayout_Layout)
            ignoreInsets = a.getBoolean(
                R.styleable.InsettableFrameLayout_Layout_layout_ignoreInsets, false
            )
            a.recycle()
        }

        constructor(width: Int, height: Int) : super(width, height)

        constructor(lp: ViewGroup.LayoutParams) : super(lp)
    }

    override fun onViewAdded(child: View) {
        super.onViewAdded(child)
        setFrameLayoutChildInsets(child, mInsets, Rect())
    }

    companion object {
        @JvmStatic
        fun dispatchInsets(parent: ViewGroup, insets: Rect) {
            val n = parent.childCount
            for (i in 0 until n) {
                val child = parent.getChildAt(i)
                if (child is Insettable) {
                    child.setInsets(insets)
                }
            }
        }
    }
}
