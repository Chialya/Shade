/*
 * Copyright (C) 2015 The Android Open Source Project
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

package com.android.launcher3

import android.annotation.TargetApi
import android.appwidget.AppWidgetHostView
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Point
import android.graphics.Rect
import android.text.TextUtils
import android.util.AttributeSet
import android.util.DisplayMetrics
import android.util.Log
import android.util.SparseArray
import android.util.TypedValue
import android.util.Xml
import androidx.annotation.VisibleForTesting
import com.android.launcher3.Utilities.getDevicePrefs
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.config.FeatureFlags
import com.android.launcher3.graphics.IconShape
import com.android.launcher3.settings.SettingsActivity.Companion.GRID_OPTIONS_PREFERENCE_KEY
import com.android.launcher3.util.ConfigMonitor
import com.android.launcher3.util.DefaultDisplay
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.IntArray
import com.android.launcher3.util.MainThreadInitializedObject
import com.android.launcher3.util.PackageManagerHelper.Companion.getPackageFilter
import com.android.launcher3.util.Themes
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.util.Collections

open class InvariantDeviceProfile {

    /**
     * Number of icons per row and column in the workspace.
     */
    @JvmField var numRows = 0
    @JvmField var numColumns = 0

    /**
     * Number of icons per row and column in the folder.
     */
    @JvmField var numFolderRows = 0
    @JvmField var numFolderColumns = 0
    @JvmField var iconSize = 0f
    @JvmField var iconShapePath: String? = null
    @JvmField var landscapeIconSize = 0f
    @JvmField var iconBitmapSize = 0
    @JvmField var fillResIconDpi = 0
    @JvmField var iconTextSize = 0f
    @JvmField var allAppsIconSize = 0f
    @JvmField var allAppsIconTextSize = 0f

    private var mExtraAttrs: SparseArray<TypedValue>? = null

    /**
     * Number of icons inside the hotseat area.
     */
    @JvmField var numHotseatIcons = 0

    /**
     * Number of columns in the all apps list.
     */
    @JvmField var numAllAppsColumns = 0

    @JvmField var defaultLayoutId = 0
    @JvmField var demoModeLayoutId = 0

    @JvmField var landscapeProfile: DeviceProfile? = null
    @JvmField var portraitProfile: DeviceProfile? = null

    @JvmField var defaultWallpaperSize: Point? = null
    @JvmField var defaultWidgetPadding: Rect? = null

    private val mChangeListeners = ArrayList<OnIDPChangeListener>()
    private var mConfigMonitor: ConfigMonitor? = null
    private var mOverlayMonitor: OverlayMonitor? = null

    @VisibleForTesting
    constructor()

    private constructor(p: InvariantDeviceProfile) {
        numRows = p.numRows
        numColumns = p.numColumns
        numFolderRows = p.numFolderRows
        numFolderColumns = p.numFolderColumns
        iconSize = p.iconSize
        iconShapePath = p.iconShapePath
        landscapeIconSize = p.landscapeIconSize
        iconTextSize = p.iconTextSize
        numHotseatIcons = p.numHotseatIcons
        numAllAppsColumns = p.numAllAppsColumns
        allAppsIconSize = p.allAppsIconSize
        allAppsIconTextSize = p.allAppsIconTextSize
        defaultLayoutId = p.defaultLayoutId
        demoModeLayoutId = p.demoModeLayoutId
        mExtraAttrs = p.mExtraAttrs
        mOverlayMonitor = p.mOverlayMonitor
    }

    @TargetApi(23)
    private constructor(context: Context) {
        val gridName = if (Utilities.getPrefs(context).getBoolean(GRID_OPTIONS_PREFERENCE_KEY, false))
            Utilities.getPrefs(context).getString(KEY_IDP_GRID_NAME, null)
        else
            null
        initGrid(context, gridName)
        mConfigMonitor = ConfigMonitor(
            context,
            if (BaseFlags.APPLY_CONFIG_AT_RUNTIME.get()) { c -> onConfigChanged(c) }
            else { c -> killProcess(c) }
        )
        mOverlayMonitor = OverlayMonitor(context)
    }

    /**
     * This constructor should NOT have any monitors by design.
     */
    constructor(context: Context, gridName: String?) {
        val newName = initGrid(context, gridName)
        if (newName == null || newName != gridName) {
            throw IllegalArgumentException("Unknown grid name")
        }
    }

    private fun initGrid(context: Context, gridName: String?): String? {
        val displayInfo = DefaultDisplay.INSTANCE.get(context).info

        val smallestSize = Point(displayInfo.smallestSize)
        val largestSize = Point(displayInfo.largestSize)

        // This guarantees that width < height
        val minWidthDps = Utilities.dpiFromPx(
            Math.min(smallestSize.x, smallestSize.y), displayInfo.metrics
        )
        val minHeightDps = Utilities.dpiFromPx(
            Math.min(largestSize.x, largestSize.y), displayInfo.metrics
        )

        val realSize = Point(displayInfo.realSize)
        // The real size never changes. smallSide and largeSide will remain the
        // same in any orientation.
        val smallSide = Math.min(realSize.x, realSize.y)
        val largeSide = Math.max(realSize.x, realSize.y)

        // We want a list of all options as well as the list of filtered options. This allows us
        // to have a consistent UI for areas that the grid size change should not affect
        // ie. All Apps should be consistent between grid sizes.
        val allOptions = ArrayList<DisplayOption>()
        var filteredOptions = ArrayList<DisplayOption>()
        getPredefinedDeviceProfiles(context, gridName, filteredOptions, allOptions)

        if (allOptions.isEmpty() && filteredOptions.isEmpty()) {
            throw RuntimeException("No display option with canBeDefault=true")
        }

        // Sort the profiles based on the closeness to the device size
        val comparator = Comparator<DisplayOption> { a, b ->
            java.lang.Float.compare(
                dist(minWidthDps, minHeightDps, a.minWidthDps, a.minHeightDps),
                dist(minWidthDps, minHeightDps, b.minWidthDps, b.minHeightDps)
            )
        }

        // Calculate the device profiles as if there is no grid override.
        Collections.sort(allOptions, comparator)
        var interpolatedDisplayOption =
            invDistWeightedInterpolate(minWidthDps, minHeightDps, allOptions)
        initGridOption(context, allOptions, interpolatedDisplayOption, displayInfo.metrics)

        // Create IDP with no grid override values.
        val originalIDP = InvariantDeviceProfile(this)
        originalIDP.landscapeProfile = DeviceProfile(
            context, this, null, smallestSize,
            largestSize, largeSide, smallSide, true /* isLandscape */,
            false /* isMultiWindowMode */
        )
        originalIDP.portraitProfile = DeviceProfile(
            context, this, null, smallestSize,
            largestSize, smallSide, largeSide, false /* isLandscape */,
            false /* isMultiWindowMode */
        )

        if (filteredOptions.isEmpty()) {
            filteredOptions = allOptions

            landscapeProfile = originalIDP.landscapeProfile
            portraitProfile = originalIDP.portraitProfile
        } else {
            Collections.sort(filteredOptions, comparator)
            interpolatedDisplayOption =
                invDistWeightedInterpolate(minWidthDps, minHeightDps, filteredOptions)

            initGridOption(
                context, filteredOptions, interpolatedDisplayOption,
                displayInfo.metrics
            )
            if (FeatureFlags.MAINTAIN_DRAWER_GRID) {
                numAllAppsColumns = originalIDP.numAllAppsColumns
            }

            landscapeProfile = DeviceProfile(
                context, this, originalIDP, smallestSize,
                largestSize, largeSide, smallSide, true /* isLandscape */,
                false /* isMultiWindowMode */
            )
            portraitProfile = DeviceProfile(
                context, this, originalIDP, smallestSize,
                largestSize, smallSide, largeSide, false /* isLandscape */,
                false /* isMultiWindowMode */
            )
        }

        val closestProfile = filteredOptions[0].grid!!
        if (closestProfile.name != gridName) {
            Utilities.getPrefs(context).edit()
                .putString(KEY_IDP_GRID_NAME, closestProfile.name).apply()
        }

        // We need to ensure that there is enough extra space in the wallpaper
        // for the intended parallax effects
        defaultWallpaperSize = if (context.resources.configuration.smallestScreenWidthDp >= 720) {
            Point(
                (largeSide * wallpaperTravelToScreenWidthRatio(largeSide, smallSide)).toInt(),
                largeSide
            )
        } else {
            Point(Math.max(smallSide * 2, largeSide), largeSide)
        }

        val cn = ComponentName(context.packageName, javaClass.name)
        defaultWidgetPadding = AppWidgetHostView.getDefaultPaddingForWidget(context, cn, null)

        return closestProfile.name
    }

    private fun initGridOption(
        context: Context, options: ArrayList<DisplayOption>,
        displayOption: DisplayOption, metrics: DisplayMetrics
    ) {
        val closestProfile = options[0].grid!!
        numRows = closestProfile.numRows
        numColumns = closestProfile.numColumns
        numHotseatIcons = closestProfile.numHotseatIcons
        defaultLayoutId = closestProfile.defaultLayoutId
        demoModeLayoutId = closestProfile.demoModeLayoutId
        numFolderRows = closestProfile.numFolderRows
        numFolderColumns = closestProfile.numFolderColumns
        numAllAppsColumns = numColumns

        mExtraAttrs = closestProfile.extraAttrs

        iconSize = displayOption.iconSize
        iconShapePath = getIconShapePath(context)
        landscapeIconSize = displayOption.landscapeIconSize
        iconBitmapSize = ResourceUtils.pxFromDp(iconSize, metrics)
        iconTextSize = displayOption.iconTextSize
        fillResIconDpi = getLauncherIconDensity(iconBitmapSize)

        // If the partner customization apk contains any grid overrides, apply them
        // Supported overrides: numRows, numColumns, iconSize
        applyPartnerDeviceProfileOverrides(context, metrics)
    }

    fun getAttrValue(attr: Int): TypedValue? {
        return mExtraAttrs?.get(attr)
    }

    fun addOnChangeListener(listener: OnIDPChangeListener) {
        mChangeListeners.add(listener)
    }

    fun removeOnChangeListener(listener: OnIDPChangeListener) {
        mChangeListeners.remove(listener)
    }

    private fun killProcess(context: Context) {
        Log.e("ConfigMonitor", "restarting launcher")
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    fun verifyConfigChangedInBackground(context: Context) {
        val savedIconMaskPath = getDevicePrefs(context).getString(KEY_ICON_PATH_REF, "")!!
        // Good place to check if grid size changed in themepicker when launcher was dead.
        if (savedIconMaskPath.isEmpty()) {
            getDevicePrefs(context).edit().putString(KEY_ICON_PATH_REF, getIconShapePath(context))
                .apply()
        } else if (savedIconMaskPath != getIconShapePath(context)) {
            getDevicePrefs(context).edit().putString(KEY_ICON_PATH_REF, getIconShapePath(context))
                .apply()
            apply(context, CHANGE_FLAG_ICON_PARAMS)
        }
    }

    fun setCurrentGrid(context: Context, gridName: String?) {
        val appContext = context.applicationContext
        Utilities.getPrefs(appContext).edit().putString(KEY_IDP_GRID_NAME, gridName).apply()
        MAIN_EXECUTOR.execute { onConfigChanged(appContext) }
    }

    private fun onConfigChanged(context: Context) {
        // Config changes, what shall we do?
        val oldProfile = InvariantDeviceProfile(this)

        // Re-init grid
        val gridName = if (Utilities.getPrefs(context).getBoolean(GRID_OPTIONS_PREFERENCE_KEY, false))
            Utilities.getPrefs(context).getString(KEY_IDP_GRID_NAME, null)
        else
            null
        initGrid(context, gridName)

        var changeFlags = 0
        if (numRows != oldProfile.numRows ||
            numColumns != oldProfile.numColumns ||
            numFolderColumns != oldProfile.numFolderColumns ||
            numFolderRows != oldProfile.numFolderRows ||
            numHotseatIcons != oldProfile.numHotseatIcons
        ) {
            changeFlags = changeFlags or CHANGE_FLAG_GRID
        }

        if (iconSize != oldProfile.iconSize || iconBitmapSize != oldProfile.iconBitmapSize ||
            iconShapePath != oldProfile.iconShapePath
        ) {
            changeFlags = changeFlags or CHANGE_FLAG_ICON_PARAMS
        }
        if (iconShapePath != oldProfile.iconShapePath) {
            IconShape.init(context)
        }

        apply(context, changeFlags)
    }

    private fun apply(context: Context, changeFlags: Int) {
        // Create a new config monitor
        mConfigMonitor?.unregister()
        mConfigMonitor = ConfigMonitor(context) { c -> onConfigChanged(c) }

        for (listener in mChangeListeners) {
            listener.onIdpChanged(changeFlags, this)
        }
    }

    private fun getLauncherIconDensity(requiredSize: Int): Int {
        // Densities typically defined by an app.
        val densityBuckets = intArrayOf(
            DisplayMetrics.DENSITY_LOW,
            DisplayMetrics.DENSITY_MEDIUM,
            DisplayMetrics.DENSITY_TV,
            DisplayMetrics.DENSITY_HIGH,
            DisplayMetrics.DENSITY_XHIGH,
            DisplayMetrics.DENSITY_XXHIGH,
            DisplayMetrics.DENSITY_XXXHIGH
        )

        var density = DisplayMetrics.DENSITY_XXXHIGH
        for (i in densityBuckets.indices.reversed()) {
            val expectedSize = (ICON_SIZE_DEFINED_IN_APP_DP * densityBuckets[i]
                    / DisplayMetrics.DENSITY_DEFAULT)
            if (expectedSize >= requiredSize) {
                density = densityBuckets[i]
            }
        }

        return density
    }

    /**
     * Apply any Partner customization grid overrides.
     *
     * Currently we support: all apps row / column count.
     */
    private fun applyPartnerDeviceProfileOverrides(context: Context, dm: DisplayMetrics) {
        val p: Partner? = Partner.get(context.packageManager)
        p?.applyInvariantDeviceProfileOverrides(this, dm)
    }

    fun getDeviceProfile(context: Context): DeviceProfile {
        return (if (context.resources.configuration.orientation
            == Configuration.ORIENTATION_LANDSCAPE
        ) landscapeProfile else portraitProfile)!!
    }

    fun interface OnIDPChangeListener {

        fun onIdpChanged(changeFlags: Int, profile: InvariantDeviceProfile)
    }

    class GridOption(context: Context, attrs: AttributeSet) {

        @JvmField val name: String?
        @JvmField val numRows: Int
        @JvmField val numColumns: Int

        internal val numFolderRows: Int
        internal val numFolderColumns: Int

        internal val numHotseatIcons: Int

        internal val defaultLayoutId: Int
        internal val demoModeLayoutId: Int

        internal val extraAttrs: SparseArray<TypedValue>

        init {
            val a = context.obtainStyledAttributes(attrs, R.styleable.GridDisplayOption)
            name = a.getString(R.styleable.GridDisplayOption_name)
            numRows = a.getInt(R.styleable.GridDisplayOption_numRows, 0)
            numColumns = a.getInt(R.styleable.GridDisplayOption_numColumns, 0)

            defaultLayoutId = a.getResourceId(
                R.styleable.GridDisplayOption_defaultLayoutId, 0
            )
            demoModeLayoutId = a.getResourceId(
                R.styleable.GridDisplayOption_demoModeLayoutId, defaultLayoutId
            )
            numHotseatIcons = a.getInt(
                R.styleable.GridDisplayOption_numHotseatIcons, numColumns
            )
            numFolderRows = a.getInt(
                R.styleable.GridDisplayOption_numFolderRows, numRows
            )
            numFolderColumns = a.getInt(
                R.styleable.GridDisplayOption_numFolderColumns, numColumns
            )

            a.recycle()

            extraAttrs = Themes.createValueMap(
                context, attrs,
                IntArray.wrap(*R.styleable.GridDisplayOption)
            )
        }

        companion object {
            const val TAG_NAME = "grid-option"
        }
    }

    internal class DisplayOption {
        val grid: GridOption?

        private val name: String?
        val minWidthDps: Float
        val minHeightDps: Float
        val canBeDefault: Boolean

        var iconSize = 0f
        var iconTextSize = 0f
        var landscapeIconSize = 0f

        constructor(grid: GridOption, context: Context, attrs: AttributeSet) {
            this.grid = grid

            val a = context.obtainStyledAttributes(attrs, R.styleable.ProfileDisplayOption)

            name = a.getString(R.styleable.ProfileDisplayOption_name)
            minWidthDps = a.getFloat(R.styleable.ProfileDisplayOption_minWidthDps, 0f)
            minHeightDps = a.getFloat(R.styleable.ProfileDisplayOption_minHeightDps, 0f)
            canBeDefault = a.getBoolean(
                R.styleable.ProfileDisplayOption_canBeDefault, false
            )

            iconSize = a.getFloat(R.styleable.ProfileDisplayOption_iconImageSize, 0f)
            landscapeIconSize = a.getFloat(
                R.styleable.ProfileDisplayOption_landscapeIconSize,
                iconSize
            )
            iconTextSize = a.getFloat(R.styleable.ProfileDisplayOption_iconTextSize, 0f)

            a.recycle()
        }

        constructor() {
            grid = null
            name = null
            minWidthDps = 0f
            minHeightDps = 0f
            canBeDefault = false
        }

        fun multiply(w: Float): DisplayOption {
            iconSize *= w
            landscapeIconSize *= w
            iconTextSize *= w
            return this
        }

        fun add(p: DisplayOption): DisplayOption {
            iconSize += p.iconSize
            landscapeIconSize += p.landscapeIconSize
            iconTextSize += p.iconTextSize
            return this
        }
    }

    private inner class OverlayMonitor(context: Context) : BroadcastReceiver() {

        private val ACTION_OVERLAY_CHANGED = "android.intent.action.OVERLAY_CHANGED"

        init {
            context.registerReceiver(this, getPackageFilter("android", ACTION_OVERLAY_CHANGED))
        }

        override fun onReceive(context: Context, intent: Intent) {
            onConfigChanged(context)
        }
    }

    companion object {
        const val TAG = "IDP"

        // We do not need any synchronization for this variable as its only written on UI thread.
        @JvmField
        val INSTANCE = MainThreadInitializedObject { context -> InvariantDeviceProfile(context) }

        private const val KEY_IDP_GRID_NAME = "idp_grid_name"

        private const val ICON_SIZE_DEFINED_IN_APP_DP = 48f

        const val CHANGE_FLAG_GRID = 1 shl 0
        const val CHANGE_FLAG_ICON_PARAMS = 1 shl 1

        const val KEY_ICON_PATH_REF = "pref_icon_shape_path"

        // Constants that affects the interpolation curve between statically defined device profile
        // buckets.
        private const val KNEARESTNEIGHBOR = 3f
        private const val WEIGHT_POWER = 5f

        // used to offset float not being able to express extremely small weights in extreme cases.
        private const val WEIGHT_EFFICIENT = 100000f

        private val CONFIG_ICON_MASK_RES_ID = Resources.getSystem().getIdentifier(
            "config_icon_mask", "string", "android"
        )

        /**
         * Retrieve system defined or RRO overriden icon shape.
         */
        private fun getIconShapePath(context: Context): String {
            if (CONFIG_ICON_MASK_RES_ID == 0) {
                Log.e(TAG, "Icon mask res identifier failed to retrieve.")
                return ""
            }
            return context.resources.getString(CONFIG_ICON_MASK_RES_ID)
        }

        /**
         * @param gridName The current grid name.
         * @param filteredOptionsOut List filled with all the filtered options based on gridName.
         * @param allOptionsOut List filled with all the options that can be the default option.
         */
        internal fun getPredefinedDeviceProfiles(
            context: Context, gridName: String?,
            filteredOptionsOut: ArrayList<DisplayOption>, allOptionsOut: ArrayList<DisplayOption>
        ) {
            val profiles = ArrayList<DisplayOption>()
            try {
                context.resources.getXml(R.xml.device_profiles).use { parser ->
                    val depth = parser.depth
                    var type: Int = parser.next()
                    while ((type != XmlPullParser.END_TAG || parser.depth > depth) &&
                        type != XmlPullParser.END_DOCUMENT
                    ) {
                        if (type == XmlPullParser.START_TAG && GridOption.TAG_NAME == parser.name) {
                            val gridOption = GridOption(context, Xml.asAttributeSet(parser))
                            val displayDepth = parser.depth
                            type = parser.next()
                            while ((type != XmlPullParser.END_TAG ||
                                        parser.depth > displayDepth) &&
                                type != XmlPullParser.END_DOCUMENT
                            ) {
                                if (type == XmlPullParser.START_TAG &&
                                    "display-option" == parser.name
                                ) {
                                    profiles.add(
                                        DisplayOption(
                                            gridOption, context, Xml.asAttributeSet(parser)
                                        )
                                    )
                                }
                                type = parser.next()
                            }
                        }
                        type = parser.next()
                    }
                }
            } catch (e: IOException) {
                throw RuntimeException(e)
            } catch (e: XmlPullParserException) {
                throw RuntimeException(e)
            }

            if (!TextUtils.isEmpty(gridName)) {
                for (option in profiles) {
                    if (gridName == option.grid!!.name) {
                        filteredOptionsOut.add(option)
                    }
                }
            }

            for (option in profiles) {
                if (option.canBeDefault) {
                    allOptionsOut.add(option)
                }
            }
        }

        private fun dist(x0: Float, y0: Float, x1: Float, y1: Float): Float {
            return Math.hypot((x1 - x0).toDouble(), (y1 - y0).toDouble()).toFloat()
        }

        @VisibleForTesting
        internal fun invDistWeightedInterpolate(
            width: Float, height: Float,
            points: ArrayList<DisplayOption>
        ): DisplayOption {
            var weights = 0f

            var p = points[0]
            if (dist(width, height, p.minWidthDps, p.minHeightDps) == 0f) {
                return p
            }

            val out = DisplayOption()
            var i = 0
            while (i < points.size && i < KNEARESTNEIGHBOR) {
                p = points[i]
                val w = weight(width, height, p.minWidthDps, p.minHeightDps, WEIGHT_POWER)
                weights += w
                out.add(DisplayOption().add(p).multiply(w))
                ++i
            }
            return out.multiply(1.0f / weights)
        }

        private fun weight(x0: Float, y0: Float, x1: Float, y1: Float, pow: Float): Float {
            val d = dist(x0, y0, x1, y1)
            if (java.lang.Float.compare(d, 0f) == 0) {
                return Float.POSITIVE_INFINITY
            }
            return (WEIGHT_EFFICIENT / Math.pow(d.toDouble(), pow.toDouble())).toFloat()
        }

        /**
         * As a ratio of screen height, the total distance we want the parallax effect to span
         * horizontally
         */
        private fun wallpaperTravelToScreenWidthRatio(width: Int, height: Int): Float {
            val aspectRatio = width / height.toFloat()

            // At an aspect ratio of 16/10, the wallpaper parallax effect should span 1.5 * screen width
            // At an aspect ratio of 10/16, the wallpaper parallax effect should span 1.2 * screen width
            // We will use these two data points to extrapolate how much the wallpaper parallax effect
            // to span (ie travel) at any aspect ratio:

            val ASPECT_RATIO_LANDSCAPE = 16 / 10f
            val ASPECT_RATIO_PORTRAIT = 10 / 16f
            val WALLPAPER_WIDTH_TO_SCREEN_RATIO_LANDSCAPE = 1.5f
            val WALLPAPER_WIDTH_TO_SCREEN_RATIO_PORTRAIT = 1.2f

            // To find out the desired width at different aspect ratios, we use the following two
            // formulas, where the coefficient on x is the aspect ratio (width/height):
            //   (16/10)x + y = 1.5
            //   (10/16)x + y = 1.2
            // We solve for x and y and end up with a final formula:
            val x = (WALLPAPER_WIDTH_TO_SCREEN_RATIO_LANDSCAPE - WALLPAPER_WIDTH_TO_SCREEN_RATIO_PORTRAIT) /
                    (ASPECT_RATIO_LANDSCAPE - ASPECT_RATIO_PORTRAIT)
            val y = WALLPAPER_WIDTH_TO_SCREEN_RATIO_PORTRAIT - x * ASPECT_RATIO_PORTRAIT
            return x * aspectRatio + y
        }
    }
}
