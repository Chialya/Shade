/*
 * Copyright (C) 2018 The Android Open Source Project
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

package com.android.launcher3.icons.cache

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.NameNotFoundException
import android.content.res.Resources
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.LocaleList
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.text.TextUtils
import android.util.Log
import com.android.launcher3.icons.BaseIconFactory
import com.android.launcher3.icons.BaseIconFactory.Companion.getFullResDefaultActivityIcon
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.icons.BitmapInfo.Companion.LOW_RES_ICON
import com.android.launcher3.icons.BitmapRenderer
import com.android.launcher3.icons.GraphicsUtils
import com.android.launcher3.icons.GraphicsUtils.setColorAlphaBound
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.SQLiteCacheHelper
import java.util.function.Supplier

abstract class BaseIconCache(
    context: Context,
    private val mDbFileName: String?,
    private val mBgLooper: Looper,
    iconDpi: Int,
    iconPixelSize: Int,
    inMemoryCache: Boolean
) {

    open class CacheEntry : BitmapInfo() {
        @JvmField
        var title: CharSequence? = ""

        @JvmField
        var contentDescription: CharSequence? = ""
    }

    private val mDefaultIcons = HashMap<UserHandle, BitmapInfo>()

    @JvmField
    protected val mContext: Context = context

    @JvmField
    protected val mPackageManager: PackageManager = context.packageManager

    private val mCache: MutableMap<ComponentKey, CacheEntry>

    @JvmField
    protected val mWorkerHandler: Handler = Handler(mBgLooper)

    @JvmField
    protected var mIconDpi: Int = 0

    @JvmField
    protected var mIconDb: IconDB

    @JvmField
    protected var mLocaleList: LocaleList = LocaleList.getEmptyLocaleList()

    @JvmField
    protected var mSystemState: String = ""

    private val mDecodeOptions: BitmapFactory.Options?

    init {
        mCache = if (inMemoryCache) {
            HashMap(INITIAL_ICON_CACHE_CAPACITY)
        } else {
            // Use a dummy cache
            object : AbstractMutableMap<ComponentKey, CacheEntry>() {
                override val entries: MutableSet<MutableMap.MutableEntry<ComponentKey, CacheEntry>>
                    get() = HashSet()

                override fun put(key: ComponentKey, value: CacheEntry): CacheEntry = value
            }
        }

        @Suppress("KotlinConstantConditions")
        mDecodeOptions = if (BitmapRenderer.USE_HARDWARE_BITMAP) {
            BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.HARDWARE }
        } else {
            null
        }

        updateSystemState()
        mIconDpi = iconDpi
        mIconDb = IconDB(context, mDbFileName, iconPixelSize)
    }

    /**
     * Returns the persistable serial number for `user`. Subclass should implement proper
     * caching strategy to avoid making binder call every time.
     */
    protected abstract fun getSerialNumberForUser(user: UserHandle): Long

    /**
     * Return true if the given app is an instant app and should be badged appropriately.
     */
    protected abstract fun isInstantApp(info: ApplicationInfo): Boolean

    /**
     * Opens and returns an icon factory. The factory is recycled by the caller.
     */
    protected abstract fun getIconFactory(): BaseIconFactory

    // Access for IconCacheUpdateHandler (Kotlin "protected" is not visible inside the package).
    internal val workerHandler: Handler get() = mWorkerHandler
    internal val packageManager: PackageManager get() = mPackageManager
    internal val iconDb: IconDB get() = mIconDb
    internal fun serialNumberForUser(user: UserHandle): Long = getSerialNumberForUser(user)
    internal fun iconSystemState(packageName: String): String = getIconSystemState(packageName)
    internal fun <T> addToDBAndMemCache(
        `object`: T, cachingLogic: CachingLogic<T>,
        info: PackageInfo, userSerial: Long, replaceExisting: Boolean
    ) = addIconToDBAndMemCache(`object`, cachingLogic, info, userSerial, replaceExisting)

    // getUserBadgedLabel returns the label unchanged for the main user, so a missing label stays null.
    private fun badgedLabel(label: CharSequence?, user: UserHandle): CharSequence? =
        if (label == null) null else mPackageManager.getUserBadgedLabel(label, user)

    fun updateIconParams(iconDpi: Int, iconPixelSize: Int) {
        mWorkerHandler.post { updateIconParamsBg(iconDpi, iconPixelSize) }
    }

    @Synchronized
    private fun updateIconParamsBg(iconDpi: Int, iconPixelSize: Int) {
        mIconDpi = iconDpi
        mDefaultIcons.clear()
        mIconDb.clear()
        mIconDb.close()
        mIconDb = IconDB(mContext, mDbFileName, iconPixelSize)
        mCache.clear()
    }

    private fun getFullResIcon(resources: Resources?, iconId: Int): Drawable? {
        if (resources != null && iconId != 0) {
            try {
                return resources.getDrawableForDensity(iconId, mIconDpi, null)
            } catch (e: Resources.NotFoundException) {
            }
        }
        return getFullResDefaultActivityIcon(mIconDpi)
    }

    fun getFullResIcon(packageName: String, iconId: Int): Drawable? {
        try {
            return getFullResIcon(mPackageManager.getResourcesForApplication(packageName), iconId)
        } catch (e: NameNotFoundException) {
        }
        return getFullResDefaultActivityIcon(mIconDpi)
    }

    fun getFullResIcon(info: ActivityInfo): Drawable? {
        try {
            return getFullResIcon(mPackageManager.getResourcesForApplication(info.applicationInfo),
                    info.iconResource)
        } catch (e: NameNotFoundException) {
        }
        return getFullResDefaultActivityIcon(mIconDpi)
    }

    private fun makeDefaultIcon(user: UserHandle): BitmapInfo {
        getIconFactory().use { li -> return li.makeDefaultIcon(user) }
    }

    /**
     * Remove any records for the supplied ComponentName.
     */
    @Synchronized
    fun remove(componentName: ComponentName, user: UserHandle) {
        mCache.remove(ComponentKey(componentName, user))
    }

    /**
     * Remove any records for the supplied package name from memory.
     */
    private fun removeFromMemCacheLocked(packageName: String, user: UserHandle) {
        val forDeletion = HashSet<ComponentKey>()
        for (key in mCache.keys) {
            if (key.componentName.packageName == packageName && key.user == user) {
                forDeletion.add(key)
            }
        }
        for (condemned in forDeletion) {
            mCache.remove(condemned)
        }
    }

    /**
     * Removes the entries related to the given package in memory and persistent DB.
     */
    @Synchronized
    fun removeIconsForPkg(packageName: String, user: UserHandle) {
        removeFromMemCacheLocked(packageName, user)
        val userSerial = getSerialNumberForUser(user)
        mIconDb.delete(
                IconDB.COLUMN_COMPONENT + " LIKE ? AND " + IconDB.COLUMN_USER + " = ?",
                arrayOf("$packageName/%", userSerial.toString()))
    }

    fun getUpdateHandler(): IconCacheUpdateHandler {
        updateSystemState()
        return IconCacheUpdateHandler(this)
    }

    /**
     * Refreshes the system state definition used to check the validity of the cache. It
     * incorporates all the properties that can affect the cache like the list of enabled locale
     * and system-version.
     */
    private fun updateSystemState() {
        mLocaleList = mContext.resources.configuration.locales
        mSystemState = mLocaleList.toLanguageTags() + "," + Build.VERSION.SDK_INT
    }

    protected open fun getIconSystemState(packageName: String): String = mSystemState

    /**
     * Adds an entry into the DB and the in-memory cache.
     * @param replaceExisting if true, it will recreate the bitmap even if it already exists in
     *                        the memory. This is useful then the previous bitmap was created using
     *                        old data.
     */
    @Synchronized
    protected fun <T> addIconToDBAndMemCache(
        `object`: T, cachingLogic: CachingLogic<T>,
        info: PackageInfo, userSerial: Long, replaceExisting: Boolean
    ) {
        val user = cachingLogic.getUser(`object`)
        val componentName = cachingLogic.getComponent(`object`)

        val key = ComponentKey(componentName, user)
        var entry: CacheEntry? = null
        if (!replaceExisting) {
            entry = mCache[key]
            // We can't reuse the entry if the high-res icon is not present.
            if (entry == null || entry.icon == null || entry.isLowRes()) {
                entry = null
            }
        }
        if (entry == null) {
            entry = CacheEntry()
            cachingLogic.loadIcon(mContext, `object`, entry)
        }
        // Icon can't be loaded from cachingLogic, which implies alternative icon was loaded
        // (e.g. fallback icon, default icon). So we drop here since there's no point in caching
        // an empty entry.
        if (entry.icon == null) return
        entry.title = cachingLogic.getLabel(`object`)
        entry.contentDescription = badgedLabel(entry.title, user)
        if (cachingLogic.addToMemCache()) mCache[key] = entry

        val values = newContentValues(entry, entry.title!!.toString(),
                componentName.packageName, cachingLogic.getKeywords(`object`, mLocaleList))
        addIconToDB(values, componentName, info, userSerial)
    }

    /**
     * Updates `values` to contain versioning information and adds it to the DB.
     * @param values [ContentValues] containing icon & title
     */
    private fun addIconToDB(
        values: ContentValues, key: ComponentName,
        info: PackageInfo, userSerial: Long
    ) {
        values.put(IconDB.COLUMN_COMPONENT, key.flattenToString())
        values.put(IconDB.COLUMN_USER, userSerial)
        values.put(IconDB.COLUMN_LAST_UPDATED, info.lastUpdateTime)
        values.put(IconDB.COLUMN_VERSION, info.longVersionCode)
        mIconDb.insertOrReplace(values)
    }

    @Synchronized
    fun getDefaultIcon(user: UserHandle): BitmapInfo {
        if (!mDefaultIcons.containsKey(user)) {
            mDefaultIcons[user] = makeDefaultIcon(user)
        }
        return mDefaultIcons[user]!!
    }

    fun isDefaultIcon(icon: Bitmap?, user: UserHandle): Boolean {
        return getDefaultIcon(user).icon === icon
    }

    /**
     * Retrieves the entry from the cache. If the entry is not present, it creates a new entry.
     * This method is not thread safe, it must be called from a synchronized method.
     */
    protected fun <T> cacheLocked(
        componentName: ComponentName, user: UserHandle,
        infoProvider: Supplier<T>, cachingLogic: CachingLogic<T>,
        usePackageIcon: Boolean, useLowResIcon: Boolean
    ): CacheEntry {
        assertWorkerThread()
        val cacheKey = ComponentKey(componentName, user)
        var entry = mCache[cacheKey]
        if (entry == null || (entry.isLowRes() && !useLowResIcon)) {
            entry = CacheEntry()
            if (cachingLogic.addToMemCache()) {
                mCache[cacheKey] = entry
            }

            // Check the DB first.
            var obj: T? = null
            var providerFetchedOnce = false

            if (!getEntryFromDB(cacheKey, entry, useLowResIcon)) {
                obj = infoProvider.get()
                providerFetchedOnce = true

                if (obj != null) {
                    cachingLogic.loadIcon(mContext, obj, entry)
                } else {
                    if (usePackageIcon) {
                        val packageEntry = getEntryForPackageLocked(
                                componentName.packageName, user, false)
                        if (DEBUG) Log.d(TAG, "using package default icon for " +
                                componentName.toShortString())
                        packageEntry.applyTo(entry)
                        entry.title = packageEntry.title
                        entry.contentDescription = packageEntry.contentDescription
                    }
                    if (entry.icon == null) {
                        if (DEBUG) Log.d(TAG, "using default icon for " +
                                componentName.toShortString())
                        getDefaultIcon(user).applyTo(entry)
                    }
                }
            }

            if (TextUtils.isEmpty(entry.title)) {
                if (obj == null && !providerFetchedOnce) {
                    obj = infoProvider.get()
                    providerFetchedOnce = true
                }
                if (obj != null) {
                    entry.title = cachingLogic.getLabel(obj)
                    entry.contentDescription =
                        badgedLabel(entry.title, user)
                }
            }
        }
        return entry
    }

    @Synchronized
    fun clear() {
        assertWorkerThread()
        mIconDb.clear()
    }

    /**
     * Adds a default package entry in the cache. This entry is not persisted and will be removed
     * when the cache is flushed.
     */
    @Synchronized
    fun cachePackageInstallInfo(
        packageName: String, user: UserHandle,
        icon: Bitmap?, title: CharSequence?
    ) {
        removeFromMemCacheLocked(packageName, user)

        val cacheKey = getPackageKey(packageName, user)
        // For icon caching, do not go through DB. Just update the in-memory entry.
        val entry = mCache[cacheKey] ?: CacheEntry()
        if (!TextUtils.isEmpty(title)) {
            entry.title = title
        }
        if (icon != null) {
            val li = getIconFactory()
            li.createIconBitmap(icon).applyTo(entry)
            li.close()
        }
        if (!TextUtils.isEmpty(title) && entry.icon != null) {
            mCache[cacheKey] = entry
        }
    }

    /**
     * Gets an entry for the package, which can be used as a fallback entry for various components.
     * This method is not thread safe, it must be called from a synchronized method.
     */
    protected fun getEntryForPackageLocked(
        packageName: String, user: UserHandle,
        useLowResIcon: Boolean
    ): CacheEntry {
        assertWorkerThread()
        val cacheKey = getPackageKey(packageName, user)
        var entry = mCache[cacheKey]

        if (entry == null || (entry.isLowRes() && !useLowResIcon)) {
            entry = CacheEntry()
            var entryUpdated = true

            // Check the DB first.
            if (!getEntryFromDB(cacheKey, entry, useLowResIcon)) {
                try {
                    val flags = if (Process.myUserHandle() == user) 0 else
                        PackageManager.MATCH_UNINSTALLED_PACKAGES
                    val info = mPackageManager.getPackageInfo(packageName, flags)
                    val appInfo = info.applicationInfo
                        ?: throw NameNotFoundException("ApplicationInfo is null")

                    val li = getIconFactory()
                    // Load the full res icon for the application, but if useLowResIcon is set, then
                    // only keep the low resolution icon instead of the larger full-sized icon
                    val iconInfo = li.createBadgedIconBitmap(
                            appInfo.loadIcon(mPackageManager), user, appInfo.targetSdkVersion,
                            isInstantApp(appInfo))
                    li.close()

                    entry.title = appInfo.loadLabel(mPackageManager)
                    entry.contentDescription =
                        badgedLabel(entry.title, user)
                    entry.icon = if (useLowResIcon) LOW_RES_ICON else iconInfo.icon
                    entry.color = iconInfo.color

                    // Add the icon in the DB here, since these do not get written during
                    // package updates.
                    val values = newContentValues(
                            iconInfo, entry.title.toString(), packageName, null)
                    addIconToDB(values, cacheKey.componentName, info, getSerialNumberForUser(user))
                } catch (e: NameNotFoundException) {
                    if (DEBUG) Log.d(TAG, "Application not installed $packageName")
                    entryUpdated = false
                }
            }

            // Only add a filled-out entry to the cache
            if (entryUpdated) {
                mCache[cacheKey] = entry
            }
        }
        return entry
    }

    private fun getEntryFromDB(cacheKey: ComponentKey, entry: CacheEntry, lowRes: Boolean): Boolean {
        var c: Cursor? = null
        try {
            c = mIconDb.query(
                    if (lowRes) IconDB.COLUMNS_LOW_RES else IconDB.COLUMNS_HIGH_RES,
                    IconDB.COLUMN_COMPONENT + " = ? AND " + IconDB.COLUMN_USER + " = ?",
                    arrayOf(
                            cacheKey.componentName.flattenToString(),
                            getSerialNumberForUser(cacheKey.user).toString()))
            if (c.moveToNext()) {
                // Set the alpha to be 255, so that we never have a wrong color
                entry.color = setColorAlphaBound(c.getInt(0), 255)
                val title: String? = c.getString(1)
                if (title == null) {
                    entry.title = ""
                    entry.contentDescription = ""
                } else {
                    entry.title = title
                    entry.contentDescription = mPackageManager.getUserBadgedLabel(
                            title, cacheKey.user)
                }

                if (lowRes) {
                    entry.icon = LOW_RES_ICON
                } else {
                    val data = c.getBlob(2)
                    try {
                        entry.icon = BitmapFactory.decodeByteArray(data, 0, data.size,
                                mDecodeOptions)
                    } catch (e: Exception) {
                    }
                }
                return true
            }
        } catch (e: SQLiteException) {
            Log.d(TAG, "Error reading icon cache", e)
        } finally {
            c?.close()
        }
        return false
    }

    /**
     * Returns a cursor for an arbitrary query to the cache db
     */
    @Synchronized
    fun queryCacheDb(
        columns: Array<String>?, selection: String?,
        selectionArgs: Array<String>?
    ): Cursor {
        return mIconDb.query(columns, selection, selectionArgs)
    }

    /**
     * Cache class to store the actual entries on disk
     */
    class IconDB(context: Context, dbFileName: String?, iconPixelSize: Int) :
        SQLiteCacheHelper(context, dbFileName, (RELEASE_VERSION shl 16) + iconPixelSize, TABLE_NAME) {

        override fun onCreateTable(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_NAME + " (" +
                    COLUMN_COMPONENT + " TEXT NOT NULL, " +
                    COLUMN_USER + " INTEGER NOT NULL, " +
                    COLUMN_LAST_UPDATED + " INTEGER NOT NULL DEFAULT 0, " +
                    COLUMN_VERSION + " INTEGER NOT NULL DEFAULT 0, " +
                    COLUMN_ICON + " BLOB, " +
                    COLUMN_ICON_COLOR + " INTEGER NOT NULL DEFAULT 0, " +
                    COLUMN_LABEL + " TEXT, " +
                    COLUMN_SYSTEM_STATE + " TEXT, " +
                    COLUMN_KEYWORDS + " TEXT, " +
                    "PRIMARY KEY (" + COLUMN_COMPONENT + ", " + COLUMN_USER + ") " +
                    ");")
        }

        companion object {
            private const val RELEASE_VERSION = 27

            const val TABLE_NAME = "icons"
            const val COLUMN_ROWID = "rowid"
            const val COLUMN_COMPONENT = "componentName"
            const val COLUMN_USER = "profileId"
            const val COLUMN_LAST_UPDATED = "lastUpdated"
            const val COLUMN_VERSION = "version"
            const val COLUMN_ICON = "icon"
            const val COLUMN_ICON_COLOR = "icon_color"
            const val COLUMN_LABEL = "label"
            const val COLUMN_SYSTEM_STATE = "system_state"
            const val COLUMN_KEYWORDS = "keywords"

            @JvmField
            val COLUMNS_HIGH_RES = arrayOf(COLUMN_ICON_COLOR, COLUMN_LABEL, COLUMN_ICON)

            @JvmField
            val COLUMNS_LOW_RES = arrayOf(COLUMN_ICON_COLOR, COLUMN_LABEL)
        }
    }

    private fun newContentValues(
        bitmapInfo: BitmapInfo, label: String,
        packageName: String, keywords: String?
    ): ContentValues {
        val values = ContentValues()
        values.put(IconDB.COLUMN_ICON,
                if (bitmapInfo.isLowRes()) null else GraphicsUtils.flattenBitmap(bitmapInfo.icon!!))
        values.put(IconDB.COLUMN_ICON_COLOR, bitmapInfo.color)
        values.put(IconDB.COLUMN_LABEL, label)
        values.put(IconDB.COLUMN_SYSTEM_STATE, getIconSystemState(packageName))
        values.put(IconDB.COLUMN_KEYWORDS, keywords)
        return values
    }

    private fun assertWorkerThread() {
        if (Looper.myLooper() != mBgLooper) {
            throw IllegalStateException("Cache accessed on wrong thread " + Looper.myLooper())
        }
    }

    companion object {
        private const val TAG = "BaseIconCache"
        private const val DEBUG = false

        private const val INITIAL_ICON_CACHE_CAPACITY = 50

        // Empty class name is used for storing package default entry.
        const val EMPTY_CLASS_NAME = "."

        private fun getPackageKey(packageName: String, user: UserHandle): ComponentKey {
            val cn = ComponentName(packageName, packageName + EMPTY_CLASS_NAME)
            return ComponentKey(cn, user)
        }
    }
}
