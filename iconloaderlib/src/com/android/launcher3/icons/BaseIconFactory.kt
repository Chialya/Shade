package com.android.launcher3.icons

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint.DITHER_FLAG
import android.graphics.Paint.FILTER_BITMAP_FLAG
import android.graphics.PaintFlagsDrawFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.os.UserHandle
import com.android.launcher3.icons.ShadowGenerator.Companion.BLUR_FACTOR
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * This class will be moved to androidx library. There shouldn't be any dependency outside
 * this package.
 */
open class BaseIconFactory protected constructor(
    context: Context,
    @JvmField protected val mFillResIconDpi: Int,
    @JvmField protected val mIconBitmapSize: Int,
    private val mShapeDetection: Boolean
) : AutoCloseable {

    private val mOldBounds = Rect()
    @JvmField
    protected val mContext: Context = context.applicationContext
    private val mCanvas: Canvas
    private val mPm: PackageManager
    private val mColorExtractor: ColorExtractor

    private var mDisableColorExtractor = false

    private var mNormalizer: IconNormalizer? = null
    private var mShadowGenerator: ShadowGenerator? = null

    private var mWrapperIcon: Drawable? = null
    private var mWrapperBackgroundColor = DEFAULT_WRAPPER_BACKGROUND

    init {
        mPm = mContext.packageManager
        mColorExtractor = ColorExtractor()

        mCanvas = Canvas()
        mCanvas.drawFilter = PaintFlagsDrawFilter(DITHER_FLAG, FILTER_BITMAP_FLAG)
        clear()
    }

    protected constructor(context: Context, fillResIconDpi: Int, iconBitmapSize: Int) :
            this(context, fillResIconDpi, iconBitmapSize, false)

    protected open fun clear() {
        mWrapperBackgroundColor = DEFAULT_WRAPPER_BACKGROUND
        mDisableColorExtractor = false
    }

    fun getShadowGenerator(): ShadowGenerator {
        return mShadowGenerator ?: ShadowGenerator(mIconBitmapSize).also { mShadowGenerator = it }
    }

    fun getNormalizer(): IconNormalizer {
        return mNormalizer ?: IconNormalizer(mContext, mIconBitmapSize, mShapeDetection)
            .also { mNormalizer = it }
    }

    @Suppress("DEPRECATION")
    fun createIconBitmap(iconRes: Intent.ShortcutIconResource): BitmapInfo? {
        try {
            val resources: Resources? = mPm.getResourcesForApplication(iconRes.packageName)
            if (resources != null) {
                val id = resources.getIdentifier(iconRes.resourceName, null, null)
                // do not stamp old legacy shortcuts as the app may have already forgotten about it
                return createBadgedIconBitmap(
                        resources.getDrawableForDensity(id, mFillResIconDpi),
                        Process.myUserHandle() /* only available on primary user */,
                        false /* do not apply legacy treatment */)
            }
        } catch (e: Exception) {
            // Icon not found.
        }
        return null
    }

    fun createIconBitmap(icon: Bitmap): BitmapInfo {
        var bitmap = icon
        if (mIconBitmapSize != bitmap.width || mIconBitmapSize != bitmap.height) {
            bitmap = createIconBitmap(BitmapDrawable(mContext.resources, bitmap), 1f)
        }

        return BitmapInfo.fromBitmap(bitmap, if (mDisableColorExtractor) null else mColorExtractor)
    }

    fun createBadgedIconBitmap(
        icon: Drawable?, user: UserHandle?,
        shrinkNonAdaptiveIcons: Boolean
    ): BitmapInfo {
        return createBadgedIconBitmap(icon, user, shrinkNonAdaptiveIcons, false, null)
    }

    fun createBadgedIconBitmap(icon: Drawable?, user: UserHandle?, iconAppTargetSdk: Int): BitmapInfo {
        return createBadgedIconBitmap(icon, user, iconAppTargetSdk, false)
    }

    fun createBadgedIconBitmap(
        icon: Drawable?, user: UserHandle?,
        iconAppTargetSdk: Int, isInstantApp: Boolean
    ): BitmapInfo {
        return createBadgedIconBitmap(icon, user, iconAppTargetSdk, isInstantApp, null)
    }

    fun createBadgedIconBitmap(
        icon: Drawable?, user: UserHandle?,
        iconAppTargetSdk: Int, isInstantApp: Boolean, scale: FloatArray?
    ): BitmapInfo {
        // Non-adaptive icons are always shrunk on Android P and later.
        return createBadgedIconBitmap(icon, user, true, isInstantApp, scale)
    }

    fun createScaledBitmapWithoutShadow(icon: Drawable?, iconAppTargetSdk: Int): Bitmap {
        return createScaledBitmapWithoutShadow(icon, true)
    }

    /**
     * Creates bitmap using the source drawable and various parameters.
     * The bitmap is visually normalized with other icons and has enough spacing to add shadow.
     *
     * @param icon                      source of the icon
     * @param user                      info can be used for a badge
     * @param shrinkNonAdaptiveIcons    `true` if non adaptive icons should be treated
     * @param isInstantApp              info can be used for a badge
     * @param scale                     returns the scale result from normalization
     * @return a bitmap suitable for disaplaying as an icon at various system UIs.
     */
    fun createBadgedIconBitmap(
        icon: Drawable?, user: UserHandle?,
        shrinkNonAdaptiveIcons: Boolean, isInstantApp: Boolean, scale: FloatArray?
    ): BitmapInfo {
        val outScale = scale ?: FloatArray(1)
        val normalized = normalizeAndWrapToAdaptiveIcon(icon, shrinkNonAdaptiveIcons, null, outScale)
        var bitmap = createIconBitmap(normalized, outScale[0])
        if (normalized is AdaptiveIconDrawable) {
            mCanvas.setBitmap(bitmap)
            getShadowGenerator().recreateIcon(Bitmap.createBitmap(bitmap), mCanvas)
            mCanvas.setBitmap(null)
        }

        if (isInstantApp) {
            badgeWithDrawable(bitmap, mContext.getDrawable(R.drawable.ic_instant_app_badge)!!)
        }
        if (user != null) {
            val drawable: BitmapDrawable = FixedSizeBitmapDrawable(bitmap)
            val badged = mPm.getUserBadgedIcon(drawable, user)
            bitmap = if (badged is BitmapDrawable) {
                badged.bitmap
            } else {
                createIconBitmap(badged, 1f)
            }
        }
        return BitmapInfo.fromBitmap(bitmap, if (mDisableColorExtractor) null else mColorExtractor)
    }

    fun createScaledBitmapWithoutShadow(icon: Drawable?, shrinkNonAdaptiveIcons: Boolean): Bitmap {
        val iconBounds = RectF()
        val scale = FloatArray(1)
        val normalized =
            normalizeAndWrapToAdaptiveIcon(icon, shrinkNonAdaptiveIcons, iconBounds, scale)
        return createIconBitmap(normalized,
                min(scale[0], ShadowGenerator.getScaleForBounds(iconBounds)))
    }

    /**
     * Sets the background color used for wrapped adaptive icon
     */
    fun setWrapperBackgroundColor(color: Int) {
        mWrapperBackgroundColor = if (Color.alpha(color) < 255) DEFAULT_WRAPPER_BACKGROUND else color
    }

    /**
     * Disables the dominant color extraction for all icons loaded.
     */
    fun disableColorExtraction() {
        mDisableColorExtractor = true
    }

    private fun normalizeAndWrapToAdaptiveIcon(
        drawable: Drawable?,
        shrinkNonAdaptiveIcons: Boolean, outIconBounds: RectF?, outScale: FloatArray
    ): Drawable? {
        var icon: Drawable = drawable ?: return null
        if (icon is AdaptiveIconDrawable) {
            icon = AdaptiveIconCompat.wrap(icon)
        }
        var scale: Float
        if (shrinkNonAdaptiveIcons) {
            val wrapper = mWrapperIcon
                ?: mContext.getDrawable(R.drawable.adaptive_icon_drawable_wrapper)!!.mutate()
                    .also { mWrapperIcon = it }
            val dr = AdaptiveIconCompat.wrap(wrapper as AdaptiveIconDrawable)
            dr.setBounds(0, 0, 1, 1)
            val outShape = BooleanArray(1)
            scale = getNormalizer().getScale(icon, outIconBounds, dr.iconMask, outShape)
            if (icon !is AdaptiveIconDrawable && !outShape[0] &&
                    (icon.changingConfigurations and CONFIG_HINT_NO_WRAP) == 0) {
                // If there is an alpha on the icon, apply it to the wrapper instead.
                dr.alpha = icon.alpha
                icon.alpha = 0xFF
                val fsd = dr.foreground as FixedScaleDrawable
                fsd.drawable = icon
                fsd.setScale(scale)
                icon = dr
                scale = getNormalizer().getScale(icon, outIconBounds, null, null)

                (dr.background as ColorDrawable).color = mWrapperBackgroundColor
            }
        } else {
            scale = getNormalizer().getScale(icon, outIconBounds, null, null)
        }

        outScale[0] = scale
        return icon
    }

    /**
     * Adds the `badge` on top of `target` using the badge dimensions.
     */
    fun badgeWithDrawable(target: Bitmap, badge: Drawable) {
        mCanvas.setBitmap(target)
        badgeWithDrawable(mCanvas, badge)
        mCanvas.setBitmap(null)
    }

    /**
     * Adds the `badge` on top of `target` using the badge dimensions.
     */
    fun badgeWithDrawable(target: Canvas, badge: Drawable) {
        val badgeSize = getBadgeSizeForIconSize(mIconBitmapSize)
        badge.setBounds(mIconBitmapSize - badgeSize, mIconBitmapSize - badgeSize,
                mIconBitmapSize, mIconBitmapSize)
        badge.draw(target)
    }

    private fun createIconBitmap(icon: Drawable?, scale: Float): Bitmap {
        return createIconBitmap(icon, scale, mIconBitmapSize)
    }

    /**
     * @param drawable drawable that should be flattened to a bitmap
     * @param scale the scale to apply before drawing `drawable` on the canvas
     */
    fun createIconBitmap(drawable: Drawable?, scale: Float, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        var icon: Drawable = drawable ?: return bitmap
        mCanvas.setBitmap(bitmap)
        mOldBounds.set(icon.bounds)

        if (icon is AdaptiveIconDrawable) {
            icon = AdaptiveIconCompat.wrap(icon)
            val offset = max(ceil(BLUR_FACTOR * size).toInt(),
                    (size * (1 - scale) / 2).roundToInt())
            icon.setBounds(offset, offset, size - offset, size - offset)
            icon.draw(mCanvas)
        } else {
            if (icon is BitmapDrawable) {
                val b = icon.bitmap
                if (b.density == Bitmap.DENSITY_NONE) {
                    icon.setTargetDensity(mContext.resources.displayMetrics)
                }
            }
            var width = size
            var height = size

            val intrinsicWidth = icon.intrinsicWidth
            val intrinsicHeight = icon.intrinsicHeight
            if (intrinsicWidth > 0 && intrinsicHeight > 0) {
                // Scale the icon proportionally to the icon dimensions
                val ratio = intrinsicWidth.toFloat() / intrinsicHeight
                if (intrinsicWidth > intrinsicHeight) {
                    height = (width / ratio).toInt()
                } else if (intrinsicHeight > intrinsicWidth) {
                    width = (height * ratio).toInt()
                }
            }
            val left = (size - width) / 2
            val top = (size - height) / 2
            icon.setBounds(left, top, left + width, top + height)
            mCanvas.save()
            mCanvas.scale(scale, scale, (size / 2).toFloat(), (size / 2).toFloat())
            icon.draw(mCanvas)
            mCanvas.restore()
        }
        icon.bounds = mOldBounds
        mCanvas.setBitmap(null)
        return bitmap
    }

    override fun close() {
        clear()
    }

    fun makeDefaultIcon(user: UserHandle?): BitmapInfo {
        return createBadgedIconBitmap(getFullResDefaultActivityIcon(mFillResIconDpi),
                user, Build.VERSION.SDK_INT)
    }

    /**
     * An extension of [BitmapDrawable] which returns the bitmap pixel size as intrinsic size.
     * This allows the badging to be done based on the action bitmap size rather than
     * the scaled bitmap size.
     */
    private class FixedSizeBitmapDrawable(bitmap: Bitmap) : BitmapDrawable(null, bitmap) {

        override fun getIntrinsicHeight(): Int = bitmap.width

        override fun getIntrinsicWidth(): Int = bitmap.width
    }

    companion object {
        const val CONFIG_HINT_NO_WRAP = 0x1000000

        private const val TAG = "BaseIconFactory"
        private const val DEFAULT_WRAPPER_BACKGROUND = Color.WHITE

        private const val ICON_BADGE_SCALE = 0.444f

        @JvmStatic
        fun getFullResDefaultActivityIcon(iconDpi: Int): Drawable? {
            return Resources.getSystem().getDrawableForDensity(
                    android.R.drawable.sym_def_app_icon,
                    iconDpi, null)
        }

        /**
         * Returns the correct badge size given an icon size
         */
        @JvmStatic
        fun getBadgeSizeForIconSize(iconSize: Int): Int {
            return (ICON_BADGE_SCALE * iconSize).toInt()
        }
    }
}
