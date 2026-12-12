package com.android.launcher3.settings

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors

/**
 * Shows the entries of each preference category as one rounded card (Material 3 settings
 * style): spacing here, backgrounds per entry via [applyCardBackground]. Category
 * headers stay on the page background.
 */
class SettingsCardDecoration(context: Context) : RecyclerView.ItemDecoration() {

    private val mMargin: Int
    private val mRadius: Float
    private val mInnerRadius: Float
    private val mGap: Int
    private val mEndSpace: Int
    private val mCardColor: Int
    private val mRippleColor: Int

    init {
        val density = context.resources.displayMetrics.density
        mMargin = Math.round(16 * density)
        mRadius = 24 * density
        // Like the system settings: small gaps between entries, small inner corners.
        mInnerRadius = 4 * density
        mGap = Math.round(2 * density)
        // Free space below the last card, above the navigation bar.
        mEndSpace = Math.round(6 * density)
        mCardColor = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorSurfaceBright, 0xFFFFFFFF.toInt()
        )
        mRippleColor = MaterialColors.getColor(
            context,
            androidx.appcompat.R.attr.colorControlHighlight, 0x1F000000
        )
    }

    override fun getItemOffsets(
        outRect: Rect, view: View,
        parent: RecyclerView, state: RecyclerView.State
    ) {
        val position = parent.getChildAdapterPosition(view)
        val adapter = parent.adapter
        if (adapter != null && position == adapter.itemCount - 1) {
            outRect.bottom = mEndSpace
        }
        if (!isCard(getPreference(parent, position))) {
            return
        }
        outRect.left = mMargin
        outRect.right = mMargin
        if (isCard(getPreference(parent, position + 1))) {
            outRect.bottom = mGap
        }
    }

    /**
     * Gives an entry its card background: rounded like its position in the card, with a press
     * ripple clipped to the same shape (like the system settings). Called when the entry is bound.
     */
    fun applyCardBackground(adapter: RecyclerView.Adapter<*>?, view: View, position: Int) {
        if (adapter !is PreferenceGroupAdapter) {
            return
        }
        if (!isCard(getItem(adapter, position))) {
            view.background = null
            return
        }
        val top = if (isCard(getItem(adapter, position - 1))) mInnerRadius else mRadius
        val bottom = if (isCard(getItem(adapter, position + 1))) mInnerRadius else mRadius
        val card = GradientDrawable()
        card.setColor(mCardColor)
        card.cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
        view.background = RippleDrawable(ColorStateList.valueOf(mRippleColor), card, null)
    }

    companion object {
        private fun getPreference(parent: RecyclerView, position: Int): Preference? {
            val adapter = parent.adapter
            if (adapter !is PreferenceGroupAdapter
                || position < 0 || position >= adapter.itemCount
            ) {
                return null
            }
            return adapter.getItem(position)
        }

        private fun isCard(p: Preference?): Boolean {
            return p != null && p !is PreferenceCategory
        }

        private fun getItem(adapter: PreferenceGroupAdapter, position: Int): Preference? {
            return if (position < 0 || position >= adapter.itemCount)
                null else adapter.getItem(position)
        }
    }
}
