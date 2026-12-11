package com.android.launcher3.settings;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceGroupAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;

/**
 * Shows the entries of each preference category as one rounded card (Material 3 settings
 * style): spacing here, backgrounds per entry via {@link #applyCardBackground}. Category
 * headers stay on the page background.
 */
public class SettingsCardDecoration extends RecyclerView.ItemDecoration {

    private final int mMargin;
    private final float mRadius;
    private final float mInnerRadius;
    private final int mGap;
    private final int mEndSpace;
    private final int mCardColor;
    private final int mRippleColor;

    public SettingsCardDecoration(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        mMargin = Math.round(16 * density);
        mRadius = 24 * density;
        // Like the system settings: small gaps between entries, small inner corners.
        mInnerRadius = 4 * density;
        mGap = Math.round(2 * density);
        // Free space below the last card, above the navigation bar.
        mEndSpace = Math.round(6 * density);
        mCardColor = MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorSurfaceBright, 0xFFFFFFFF);
        mRippleColor = MaterialColors.getColor(context,
                androidx.appcompat.R.attr.colorControlHighlight, 0x1F000000);
    }

    private static Preference getPreference(RecyclerView parent, int position) {
        RecyclerView.Adapter<?> adapter = parent.getAdapter();
        if (!(adapter instanceof PreferenceGroupAdapter)
                || position < 0 || position >= adapter.getItemCount()) {
            return null;
        }
        return ((PreferenceGroupAdapter) adapter).getItem(position);
    }

    private static boolean isCard(Preference p) {
        return p != null && !(p instanceof PreferenceCategory);
    }

    @Override
    public void getItemOffsets(@NonNull Rect outRect, @NonNull View view,
            @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        int position = parent.getChildAdapterPosition(view);
        RecyclerView.Adapter<?> adapter = parent.getAdapter();
        if (adapter != null && position == adapter.getItemCount() - 1) {
            outRect.bottom = mEndSpace;
        }
        if (!isCard(getPreference(parent, position))) {
            return;
        }
        outRect.left = mMargin;
        outRect.right = mMargin;
        if (isCard(getPreference(parent, position + 1))) {
            outRect.bottom = mGap;
        }
    }

    /**
     * Gives an entry its card background: rounded like its position in the card, with a press
     * ripple clipped to the same shape (like the system settings). Called when the entry is bound.
     */
    public void applyCardBackground(RecyclerView.Adapter<?> adapter, View view, int position) {
        if (!(adapter instanceof PreferenceGroupAdapter)) {
            return;
        }
        PreferenceGroupAdapter a = (PreferenceGroupAdapter) adapter;
        if (!isCard(getItem(a, position))) {
            view.setBackground(null);
            return;
        }
        float top = isCard(getItem(a, position - 1)) ? mInnerRadius : mRadius;
        float bottom = isCard(getItem(a, position + 1)) ? mInnerRadius : mRadius;
        GradientDrawable card = new GradientDrawable();
        card.setColor(mCardColor);
        card.setCornerRadii(new float[] {top, top, top, top, bottom, bottom, bottom, bottom});
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(mRippleColor), card, null));
    }

    private static Preference getItem(PreferenceGroupAdapter adapter, int position) {
        return position < 0 || position >= adapter.getItemCount()
                ? null : adapter.getItem(position);
    }
}
