package amirz.shade.icons.clock

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.android.launcher3.FastBitmapDrawable
import com.android.launcher3.ItemInfoWithIcon
import com.android.launcher3.LauncherAppState
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.util.Executors
import com.android.launcher3.util.LooperExecutor
import com.android.launcher3.util.Preconditions
import java.util.Collections
import java.util.TimeZone
import java.util.WeakHashMap
import kotlin.math.ceil

class DynamicClock(private val mContext: Context) : BroadcastReceiver() {
    private val mUpdaters: MutableSet<AutoUpdateClock> =
        Collections.newSetFromMap(WeakHashMap())
    private var mLayers = ClockLayers()

    init {
        val handler = Handler(Executors.UI_HELPER_EXECUTOR.looper)
        val filter = IntentFilter()
        filter.addDataScheme("package")
        filter.addDataSchemeSpecificPart(DESK_CLOCK.packageName, 0)
        filter.addAction(Intent.ACTION_PACKAGE_ADDED)
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED)
        mContext.registerReceiver(this, filter, null, handler)
        handler.post { updateMainThread() }

        mContext.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                loadTimeZone(intent.getStringExtra("time-zone"))
            }
        }, IntentFilter(Intent.ACTION_TIMEZONE_CHANGED), null, Handler(Looper.getMainLooper()))
    }

    private fun loadTimeZone(timeZoneId: String?) {
        val timeZone = if (timeZoneId == null) TimeZone.getDefault()
        else TimeZone.getTimeZone(timeZoneId)
        for (a in mUpdaters) {
            a.setTimeZone(timeZone)
        }
    }

    private fun updateMainThread() {
        LooperExecutor(Looper.getMainLooper()).execute {
            updateWrapper(getClockLayers(mContext,
                LauncherAppState.getIDP(mContext).fillResIconDpi, true))
        }
    }

    private fun updateWrapper(wrapper: ClockLayers) {
        mLayers = wrapper
        for (updater in mUpdaters) {
            updater.updateLayers(wrapper.copy())
        }
    }

    fun drawIcon(info: ItemInfoWithIcon): FastBitmapDrawable {
        val updater = AutoUpdateClock(info, mLayers.copy())
        mUpdaters.add(updater)
        return updater
    }

    override fun onReceive(context: Context, intent: Intent) {
        updateMainThread()
    }

    companion object {
        @JvmField
        val DESK_CLOCK = ComponentName(
            "com.google.android.deskclock",
            "com.android.deskclock.DeskClock")

        @JvmStatic
        fun getClock(context: Context, iconDpi: Int): Drawable? {
            val clone = getClockLayers(context, iconDpi, false).copy() ?: return null
            clone.updateAngles()
            return clone.mDrawable
        }

        private fun getClockLayers(context: Context, iconDpi: Int, normalizeIcon: Boolean): ClockLayers {
            Preconditions.assertWorkerThread()
            val layers = ClockLayers()
            try {
                val packageManager = context.packageManager
                val applicationInfo = packageManager.getApplicationInfo(
                    "com.google.android.deskclock",
                    PackageManager.GET_META_DATA or PackageManager.MATCH_UNINSTALLED_PACKAGES)
                val metaData = applicationInfo.metaData
                if (metaData != null) {
                    val levelPerTickIcon = metaData.getInt(
                        "com.google.android.apps.nexuslauncher.LEVEL_PER_TICK_ICON_ROUND", 0)
                    if (levelPerTickIcon != 0) {
                        val drawableForDensity = packageManager
                            .getResourcesForApplication(applicationInfo)
                            .getDrawableForDensity(levelPerTickIcon, iconDpi, null)!!
                        layers.setDrawable(drawableForDensity.mutate())
                        layers.mHourIndex = metaData.getInt(
                            "com.google.android.apps.nexuslauncher.HOUR_LAYER_INDEX", -1)
                        layers.mMinuteIndex = metaData.getInt(
                            "com.google.android.apps.nexuslauncher.MINUTE_LAYER_INDEX", -1)
                        layers.mSecondIndex = metaData.getInt(
                            "com.google.android.apps.nexuslauncher.SECOND_LAYER_INDEX", -1)
                        layers.mDefaultHour = metaData.getInt(
                            "com.google.android.apps.nexuslauncher.DEFAULT_HOUR", 0)
                        layers.mDefaultMinute = metaData.getInt(
                            "com.google.android.apps.nexuslauncher.DEFAULT_MINUTE", 0)
                        layers.mDefaultSecond = metaData.getInt(
                            "com.google.android.apps.nexuslauncher.DEFAULT_SECOND", 0)
                        if (normalizeIcon) {
                            val obtain = LauncherIcons.obtain(context)
                            val scale = FloatArray(1)
                            layers.bitmap = obtain.createBadgedIconBitmap(
                                AdaptiveIconDrawable(
                                    layers.mDrawable!!.background.constantState!!.newDrawable(),
                                    null),
                                Process.myUserHandle(), Build.VERSION_CODES.O, false, scale).icon
                            layers.scale = scale[0]
                            val iconBitmapSize = LauncherAppState.getInstance(context)
                                .invariantDeviceProfile.iconBitmapSize
                            layers.offset = ceil((0.010416667f * iconBitmapSize).toDouble())
                                .toInt().toFloat()
                            obtain.recycle()
                        }

                        val layerDrawable = layers.mLayerDrawable!!
                        val numberOfLayers = layerDrawable.numberOfLayers

                        if (layers.mHourIndex < 0 || layers.mHourIndex >= numberOfLayers) {
                            layers.mHourIndex = -1
                        }
                        if (layers.mMinuteIndex < 0 || layers.mMinuteIndex >= numberOfLayers) {
                            layers.mMinuteIndex = -1
                        }
                        if (layers.mSecondIndex < 0 || layers.mSecondIndex >= numberOfLayers) {
                            layers.mSecondIndex = -1
                        } else {
                            layerDrawable.setDrawable(layers.mSecondIndex, null)
                            layers.mSecondIndex = -1
                        }
                    }
                }
            } catch (e: Exception) {
                layers.mDrawable = null
            }
            return layers
        }
    }
}
