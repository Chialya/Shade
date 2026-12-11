package com.android.launcher3.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceGroupAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;

/**
 * Draws the entries of each preference category on one rounded card (Material 3 settings
 * style). Category headers stay on the page background.
 */
public class SettingsCardDecoration extends RecyclerView.ItemDecoration {

    private final int mMargin;
    private final float mRadius;
    private final float mInnerRadius;
    private final int mGap;
    private final int mEndSpace;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private final RectF mRect = new RectF();
    private final float[] mRadii = new float[8];

    public SettingsCardDecoration(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        mMargin = Math.round(16 * density);
        mRadius = 24 * density;
        // Like the system settings: small gaps between entries, small inner corners.
        mInnerRadius = 4 * density;
        mGap = Math.round(2 * density);
        // Free space below the last card, above the navigation bar.
        mEndSpace = Math.round(16 * density);
        mPaint.setColor(MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorSurfaceBright,
                0xFFFFFFFF));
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

    @Override
    public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent,
            @NonNull RecyclerView.State state) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            int position = parent.getChildAdapterPosition(child);
            if (position == RecyclerView.NO_POSITION
                    || !isCard(getPreference(parent, position))) {
                continue;
            }
            float top = isCard(getPreference(parent, position - 1)) ? mInnerRadius : mRadius;
            float bottom = isCard(getPreference(parent, position + 1)) ? mInnerRadius : mRadius;
            mRadii[0] = mRadii[1] = mRadii[2] = mRadii[3] = top;
            mRadii[4] = mRadii[5] = mRadii[6] = mRadii[7] = bottom;
            float ty = child.getTranslationY();
            mRect.set(child.getLeft(), child.getTop() + ty, child.getRight(),
                    child.getBottom() + ty);
            mPath.reset();
            mPath.addRoundRect(mRect, mRadii, Path.Direction.CW);
            c.drawPath(mPath, mPaint);
        }
    }
}
