/*
 * Shade does not use Android's prediction service. Keep this compatibility
 * class as a thin adapter to the local launch tracker implementation.
 */
package com.android.launcher3.appprediction;

import android.content.Context;

import amirz.shade.appprediction.ShadeTracker;

/** Legacy class name retained for source compatibility. */
public class PredictionAppTracker extends ShadeTracker {
    public PredictionAppTracker(Context context) {
        super(context);
    }
}
