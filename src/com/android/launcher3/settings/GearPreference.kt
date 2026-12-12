package com.android.launcher3.settings

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.android.launcher3.R

/**
 * Entry with a gear on the right, like the system settings: the gear opens the entry's sub
 * page (its fragment), the rest of the row runs the normal click listener.
 */
open class GearPreference : Preference {

    private var mGearClickListener: View.OnClickListener? = null
    private var mInfoClickListener: View.OnClickListener? = null

    /** Arrow before the divider (only in layouts that have one): opens an info page. */
    fun setOnInfoClickListener(listener: View.OnClickListener?) {
        mInfoClickListener = listener
        notifyChanged()
    }

    constructor(
        context: Context, attrs: AttributeSet?, defStyleAttr: Int, defStyleRes: Int
    ) : super(context, attrs, defStyleAttr, defStyleRes)

    constructor(context: Context) : super(context)

    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) :
            super(context, attrs, defStyleAttr)

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)

    fun setOnGearClickListener(listener: View.OnClickListener?) {
        mGearClickListener = listener
        notifyChanged()
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val gear = holder.findViewById(R.id.settings_gear)
        gear?.setOnClickListener(mGearClickListener)
        val info = holder.findViewById(R.id.settings_info)
        info?.setOnClickListener(mInfoClickListener)
    }
}
