package com.android.launcher3.settings;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.launcher3.R;

/**
 * Entry with a gear on the right, like the system settings: the gear opens the entry's sub
 * page (its fragment), the rest of the row runs the normal click listener.
 */
public class GearPreference extends Preference {

    private View.OnClickListener mGearClickListener;
    private View.OnClickListener mInfoClickListener;

    /** Arrow before the divider (only in layouts that have one): opens an info page. */
    public void setOnInfoClickListener(View.OnClickListener listener) {
        mInfoClickListener = listener;
        notifyChanged();
    }

    public GearPreference(
            Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public GearPreference(Context context) {
        super(context);
    }

    public GearPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public GearPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setOnGearClickListener(View.OnClickListener listener) {
        mGearClickListener = listener;
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        View gear = holder.findViewById(R.id.settings_gear);
        if (gear != null) {
            gear.setOnClickListener(mGearClickListener);
        }
        View info = holder.findViewById(R.id.settings_info);
        if (info != null) {
            info.setOnClickListener(mInfoClickListener);
        }
    }
}
