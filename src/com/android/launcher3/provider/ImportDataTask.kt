/*
 * Copyright (C) 2016 The Android Open Source Project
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

package com.android.launcher3.provider

import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Process
import android.text.TextUtils
import android.util.ArrayMap
import android.util.SparseBooleanArray
import com.android.launcher3.AutoInstallsLayout.LayoutParserCallback
import com.android.launcher3.DefaultLayoutParser
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherAppWidgetInfo
import com.android.launcher3.LauncherProvider
import com.android.launcher3.LauncherSettings
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.LauncherSettings.Settings
import com.android.launcher3.Utilities.getDevicePrefs
import com.android.launcher3.Workspace
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.config.FeatureFlags
import com.android.launcher3.logging.FileLog
import com.android.launcher3.model.GridSizeMigrationTask
import com.android.launcher3.util.IntArray
import com.android.launcher3.util.IntSparseArrayMap
import com.android.launcher3.util.PackageManagerHelper
import java.net.URISyntaxException
import kotlin.math.max

/**
 * Utility class to import data from another Launcher which is based on Launcher3 schema.
 */
class ImportDataTask private constructor(
    private val mContext: Context,
    sourceAuthority: String
) {

    private val mOtherFavoritesUri: Uri =
        Uri.parse("content://" + sourceAuthority + "/" + Favorites.TABLE_NAME)

    private var mHotseatSize = 0
    private var mMaxGridSizeX = 0
    private var mMaxGridSizeY = 0

    @Throws(Exception::class)
    fun importWorkspace(): Boolean {
        FileLog.d(TAG, "Importing DB from $mOtherFavoritesUri")

        mHotseatSize = 0
        mMaxGridSizeX = 0
        mMaxGridSizeY = 0
        importWorkspaceItems()
        GridSizeMigrationTask.markForMigration(mContext, mMaxGridSizeX, mMaxGridSizeY, mHotseatSize)

        // Create empty DB flag.
        LauncherSettings.Settings.call(
            mContext.contentResolver,
            LauncherSettings.Settings.METHOD_CLEAR_EMPTY_DB_FLAG
        )
        return true
    }

    /**
     * 1) Imports all the workspace entries from the source provider.
     * 2) For home screen entries, maps the screen id based on {@param screenIdMap}
     * 3) In the end fills any holes in hotseat with items from default hotseat layout.
     */
    @Throws(Exception::class)
    private fun importWorkspaceItems() {
        val profileId = UserManagerCompat.getInstance(mContext)
            .getSerialNumberForUser(Process.myUserHandle()).toString()

        val createEmptyRowOnFirstScreen: Boolean
        if (FeatureFlags.QSB_ON_FIRST_SCREEN) {
            mContext.contentResolver.query(
                mOtherFavoritesUri, null,
                // get items on the first row of the first screen (min screen id)
                "profileId = ? AND container = -100 AND cellY = 0 AND screen = " +
                        "(SELECT MIN(screen) FROM favorites WHERE container = -100)",
                arrayOf(profileId),
                null
            )!!.use { c ->
                // First row of first screen is not empty
                createEmptyRowOnFirstScreen = c.moveToNext()
            }
        } else {
            createEmptyRowOnFirstScreen = false
        }

        val insertOperations = ArrayList<ContentProviderOperation>(BATCH_INSERT_SIZE)

        // Set of package names present in hotseat
        val hotseatTargetApps = HashSet<String?>()
        var maxId = 0

        // Number of imported items on workspace and hotseat
        var totalItemsOnWorkspace = 0

        mContext.contentResolver
            .query(
                mOtherFavoritesUri, null,
                // Only migrate the primary user
                Favorites.PROFILE_ID + " = ?", arrayOf(profileId),
                // Get the items sorted by container, so that the folders are loaded
                // before the corresponding items.
                Favorites.CONTAINER + " , " + Favorites.SCREEN
            )!!.use { c ->

                // various columns we expect to exist.
                val idIndex = c.getColumnIndexOrThrow(Favorites._ID)
                val intentIndex = c.getColumnIndexOrThrow(Favorites.INTENT)
                val titleIndex = c.getColumnIndexOrThrow(Favorites.TITLE)
                val containerIndex = c.getColumnIndexOrThrow(Favorites.CONTAINER)
                val itemTypeIndex = c.getColumnIndexOrThrow(Favorites.ITEM_TYPE)
                val widgetProviderIndex = c.getColumnIndexOrThrow(Favorites.APPWIDGET_PROVIDER)
                val screenIndex = c.getColumnIndexOrThrow(Favorites.SCREEN)
                val cellXIndex = c.getColumnIndexOrThrow(Favorites.CELLX)
                val cellYIndex = c.getColumnIndexOrThrow(Favorites.CELLY)
                val spanXIndex = c.getColumnIndexOrThrow(Favorites.SPANX)
                val spanYIndex = c.getColumnIndexOrThrow(Favorites.SPANY)
                val rankIndex = c.getColumnIndexOrThrow(Favorites.RANK)
                val iconIndex = c.getColumnIndexOrThrow(Favorites.ICON)
                val iconPackageIndex = c.getColumnIndexOrThrow(Favorites.ICON_PACKAGE)
                val iconResourceIndex = c.getColumnIndexOrThrow(Favorites.ICON_RESOURCE)

                val mValidFolders = SparseBooleanArray()
                val values = ContentValues()

                var firstScreenId: Int? = null
                while (c.moveToNext()) {
                    values.clear()
                    val id = c.getInt(idIndex)
                    maxId = max(maxId, id)
                    var type = c.getInt(itemTypeIndex)
                    val container = c.getInt(containerIndex)

                    var screen = c.getInt(screenIndex)

                    val cellX = c.getInt(cellXIndex)
                    var cellY = c.getInt(cellYIndex)
                    val spanX = c.getInt(spanXIndex)
                    val spanY = c.getInt(spanYIndex)

                    when (container) {
                        Favorites.CONTAINER_DESKTOP -> {
                            if (screen < Workspace.FIRST_SCREEN_ID) {
                                FileLog.d(
                                    TAG, String.format(
                                        "Skipping item %d, type %d not on a valid screen %d",
                                        id, type, screen
                                    )
                                )
                                continue
                            }
                            if (firstScreenId == null) {
                                firstScreenId = screen
                            }
                            // Reset the screen to 0-index value
                            if (createEmptyRowOnFirstScreen && firstScreenId == screen) {
                                // Shift items by 1.
                                cellY++
                                // Change the screen id to first screen
                                screen = Workspace.FIRST_SCREEN_ID
                            }

                            mMaxGridSizeX = max(mMaxGridSizeX, cellX + spanX)
                            mMaxGridSizeY = max(mMaxGridSizeY, cellY + spanY)
                        }
                        Favorites.CONTAINER_HOTSEAT -> {
                            mHotseatSize = max(mHotseatSize, screen + 1)
                        }
                        else -> if (!mValidFolders.get(container)) {
                            FileLog.d(
                                TAG,
                                String.format(
                                    "Skipping item %d, type %d not in a valid folder %d",
                                    id, type, container
                                )
                            )
                            continue
                        }
                    }

                    var intent: Intent? = null
                    when (type) {
                        Favorites.ITEM_TYPE_FOLDER -> {
                            mValidFolders.put(id, true)
                            // Use a empty intent to indicate a folder.
                            intent = Intent()
                        }
                        Favorites.ITEM_TYPE_APPWIDGET -> {
                            values.put(
                                Favorites.RESTORED,
                                LauncherAppWidgetInfo.FLAG_ID_NOT_VALID or
                                        LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY or
                                        LauncherAppWidgetInfo.FLAG_UI_NOT_READY
                            )
                            values.put(Favorites.APPWIDGET_PROVIDER, c.getString(widgetProviderIndex))
                        }
                        Favorites.ITEM_TYPE_SHORTCUT, Favorites.ITEM_TYPE_APPLICATION -> {
                            val parsed = Intent.parseUri(c.getString(intentIndex), 0)
                            intent = parsed
                            if (PackageManagerHelper.isLauncherAppTarget(parsed)) {
                                type = Favorites.ITEM_TYPE_APPLICATION
                            } else {
                                values.put(Favorites.ICON_PACKAGE, c.getString(iconPackageIndex))
                                values.put(Favorites.ICON_RESOURCE, c.getString(iconResourceIndex))
                            }
                            values.put(Favorites.ICON, c.getBlob(iconIndex))
                            values.put(Favorites.INTENT, parsed.toUri(0))
                            values.put(Favorites.RANK, c.getInt(rankIndex))

                            values.put(Favorites.RESTORED, 1)
                        }
                        else -> {
                            FileLog.d(
                                TAG,
                                String.format("Skipping item %d, not a valid type %d", id, type)
                            )
                            continue
                        }
                    }

                    if (container == Favorites.CONTAINER_HOTSEAT) {
                        if (intent == null) {
                            FileLog.d(
                                TAG,
                                String.format("Skipping item %d, null intent on hotseat", id)
                            )
                            continue
                        }
                        if (intent.component != null) {
                            intent.setPackage(intent.component!!.packageName)
                        }
                        hotseatTargetApps.add(getPackage(intent))
                    }

                    values.put(Favorites._ID, id)
                    values.put(Favorites.ITEM_TYPE, type)
                    values.put(Favorites.CONTAINER, container)
                    values.put(Favorites.SCREEN, screen)
                    values.put(Favorites.CELLX, cellX)
                    values.put(Favorites.CELLY, cellY)
                    values.put(Favorites.SPANX, spanX)
                    values.put(Favorites.SPANY, spanY)
                    values.put(Favorites.TITLE, c.getString(titleIndex))
                    insertOperations.add(
                        ContentProviderOperation
                            .newInsert(Favorites.CONTENT_URI).withValues(values).build()
                    )
                    if (container < 0) {
                        totalItemsOnWorkspace++
                    }

                    if (insertOperations.size >= BATCH_INSERT_SIZE) {
                        mContext.contentResolver.applyBatch(
                            LauncherProvider.AUTHORITY,
                            insertOperations
                        )
                        insertOperations.clear()
                    }
                }
            }
        FileLog.d(TAG, "$totalItemsOnWorkspace items imported from external source")
        if (totalItemsOnWorkspace < MIN_ITEM_COUNT_FOR_SUCCESSFUL_MIGRATION) {
            throw Exception("Insufficient data")
        }
        if (insertOperations.isNotEmpty()) {
            mContext.contentResolver.applyBatch(
                LauncherProvider.AUTHORITY,
                insertOperations
            )
            insertOperations.clear()
        }

        val hotseatItems = GridSizeMigrationTask.removeBrokenHotseatItems(mContext)
        val myHotseatCount = LauncherAppState.getIDP(mContext).numHotseatIcons
        if (hotseatItems.size() < myHotseatCount) {
            // Insufficient hotseat items. Add a few more.
            val parserCallback = HotseatParserCallback(
                hotseatTargetApps, hotseatItems, insertOperations, maxId + 1, myHotseatCount
            )
            HotseatLayoutParser(
                mContext,
                parserCallback
            ).loadLayout(null, IntArray())
            mHotseatSize = hotseatItems.keyAt(hotseatItems.size() - 1) + 1

            if (insertOperations.isNotEmpty()) {
                mContext.contentResolver.applyBatch(
                    LauncherProvider.AUTHORITY,
                    insertOperations
                )
            }
        }
    }

    /**
     * Extension of [DefaultLayoutParser] which only allows icons and shortcuts.
     */
    private class HotseatLayoutParser(context: Context, callback: LayoutParserCallback) :
        DefaultLayoutParser(
            context, null, callback, context.resources,
            LauncherAppState.getIDP(context).defaultLayoutId
        ) {

        override fun getLayoutElementsMap(): ArrayMap<String, TagParser> {
            // Only allow shortcut parsers
            val parsers = ArrayMap<String, TagParser>()
            parsers[TAG_FAVORITE] = AppShortcutWithUriParser()
            parsers[TAG_SHORTCUT] = UriShortcutParser(mSourceRes)
            parsers[TAG_RESOLVE] = ResolveParser()
            return parsers
        }
    }

    /**
     * [LayoutParserCallback] which adds items in empty hotseat spots.
     */
    private class HotseatParserCallback(
        private val mExistingApps: HashSet<String?>,
        private val mExistingItems: IntSparseArrayMap<Any>,
        private val mOutOps: ArrayList<ContentProviderOperation>,
        private var mStartItemId: Int,
        private val mRequiredSize: Int
    ) : LayoutParserCallback {

        override fun generateNewItemId(): Int {
            return mStartItemId++
        }

        override fun insertAndCheck(db: SQLiteDatabase?, values: ContentValues): Int {
            if (mExistingItems.size() >= mRequiredSize) {
                // No need to add more items.
                return 0
            }
            if (Favorites.CONTAINER_HOTSEAT != values.getAsInteger(Favorites.CONTAINER)) {
                // Ignore items which are not for hotseat.
                return 0
            }

            val intent: Intent
            try {
                intent = Intent.parseUri(values.getAsString(Favorites.INTENT), 0)
            } catch (e: URISyntaxException) {
                return 0
            }
            val pkg = getPackage(intent)
            if (pkg == null || mExistingApps.contains(pkg)) {
                // The item does not target an app or is already in hotseat.
                return 0
            }
            mExistingApps.add(pkg)

            // find next vacant spot.
            var screen = 0
            while (mExistingItems.get(screen) != null) {
                screen++
            }
            mExistingItems.put(screen, intent)
            values.put(Favorites.SCREEN, screen)
            mOutOps.add(
                ContentProviderOperation.newInsert(Favorites.CONTENT_URI).withValues(values).build()
            )
            return 0
        }
    }

    companion object {
        const val KEY_DATA_IMPORT_SRC_PKG = "data_import_src_pkg"
        const val KEY_DATA_IMPORT_SRC_AUTHORITY = "data_import_src_authority"

        private const val TAG = "ImportDataTask"
        private const val MIN_ITEM_COUNT_FOR_SUCCESSFUL_MIGRATION = 6
        // Insert items progressively to avoid OOM exception when loading icons.
        private const val BATCH_INSERT_SIZE = 15

        private fun getPackage(intent: Intent): String? {
            return if (intent.component != null) intent.component!!.packageName
            else intent.getPackage()
        }

        /**
         * Performs data import if possible.
         * @return true on successful data import, false if it was not available
         * @throws Exception if the import failed
         */
        @JvmStatic
        @Throws(Exception::class)
        fun performImportIfPossible(context: Context): Boolean {
            val devicePrefs = getDevicePrefs(context)
            val sourcePackage = devicePrefs.getString(KEY_DATA_IMPORT_SRC_PKG, "")
            val sourceAuthority = devicePrefs.getString(KEY_DATA_IMPORT_SRC_AUTHORITY, "")

            if (TextUtils.isEmpty(sourcePackage) || TextUtils.isEmpty(sourceAuthority)) {
                return false
            }

            // Synchronously clear the migration flags. This ensures that we do not try migration
            // again and thus prevents potential crash loops due to migration failure.
            devicePrefs.edit().remove(KEY_DATA_IMPORT_SRC_PKG)
                .remove(KEY_DATA_IMPORT_SRC_AUTHORITY).commit()

            if (!Settings.call(context.contentResolver, Settings.METHOD_WAS_EMPTY_DB_CREATED)
                    !!.getBoolean(Settings.EXTRA_VALUE, false)
            ) {
                // Only migration if a new DB was created.
                return false
            }

            for (info in context.packageManager.queryContentProviders(
                null, context.applicationInfo.uid, 0
            )) {

                if (sourcePackage == info.packageName) {
                    if ((info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0) {
                        // Only migrate if the source launcher is also on system image.
                        return false
                    }

                    // Wait until we found a provider with matching authority.
                    if (sourceAuthority == info.authority) {
                        if (TextUtils.isEmpty(info.readPermission) ||
                            context.checkPermission(
                                info.readPermission, Process.myPid(),
                                Process.myUid()
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            // All checks passed, run the import task.
                            return ImportDataTask(context, sourceAuthority!!).importWorkspace()
                        }
                    }
                }
            }
            return false
        }
    }
}
