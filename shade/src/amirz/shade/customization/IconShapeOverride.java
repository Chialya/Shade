/*
 * Copyright (C) 2017 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package amirz.shade.customization;

import android.content.Context;

import com.android.launcher3.R;

import amirz.shade.ShadeRestarter;

/**
 * App icons keep the shape supplied by the app; no icon mask is forced.
 */
public class IconShapeOverride {

    public static void apply(Context context) {
        ShadeRestarter.cancelRestart(context);
    }

    static int curveTheme(Context ctx) {
        return R.style.Curvature;
    }
}
