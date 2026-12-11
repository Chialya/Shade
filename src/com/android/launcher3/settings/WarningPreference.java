package com.android.launcher3.settings;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

/** Preference whose widget (a warning sign) is only shown while something is missing. */
public class WarningPreference extends Preference {

    private boolean mWarningVisible = false;

    public WarningPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setWarningVisible(boolean visible) {
        if (mWarningVisible != visible) {
            mWarningVisible = visible;
            notifyChanged();
        }
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        View widgetFrame = holder.findViewById(android.R.id.widget_frame);
        if (widgetFrame != null) {
            widgetFrame.setVisibility(mWarningVisible ? View.VISIBLE : View.GONE);
        }
    }
}
