package com.android.launcher3

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PackageManager.NameNotFoundException
import android.content.res.Resources
import android.database.Cursor
import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Bitmap.Config
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.CancellationSignal
import android.os.Process
import android.os.UserHandle
import android.util.Log
import android.util.LongSparseArray
import androidx.annotation.WorkerThread
import com.android.launcher3.compat.ShortcutConfigActivityInfo
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.icons.GraphicsUtils
import com.android.launcher3.icons.IconCache
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.icons.ShadowGenerator
import com.android.launcher3.model.WidgetItem
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.Executors
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.util.Preconditions
import com.android.launcher3.util.SQLiteCacheHelper
import com.android.launcher3.widget.WidgetCell
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ExecutionException

open class WidgetPreviewLoader(
    private val mContext: Context,
    private val mIconCache: IconCache
) {

    private val mPackageVersions = HashMap<String, LongArray>()

    /**
     * Weak reference objects, do not prevent their referents from being made finalizable,
     * finalized, and then reclaimed.
     * Note: synchronized block used for this variable is expensive and the block should always
     * be posted to a background thread.
     */
    internal val mUnusedBitmaps: MutableSet<Bitmap> =
        Collections.newSetFromMap(WeakHashMap<Bitmap, Boolean>())

    private val mUserManager: UserManagerCompat = UserManagerCompat.getInstance(mContext)
    private val mDb: CacheDb = CacheDb(mContext)

    /**
     * Generates the widget preview on [Executors.THREAD_POOL_EXECUTOR]. Must be
     * called on UI thread
     *
     * @return a request id which can be used to cancel the request.
     */
    fun getPreview(
        item: WidgetItem, previewWidth: Int,
        previewHeight: Int, caller: WidgetCell
    ): CancellationSignal {
        val size = previewWidth.toString() + "x" + previewHeight
        val key = WidgetCacheKey(item.componentName, item.user, size)

        val task = PreviewLoadTask(key, item, previewWidth, previewHeight, caller)
        Executors.THREAD_POOL_EXECUTOR.execute(task)

        val signal = CancellationSignal()
        signal.setOnCancelListener(task)
        return signal
    }

    fun refresh() {
        mDb.clear()
    }

    /**
     * The DB holds the generated previews for various components. Previews can also have different
     * sizes (landscape vs portrait).
     */
    private class CacheDb(context: Context) :
        SQLiteCacheHelper(context, LauncherFiles.WIDGET_PREVIEWS_DB, DB_VERSION, TABLE_NAME) {

        override fun onCreateTable(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS " + TABLE_NAME + " (" +
                        COLUMN_COMPONENT + " TEXT NOT NULL, " +
                        COLUMN_USER + " INTEGER NOT NULL, " +
                        COLUMN_SIZE + " TEXT NOT NULL, " +
                        COLUMN_PACKAGE + " TEXT NOT NULL, " +
                        COLUMN_LAST_UPDATED + " INTEGER NOT NULL DEFAULT 0, " +
                        COLUMN_VERSION + " INTEGER NOT NULL DEFAULT 0, " +
                        COLUMN_PREVIEW_BITMAP + " BLOB, " +
                        "PRIMARY KEY (" + COLUMN_COMPONENT + ", " + COLUMN_USER + ", " +
                        COLUMN_SIZE + ") " +
                        ");"
            )
        }

        companion object {
            const val DB_VERSION = 9

            const val TABLE_NAME = "shortcut_and_widget_previews"
            const val COLUMN_COMPONENT = "componentName"
            const val COLUMN_USER = "profileId"
            const val COLUMN_SIZE = "size"
            const val COLUMN_PACKAGE = "packageName"
            const val COLUMN_LAST_UPDATED = "lastUpdated"
            const val COLUMN_VERSION = "version"
            const val COLUMN_PREVIEW_BITMAP = "preview_bitmap"
        }
    }

    internal fun writeToDb(key: WidgetCacheKey, versions: LongArray, preview: Bitmap?) {
        val values = ContentValues()
        values.put(CacheDb.COLUMN_COMPONENT, key.componentName.flattenToShortString())
        values.put(CacheDb.COLUMN_USER, mUserManager.getSerialNumberForUser(key.user))
        values.put(CacheDb.COLUMN_SIZE, key.size)
        values.put(CacheDb.COLUMN_PACKAGE, key.componentName.packageName)
        values.put(CacheDb.COLUMN_VERSION, versions[0])
        values.put(CacheDb.COLUMN_LAST_UPDATED, versions[1])
        values.put(CacheDb.COLUMN_PREVIEW_BITMAP, GraphicsUtils.flattenBitmap(preview!!))
        mDb.insertOrReplace(values)
    }

    fun removePackage(packageName: String, user: UserHandle?) {
        removePackage(packageName, user, mUserManager.getSerialNumberForUser(user))
    }

    private fun removePackage(packageName: String, user: UserHandle?, userSerial: Long) {
        synchronized(mPackageVersions) {
            mPackageVersions.remove(packageName)
        }

        mDb.delete(
            CacheDb.COLUMN_PACKAGE + " = ? AND " + CacheDb.COLUMN_USER + " = ?",
            arrayOf(packageName, userSerial.toString())
        )
    }

    /**
     * Updates the persistent DB:
     *   1. Any preview generated for an old package version is removed
     *   2. Any preview for an absent package is removed
     * This ensures that we remove entries for packages which changed while the launcher was dead.
     *
     * @param packageUser if provided, specifies that list only contains previews for the
     * given package/user, otherwise the list contains all previews
     */
    fun removeObsoletePreviews(list: List<ComponentKey>, packageUser: PackageUserKey?) {
        Preconditions.assertWorkerThread()

        val validPackages = LongSparseArray<HashSet<String>>()

        for (key in list) {
            val userId = mUserManager.getSerialNumberForUser(key.user)
            var packages = validPackages.get(userId)
            if (packages == null) {
                packages = HashSet()
                validPackages.put(userId, packages)
            }
            packages.add(key.componentName.packageName)
        }

        val packagesToDelete = LongSparseArray<HashSet<String>>()
        val passedUserId = if (packageUser == null) 0
        else mUserManager.getSerialNumberForUser(packageUser.mUser)
        var c: Cursor? = null
        try {
            c = mDb.query(
                arrayOf(
                    CacheDb.COLUMN_USER, CacheDb.COLUMN_PACKAGE,
                    CacheDb.COLUMN_LAST_UPDATED, CacheDb.COLUMN_VERSION
                ),
                null, null
            )
            while (c.moveToNext()) {
                val userId = c.getLong(0)
                val pkg = c.getString(1)
                val lastUpdated = c.getLong(2)
                val version = c.getLong(3)

                if (packageUser != null && (pkg != packageUser.mPackageName ||
                            userId != passedUserId)
                ) {
                    // This preview is associated with a different package/user, no need to remove.
                    continue
                }

                var packages = validPackages.get(userId)
                if (packages != null && packages.contains(pkg)) {
                    val versions = getPackageVersion(pkg)
                    if (versions[0] == version && versions[1] == lastUpdated) {
                        // Every thing checks out
                        continue
                    }
                }

                // We need to delete this package.
                packages = packagesToDelete.get(userId)
                if (packages == null) {
                    packages = HashSet()
                    packagesToDelete.put(userId, packages)
                }
                packages.add(pkg)
            }

            for (i in 0 until packagesToDelete.size()) {
                val userId = packagesToDelete.keyAt(i)
                val user = mUserManager.getUserForSerialNumber(userId)
                for (pkg in packagesToDelete.valueAt(i)) {
                    removePackage(pkg, user, userId)
                }
            }
        } catch (e: SQLException) {
            Log.e(TAG, "Error updating widget previews", e)
        } finally {
            c?.close()
        }
    }

    /**
     * Reads the preview bitmap from the DB or null if the preview is not in the DB.
     */
    internal fun readFromDb(
        key: WidgetCacheKey,
        recycle: Bitmap?,
        loadTask: PreviewLoadTask
    ): Bitmap? {
        var cursor: Cursor? = null
        try {
            cursor = mDb.query(
                arrayOf(CacheDb.COLUMN_PREVIEW_BITMAP),
                CacheDb.COLUMN_COMPONENT + " = ? AND " + CacheDb.COLUMN_USER + " = ? AND " +
                        CacheDb.COLUMN_SIZE + " = ?",
                arrayOf(
                    key.componentName.flattenToShortString(),
                    mUserManager.getSerialNumberForUser(key.user).toString(),
                    key.size
                )
            )
            // If cancelled, skip getting the blob and decoding it into a bitmap
            if (loadTask.isCancelled) {
                return null
            }
            if (cursor.moveToNext()) {
                val blob = cursor.getBlob(0)
                val opts = BitmapFactory.Options()
                opts.inBitmap = recycle
                try {
                    if (!loadTask.isCancelled) {
                        return BitmapFactory.decodeByteArray(blob, 0, blob.size, opts)
                    }
                } catch (e: Exception) {
                    return null
                }
            }
        } catch (e: SQLException) {
            Log.w(TAG, "Error loading preview from DB", e)
        } finally {
            cursor?.close()
        }
        return null
    }

    private fun generatePreview(
        launcher: BaseActivity, item: WidgetItem, recycle: Bitmap?,
        previewWidth: Int, previewHeight: Int
    ): Bitmap {
        return if (item.widgetInfo != null) {
            generateWidgetPreview(launcher, item.widgetInfo, previewWidth, recycle, null)
        } else {
            generateShortcutPreview(
                launcher, item.activityInfo!!,
                previewWidth, previewHeight, recycle
            )
        }
    }

    /**
     * Generates the widget preview from either the [com.android.launcher3.compat.AppWidgetManagerCompat]
     * or cache and add badge at the bottom right corner.
     *
     * @param launcher
     * @param info                        information about the widget
     * @param maxPreviewWidth             width of the preview on either workspace or tray
     * @param preview                     bitmap that can be recycled
     * @param preScaledWidthOut           return the width of the returned bitmap
     * @return
     */
    fun generateWidgetPreview(
        launcher: BaseActivity, info: LauncherAppWidgetProviderInfo?,
        maxPreviewWidth: Int, preview: Bitmap?, preScaledWidthOut: IntArray?
    ): Bitmap {
        val widgetInfo = info!!
        var maxWidth = maxPreviewWidth
        var previewBitmap = preview
        // Load the preview image if possible
        if (maxWidth < 0) maxWidth = Int.MAX_VALUE

        var drawable: Drawable? = null
        if (widgetInfo.previewImage != 0) {
            drawable = try {
                widgetInfo.loadPreviewImage(mContext, 0)
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "Error loading widget preview for: " + widgetInfo.provider, e)
                // During OutOfMemoryError, the previous heap stack is not affected. Catching
                // an OOM error here should be safe & not affect other parts of launcher.
                null
            }
            if (drawable != null) {
                drawable = mutateOnMainThread(drawable)
            } else {
                Log.w(
                    TAG, "Can't load widget preview drawable 0x" +
                            Integer.toHexString(widgetInfo.previewImage) + " for provider: " +
                            widgetInfo.provider
                )
            }
        }

        val widgetPreviewExists = drawable != null
        val spanX = widgetInfo.spanX
        val spanY = widgetInfo.spanY

        var previewWidth: Int
        var previewHeight: Int

        if (drawable != null && drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
            previewWidth = drawable.intrinsicWidth
            previewHeight = drawable.intrinsicHeight
        } else {
            val dp = launcher.deviceProfile
            val tileSize = Math.min(dp.cellWidthPx, dp.cellHeightPx)
            previewWidth = tileSize * spanX
            previewHeight = tileSize * spanY
        }

        // Scale to fit width only - let the widget preview be clipped in the
        // vertical dimension
        var scale = 1f
        if (preScaledWidthOut != null) {
            preScaledWidthOut[0] = previewWidth
        }
        if (previewWidth > maxWidth) {
            scale = maxWidth / previewWidth.toFloat()
        }
        if (scale != 1f) {
            previewWidth = Math.max((scale * previewWidth).toInt(), 1)
            previewHeight = Math.max((scale * previewHeight).toInt(), 1)
        }

        // If a bitmap is passed in, we use it; otherwise, we create a bitmap of the right size
        val c = Canvas()
        if (previewBitmap == null) {
            previewBitmap = Bitmap.createBitmap(previewWidth, previewHeight, Config.ARGB_8888)
            c.setBitmap(previewBitmap)
        } else {
            // We use the preview bitmap height to determine where the badge will be drawn in the
            // UI. If its larger than what we need, resize the preview bitmap so that there are
            // no transparent pixels between the preview and the badge.
            if (previewBitmap.height > previewHeight) {
                previewBitmap.reconfigure(previewBitmap.width, previewHeight, previewBitmap.config!!)
            }
            // Reusing bitmap. Clear it.
            c.setBitmap(previewBitmap)
            c.drawColor(0, PorterDuff.Mode.CLEAR)
        }

        // Draw the scaled preview into the final bitmap
        val x = (previewBitmap!!.width - previewWidth) / 2
        if (widgetPreviewExists) {
            drawable!!.setBounds(x, 0, x + previewWidth, previewHeight)
            drawable.draw(c)
        } else {
            val boxRect = drawBoxWithShadow(c, previewWidth, previewHeight)

            // Draw horizontal and vertical lines to represent individual columns.
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.style = Paint.Style.STROKE
            p.strokeWidth = mContext.resources
                .getDimension(R.dimen.widget_preview_cell_divider_width)
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)

            var t = boxRect.left
            var tileSize = boxRect.width() / spanX
            for (i in 1 until spanX) {
                t += tileSize
                c.drawLine(t, 0f, t, previewHeight.toFloat(), p)
            }

            t = boxRect.top
            tileSize = boxRect.height() / spanY
            for (i in 1 until spanY) {
                t += tileSize
                c.drawLine(0f, t, previewWidth.toFloat(), t, p)
            }

            // Draw icon in the center.
            try {
                var icon =
                    mIconCache.getFullResIcon(widgetInfo.provider.packageName, widgetInfo.icon)
                if (icon != null) {
                    val appIconSize = launcher.deviceProfile.iconSizePx
                    val iconSize = Math.min(
                        appIconSize * scale,
                        Math.min(boxRect.width(), boxRect.height())
                    ).toInt()

                    icon = mutateOnMainThread(icon)
                    val hoffset = (previewWidth - iconSize) / 2
                    val yoffset = (previewHeight - iconSize) / 2
                    icon.setBounds(hoffset, yoffset, hoffset + iconSize, yoffset + iconSize)
                    icon.draw(c)
                }
            } catch (e: Resources.NotFoundException) {
            }
            c.setBitmap(null)
        }
        return previewBitmap
    }

    private fun drawBoxWithShadow(c: Canvas, width: Int, height: Int): RectF {
        val res = mContext.resources

        val builder = ShadowGenerator.Builder(Color.WHITE)
        builder.shadowBlur = res.getDimension(R.dimen.widget_preview_shadow_blur)
        builder.radius = res.getDimension(R.dimen.widget_preview_corner_radius)
        builder.keyShadowDistance = res.getDimension(R.dimen.widget_preview_key_shadow_distance)

        builder.bounds.set(
            builder.shadowBlur, builder.shadowBlur,
            width - builder.shadowBlur,
            height - builder.shadowBlur - builder.keyShadowDistance
        )
        builder.drawShadow(c)
        return builder.bounds
    }

    private fun generateShortcutPreview(
        launcher: BaseActivity, info: ShortcutConfigActivityInfo,
        maxWidth: Int, maxHeight: Int, preview: Bitmap?
    ): Bitmap {
        var previewBitmap = preview
        val iconSize = launcher.deviceProfile.allAppsIconSizePx
        val padding = launcher.resources
            .getDimensionPixelSize(R.dimen.widget_preview_shortcut_padding)

        val size = iconSize + 2 * padding
        if (maxHeight < size || maxWidth < size) {
            throw RuntimeException("Max size is too small for preview")
        }
        val c = Canvas()
        if (previewBitmap == null || previewBitmap.width < size || previewBitmap.height < size) {
            previewBitmap = Bitmap.createBitmap(size, size, Config.ARGB_8888)
            c.setBitmap(previewBitmap)
        } else {
            if (previewBitmap.width > size || previewBitmap.height > size) {
                previewBitmap.reconfigure(size, size, previewBitmap.config!!)
            }

            // Reusing bitmap. Clear it.
            c.setBitmap(previewBitmap)
            c.drawColor(0, PorterDuff.Mode.CLEAR)
        }
        val boxRect = drawBoxWithShadow(c, size, size)

        val li = LauncherIcons.obtain(mContext)
        val icon = li.createBadgedIconBitmap(
            mutateOnMainThread(info.getFullResIcon(mIconCache)!!),
            Process.myUserHandle(), 0
        ).icon!!
        li.recycle()

        val src = Rect(0, 0, icon.width, icon.height)
        boxRect.set(0f, 0f, iconSize.toFloat(), iconSize.toFloat())
        boxRect.offset(padding.toFloat(), padding.toFloat())
        c.drawBitmap(
            icon, src, boxRect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )
        c.setBitmap(null)
        return previewBitmap!!
    }

    private fun mutateOnMainThread(drawable: Drawable): Drawable {
        try {
            return MAIN_EXECUTOR.submit<Drawable> { drawable.mutate() }.get()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw RuntimeException(e)
        } catch (e: ExecutionException) {
            throw RuntimeException(e)
        }
    }

    /**
     * @return an array of containing versionCode and lastUpdatedTime for the package.
     */
    internal fun getPackageVersion(packageName: String): LongArray {
        synchronized(mPackageVersions) {
            var versions = mPackageVersions[packageName]
            if (versions == null) {
                versions = LongArray(2)
                try {
                    val info = mContext.packageManager.getPackageInfo(
                        packageName,
                        PackageManager.MATCH_UNINSTALLED_PACKAGES
                    )
                    versions[0] = info.longVersionCode
                    versions[1] = info.lastUpdateTime
                } catch (e: NameNotFoundException) {
                    Log.e(TAG, "PackageInfo not found", e)
                }
                mPackageVersions[packageName] = versions
            }
            return versions
        }
    }

    inner class PreviewLoadTask internal constructor(
        internal val mKey: WidgetCacheKey,
        private val mInfo: WidgetItem,
        private val mPreviewWidth: Int,
        private val mPreviewHeight: Int,
        private val mCaller: WidgetCell
    ) : Runnable, CancellationSignal.OnCancelListener {

        private val mActivity: BaseActivity = BaseActivity.fromContext(mCaller.context)
        internal var mVersions: LongArray? = null
        internal var mBitmapToRecycle: Bitmap? = null

        @Volatile
        var isCancelled = false
            private set

        init {
            if (DEBUG) {
                Log.d(
                    TAG, String.format(
                        "%s, %s, %d, %d",
                        mKey, mInfo, mPreviewHeight, mPreviewWidth
                    )
                )
            }
        }

        override fun run() {
            val result = loadPreview()
            MAIN_EXECUTOR.execute {
                if (isCancelled) {
                    onCancelled(result)
                } else {
                    onPostExecute(result)
                }
            }
        }

        @WorkerThread
        private fun loadPreview(): Bitmap? {
            var unusedBitmap: Bitmap? = null

            // If already cancelled before this gets to run in the background, then return early
            if (isCancelled) {
                return null
            }
            synchronized(mUnusedBitmaps) {
                // Check if we can re-use a bitmap
                for (candidate in mUnusedBitmaps) {
                    if (candidate != null && candidate.isMutable &&
                        candidate.width == mPreviewWidth &&
                        candidate.height == mPreviewHeight
                    ) {
                        unusedBitmap = candidate
                        mUnusedBitmaps.remove(candidate)
                        break
                    }
                }
            }

            // creating a bitmap is expensive. Do not do this inside synchronized block.
            if (unusedBitmap == null) {
                unusedBitmap =
                    Bitmap.createBitmap(mPreviewWidth, mPreviewHeight, Config.ARGB_8888)
            }
            // If cancelled now, don't bother reading the preview from the DB
            if (isCancelled) {
                return unusedBitmap
            }
            var preview = readFromDb(mKey, unusedBitmap, this)
            // Only consider generating the preview if we have not cancelled the task already
            if (!isCancelled && preview == null) {
                // Fetch the version info before we generate the preview, so that, in-case the
                // app was updated while we are generating the preview, we use the old version info,
                // which would gets re-written next time.
                val persistable = mInfo.activityInfo == null || mInfo.activityInfo.isPersistable
                mVersions = if (persistable)
                    getPackageVersion(mKey.componentName.packageName)
                else null

                // it's not in the db... we need to generate it
                preview = generatePreview(
                    mActivity, mInfo, unusedBitmap, mPreviewWidth, mPreviewHeight
                )
            }
            return preview
        }

        private fun onPostExecute(preview: Bitmap?) {
            mCaller.applyPreview(preview)

            // Write the generated preview to the DB in the worker thread
            val versions = mVersions
            if (versions != null) {
                MODEL_EXECUTOR.post {
                    if (!isCancelled) {
                        // If we are still using this preview, then write it to the DB and then
                        // let the normal clear mechanism recycle the bitmap
                        writeToDb(mKey, versions, preview)
                        mBitmapToRecycle = preview
                    } else {
                        // If we've already cancelled, then skip writing the bitmap to the DB
                        // and manually add the bitmap back to the recycled set
                        synchronized(mUnusedBitmaps) {
                            mUnusedBitmaps.add(preview!!)
                        }
                    }
                }
            } else {
                // If we don't need to write to disk, then ensure the preview gets recycled by
                // the normal clear mechanism
                mBitmapToRecycle = preview
            }
        }

        private fun onCancelled(preview: Bitmap?) {
            // If we've cancelled while the task is running, then can return the bitmap to the
            // recycled set immediately. Otherwise, it will be recycled after the preview is written
            // to disk.
            if (preview != null) {
                MODEL_EXECUTOR.post {
                    synchronized(mUnusedBitmaps) {
                        mUnusedBitmaps.add(preview)
                    }
                }
            }
        }

        override fun onCancel() {
            isCancelled = true

            // This only handles the case where the PreviewLoadTask is cancelled after the task has
            // successfully completed (including having written to disk when necessary).  In the
            // other cases where it is cancelled while the task is running, it will be cleaned up
            // in the tasks's onCancelled() call, and if cancelled while the task is writing to
            // disk, it will be cancelled in the task's onPostExecute() call.
            if (mBitmapToRecycle != null) {
                MODEL_EXECUTOR.post {
                    synchronized(mUnusedBitmaps) {
                        mBitmapToRecycle?.let { mUnusedBitmaps.add(it) }
                    }
                    mBitmapToRecycle = null
                }
            }
        }
    }

    internal class WidgetCacheKey(
        componentName: ComponentName,
        user: UserHandle,
        @JvmField val size: String
    ) : ComponentKey(componentName, user) {

        override fun hashCode(): Int {
            return super.hashCode() xor size.hashCode()
        }

        override fun equals(other: Any?): Boolean {
            return super.equals(other) && (other as WidgetCacheKey).size == size
        }
    }

    companion object {
        private const val TAG = "WidgetPreviewLoader"
        private const val DEBUG = false
    }
}
