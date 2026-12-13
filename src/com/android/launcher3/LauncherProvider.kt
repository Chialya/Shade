/*
 * Copyright (C) 2008 The Android Open Source Project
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
import android.app.backup.BackupManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentProviderOperation
import android.content.ContentProviderResult
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.OperationApplicationException
import android.database.Cursor
import android.database.DatabaseUtils
import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteQueryBuilder
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Process
import android.os.UserHandle
import android.provider.BaseColumns
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.util.Xml
import com.android.launcher3.AutoInstallsLayout.LayoutParserCallback
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.compat.UserManagerCompat
import com.android.launcher3.config.BaseFlags
import com.android.launcher3.logging.FileLog
import com.android.launcher3.model.DbDowngradeHelper
import com.android.launcher3.provider.LauncherDbUtils
import com.android.launcher3.provider.LauncherDbUtils.dropTable
import com.android.launcher3.provider.LauncherDbUtils.tableExists
import com.android.launcher3.provider.LauncherDbUtils.SQLiteTransaction
import com.android.launcher3.provider.RestoreDbTask
import com.android.launcher3.util.IOUtils
import com.android.launcher3.util.IntArray
import com.android.launcher3.util.IntSet
import com.android.launcher3.util.NoLocaleSQLiteHelper
import com.android.launcher3.util.PackageManagerHelper
import com.android.launcher3.util.Preconditions
import org.xmlpull.v1.XmlPullParser
import java.io.FileDescriptor
import java.io.PrintWriter
import java.io.StringReader
import java.net.URISyntaxException
import java.util.ArrayList
import java.util.Arrays
import java.util.Locale
import java.util.function.Supplier

open class LauncherProvider : ContentProvider() {

    private val mListenerWrapper = ChangeListenerWrapper()
    private var mListenerHandler: Handler? = null

    @JvmField
    protected var mOpenHelper: DatabaseHelper? = null

    /**
     * $ adb shell dumpsys activity provider com.android.launcher3
     */
    override fun dump(fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) {
        val appState = LauncherAppState.getInstanceNoCreate()
        if (appState == null || !appState.model.isModelLoaded) {
            return
        }
        appState.model.dumpState("", fd, writer, args)
    }

    override fun onCreate(): Boolean {
        if (BaseFlags.IS_DOGFOOD_BUILD) {
            Log.d(TAG, "Launcher process started")
        }
        mListenerHandler = Handler(Looper.getMainLooper(), mListenerWrapper)

        // The content provider exists for the entire duration of the launcher main process and
        // is the first component to get created.
        MainProcessInitializer.initialize(context!!.applicationContext)
        return true
    }

    /**
     * Sets a provider listener.
     */
    fun setLauncherProviderChangeListener(listener: LauncherProviderChangeListener?) {
        Preconditions.assertUIThread()
        mListenerWrapper.mListener = listener
    }

    override fun getType(uri: Uri): String {
        val args = SqlArguments(uri, null, null)
        return if (TextUtils.isEmpty(args.where)) {
            "vnd.android.cursor.dir/" + args.table
        } else {
            "vnd.android.cursor.item/" + args.table
        }
    }

    /**
     * Overridden in tests
     */
    @Synchronized
    protected open fun createDbIfNotExists() {
        if (mOpenHelper == null) {
            val ctx = context!!
            val helper = DatabaseHelper(ctx, mListenerHandler)
            mOpenHelper = helper
            if (RestoreDbTask.isPending(ctx)) {
                if (!RestoreDbTask.performRestore(ctx, helper, BackupManager(ctx))) {
                    helper.createEmptyDB(helper.writableDatabase)
                }
                // Set is pending to false irrespective of the result, so that it doesn't get
                // executed again.
                RestoreDbTask.setPending(ctx, false)
            }
        }
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor? {
        createDbIfNotExists()

        val args = SqlArguments(uri, selection, selectionArgs)
        val qb = SQLiteQueryBuilder()
        qb.tables = args.table

        val db = mOpenHelper!!.writableDatabase
        val result = qb.query(db, projection, args.where, args.args, null, null, sortOrder)
        result.setNotificationUri(context!!.contentResolver, uri)

        return result
    }

    private fun reloadLauncherIfExternal() {
        if (Binder.getCallingPid() != Process.myPid()) {
            val app = LauncherAppState.getInstanceNoCreate()
            app?.model?.forceReload()
        }
    }

    override fun insert(uri: Uri, initialValues: ContentValues?): Uri? {
        createDbIfNotExists()
        val args = SqlArguments(uri)
        val helper = mOpenHelper!!

        // In very limited cases, we support system|signature permission apps to modify the db.
        if (Binder.getCallingPid() != Process.myPid()) {
            if (!initializeExternalAdd(initialValues!!)) {
                return null
            }
        }

        val db = helper.writableDatabase
        addModifiedTime(initialValues!!)
        val rowId = dbInsertAndCheck(helper, db, args.table, null, initialValues)
        if (rowId < 0) return null
        helper.onAddOrDeleteOp(db)

        val result = ContentUris.withAppendedId(uri, rowId.toLong())
        notifyListeners()
        reloadLauncherIfExternal()
        return result
    }

    private fun initializeExternalAdd(values: ContentValues): Boolean {
        // 1. Ensure that externally added items have a valid item id
        val id = mOpenHelper!!.generateNewItemId()
        values.put(Favorites._ID, id)

        // 2. In the case of an app widget, and if no app widget id is specified, we
        // attempt allocate and bind the widget.
        val itemType = values.getAsInteger(Favorites.ITEM_TYPE)
        if (itemType != null && itemType == Favorites.ITEM_TYPE_APPWIDGET &&
            !values.containsKey(Favorites.APPWIDGET_ID)
        ) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val cn = ComponentName.unflattenFromString(
                values.getAsString(Favorites.APPWIDGET_PROVIDER)
            )

            if (cn != null) {
                try {
                    val widgetHost = mOpenHelper!!.newLauncherWidgetHost()
                    val appWidgetId = widgetHost.allocateAppWidgetId()
                    values.put(Favorites.APPWIDGET_ID, appWidgetId)
                    if (!appWidgetManager.bindAppWidgetIdIfAllowed(appWidgetId, cn)) {
                        widgetHost.deleteAppWidgetId(appWidgetId)
                        return false
                    }
                } catch (e: RuntimeException) {
                    Log.e(TAG, "Failed to initialize external widget", e)
                    return false
                }
            } else {
                return false
            }
        }

        return true
    }

    override fun bulkInsert(uri: Uri, values: Array<ContentValues>): Int {
        createDbIfNotExists()
        val args = SqlArguments(uri)
        val helper = mOpenHelper!!

        val db = helper.writableDatabase
        SQLiteTransaction(db).use { t ->
            for (v in values) {
                addModifiedTime(v)
                if (dbInsertAndCheck(helper, db, args.table, null, v) < 0) {
                    return 0
                }
            }
            helper.onAddOrDeleteOp(db)
            t.commit()
        }

        notifyListeners()
        reloadLauncherIfExternal()
        return values.size
    }

    @TargetApi(Build.VERSION_CODES.M)
    @Throws(OperationApplicationException::class)
    override fun applyBatch(operations: ArrayList<ContentProviderOperation>): Array<ContentProviderResult> {
        createDbIfNotExists()
        val helper = mOpenHelper!!
        SQLiteTransaction(helper.writableDatabase).use { t ->
            var isAddOrDelete = false

            val numOperations = operations.size
            val results = arrayOfNulls<ContentProviderResult>(numOperations)
            for (i in 0 until numOperations) {
                val op = operations[i]
                results[i] = op.apply(this, results, i)

                val count = results[i]!!.count
                isAddOrDelete = isAddOrDelete or ((op.isInsert || op.isDelete) &&
                        count != null && count > 0)
            }
            if (isAddOrDelete) {
                helper.onAddOrDeleteOp(t.db)
            }

            t.commit()
            reloadLauncherIfExternal()
            @Suppress("UNCHECKED_CAST")
            return results as Array<ContentProviderResult>
        }
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        createDbIfNotExists()
        val args = SqlArguments(uri, selection, selectionArgs)
        val helper = mOpenHelper!!

        val db = helper.writableDatabase

        if (Binder.getCallingPid() != Process.myPid() &&
            Favorites.TABLE_NAME.equals(args.table, ignoreCase = true)
        ) {
            helper.removeGhostWidgets(helper.writableDatabase)
        }
        val count = db.delete(args.table, args.where, args.args)
        if (count > 0) {
            helper.onAddOrDeleteOp(db)
            notifyListeners()
            reloadLauncherIfExternal()
        }
        return count
    }

    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?
    ): Int {
        createDbIfNotExists()
        val args = SqlArguments(uri, selection, selectionArgs)

        addModifiedTime(values!!)
        val db = mOpenHelper!!.writableDatabase
        val count = db.update(args.table, values, args.where, args.args)
        if (count > 0) notifyListeners()

        reloadLauncherIfExternal()
        return count
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (Binder.getCallingUid() != Process.myUid()) {
            return null
        }
        createDbIfNotExists()
        val helper = mOpenHelper!!

        when (method) {
            LauncherSettings.Settings.METHOD_CLEAR_EMPTY_DB_FLAG -> {
                clearFlagEmptyDbCreated()
                return null
            }
            LauncherSettings.Settings.METHOD_WAS_EMPTY_DB_CREATED -> {
                val result = Bundle()
                result.putBoolean(
                    LauncherSettings.Settings.EXTRA_VALUE,
                    Utilities.getPrefs(context!!).getBoolean(EMPTY_DATABASE_CREATED, false)
                )
                return result
            }
            LauncherSettings.Settings.METHOD_DELETE_EMPTY_FOLDERS -> {
                val result = Bundle()
                result.putIntArray(
                    LauncherSettings.Settings.EXTRA_VALUE, deleteEmptyFolders().toArray()
                )
                return result
            }
            LauncherSettings.Settings.METHOD_NEW_ITEM_ID -> {
                val result = Bundle()
                result.putInt(LauncherSettings.Settings.EXTRA_VALUE, helper.generateNewItemId())
                return result
            }
            LauncherSettings.Settings.METHOD_NEW_SCREEN_ID -> {
                val result = Bundle()
                result.putInt(LauncherSettings.Settings.EXTRA_VALUE, helper.generateNewScreenId())
                return result
            }
            LauncherSettings.Settings.METHOD_CREATE_EMPTY_DB -> {
                helper.createEmptyDB(helper.writableDatabase)
                return null
            }
            LauncherSettings.Settings.METHOD_LOAD_DEFAULT_FAVORITES -> {
                loadDefaultFavoritesIfNecessary()
                return null
            }
            LauncherSettings.Settings.METHOD_REMOVE_GHOST_WIDGETS -> {
                helper.removeGhostWidgets(helper.writableDatabase)
                return null
            }
            LauncherSettings.Settings.METHOD_NEW_TRANSACTION -> {
                val result = Bundle()
                result.putBinder(
                    LauncherSettings.Settings.EXTRA_VALUE,
                    SQLiteTransaction(helper.writableDatabase)
                )
                return result
            }
            LauncherSettings.Settings.METHOD_REFRESH_BACKUP_TABLE -> {
                helper.mBackupTableExists =
                    tableExists(helper.readableDatabase, Favorites.BACKUP_TABLE_NAME)
                return null
            }
        }
        return null
    }

    /**
     * Deletes any empty folder from the DB.
     * @return Ids of deleted folders.
     */
    private fun deleteEmptyFolders(): IntArray {
        val db = mOpenHelper!!.writableDatabase
        try {
            SQLiteTransaction(db).use { t ->
                // Select folders whose id do not match any container value.
                val selection = (Favorites.ITEM_TYPE + " = " +
                        Favorites.ITEM_TYPE_FOLDER + " AND " +
                        Favorites._ID + " NOT IN (SELECT " +
                        Favorites.CONTAINER + " FROM " +
                        Favorites.TABLE_NAME + ")")

                val folderIds = LauncherDbUtils.queryIntArray(
                    db, Favorites.TABLE_NAME, Favorites._ID, selection, null, null
                )
                if (!folderIds.isEmpty()) {
                    db.delete(
                        Favorites.TABLE_NAME,
                        Utilities.createDbSelectionQuery(Favorites._ID, folderIds), null
                    )
                }
                t.commit()
                return folderIds
            }
        } catch (ex: SQLException) {
            Log.e(TAG, ex.message, ex)
            return IntArray()
        }
    }

    /**
     * Overridden in tests
     */
    protected open fun notifyListeners() {
        mListenerHandler!!.sendEmptyMessage(ChangeListenerWrapper.MSG_LAUNCHER_PROVIDER_CHANGED)
    }

    private fun clearFlagEmptyDbCreated() {
        Utilities.getPrefs(context!!).edit().remove(EMPTY_DATABASE_CREATED).commit()
    }

    /**
     * Loads the default workspace based on the following priority scheme:
     *   1) From the app restrictions
     *   2) From a package provided by play store
     *   3) From a partner configuration APK, already in the system image
     *   4) The default configuration for the particular device
     */
    @Synchronized
    private fun loadDefaultFavoritesIfNecessary() {
        val ctx = context!!
        val helper = mOpenHelper!!
        val sp = Utilities.getPrefs(ctx)

        if (sp.getBoolean(EMPTY_DATABASE_CREATED, false)) {
            Log.d(TAG, "loading default workspace")

            val widgetHost = helper.newLauncherWidgetHost()
            var loader = createWorkspaceLoaderFromAppRestriction(widgetHost)
            if (loader == null) {
                loader = AutoInstallsLayout.get(ctx, widgetHost, helper)
            }
            if (loader == null) {
                val partner = Partner.get(ctx.packageManager)
                if (partner != null && partner.hasDefaultLayout()) {
                    val partnerRes = partner.resources
                    val workspaceResId = partnerRes.getIdentifier(
                        Partner.RES_DEFAULT_LAYOUT, "xml", partner.packageName
                    )
                    if (workspaceResId != 0) {
                        loader = DefaultLayoutParser(
                            ctx, widgetHost, helper, partnerRes, workspaceResId
                        )
                    }
                }
            }

            val usingExternallyProvidedLayout = loader != null
            if (loader == null) {
                loader = getDefaultLayoutParser(widgetHost)
            }

            // There might be some partially restored DB items, due to buggy restore logic in
            // previous versions of launcher.
            helper.createEmptyDB(helper.writableDatabase)
            // Populate favorites table with initial favorites
            if (helper.loadFavorites(helper.writableDatabase, loader) <= 0 &&
                usingExternallyProvidedLayout
            ) {
                // Unable to load external layout. Cleanup and load the internal layout.
                helper.createEmptyDB(helper.writableDatabase)
                helper.loadFavorites(helper.writableDatabase, getDefaultLayoutParser(widgetHost))
            }
            clearFlagEmptyDbCreated()
        }
    }

    /**
     * Creates workspace loader from an XML resource listed in the app restrictions.
     *
     * @return the loader if the restrictions are set and the resource exists; null otherwise.
     */
    private fun createWorkspaceLoaderFromAppRestriction(widgetHost: AppWidgetHost): AutoInstallsLayout? {
        val ctx = context!!
        val grid = LauncherAppState.getIDP(ctx)
        val authority = Settings.Secure.getString(
            ctx.contentResolver, "launcher3.layout.provider"
        )
        if (TextUtils.isEmpty(authority)) {
            return null
        }

        val pi = ctx.packageManager.resolveContentProvider(authority, 0)
        if (pi == null) {
            Log.e(TAG, "No provider found for authority $authority")
            return null
        }
        val uri = Uri.Builder().scheme("content").authority(authority).path("launcher_layout")
            .appendQueryParameter("version", "1")
            .appendQueryParameter("gridWidth", grid.numColumns.toString())
            .appendQueryParameter("gridHeight", grid.numRows.toString())
            .appendQueryParameter("hotseatSize", grid.numHotseatIcons.toString())
            .build()

        return try {
            ctx.contentResolver.openInputStream(uri)!!.use { input ->
                // Read the full xml so that we fail early in case of any IO error.
                val layout = String(IOUtils.toByteArray(input))
                val parser = Xml.newPullParser()
                parser.setInput(StringReader(layout))

                Log.d(TAG, "Loading layout from $authority")
                AutoInstallsLayout(
                    ctx, widgetHost, mOpenHelper!!,
                    ctx.packageManager.getResourcesForApplication(pi.applicationInfo),
                    Supplier<XmlPullParser> { parser }, AutoInstallsLayout.TAG_WORKSPACE
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting layout stream from: $authority", e)
            null
        }
    }

    private fun getDefaultLayoutParser(widgetHost: AppWidgetHost): DefaultLayoutParser {
        val ctx = context!!
        val idp = LauncherAppState.getIDP(ctx)
        var defaultLayout = idp.defaultLayoutId

        val um = UserManagerCompat.getInstance(ctx)
        if (um.isDemoUser() && idp.demoModeLayoutId != 0) {
            defaultLayout = idp.demoModeLayoutId
        }

        return DefaultLayoutParser(ctx, widgetHost, mOpenHelper!!, ctx.resources, defaultLayout)
    }

    /**
     * The class is subclassed in tests to create an in-memory db.
     */
    open class DatabaseHelper(
        context: Context, widgetHostResetHandler: Handler?, tableName: String?
    ) : NoLocaleSQLiteHelper(context, tableName, SCHEMA_VERSION), LayoutParserCallback {
        private val mContext: Context = context
        private val mWidgetHostResetHandler: Handler? = widgetHostResetHandler
        private val mBackupManager: BackupManager = BackupManager(mContext)
        private var mMaxItemId = -1
        private var mMaxScreenId = -1
        internal var mBackupTableExists = false

        internal constructor(context: Context, widgetHostResetHandler: Handler?) :
                this(context, widgetHostResetHandler, LauncherFiles.LAUNCHER_DB) {
            // Table creation sometimes fails silently, which leads to a crash loop.
            // This way, we will try to create a table every time after crash, so the device
            // would eventually be able to recover.
            if (!tableExists(readableDatabase, Favorites.TABLE_NAME)) {
                Log.e(TAG, "Tables are missing after onCreate has been called. Trying to recreate")
                // This operation is a no-op if the table already exists.
                addFavoritesTable(writableDatabase, true)
            }
            mBackupTableExists = tableExists(readableDatabase, Favorites.BACKUP_TABLE_NAME)

            initIds()
        }

        protected open fun initIds() {
            // In the case where neither onCreate nor onUpgrade gets called, we read the maxId from
            // the DB here
            if (mMaxItemId == -1) {
                mMaxItemId = initializeMaxItemId(writableDatabase)
            }
            if (mMaxScreenId == -1) {
                mMaxScreenId = initializeMaxScreenId(writableDatabase)
            }
        }

        override fun onCreate(db: SQLiteDatabase) {
            if (LOGD) Log.d(TAG, "creating new launcher database")

            mMaxItemId = 1
            mMaxScreenId = 0

            addFavoritesTable(db, false)

            // Fresh and clean launcher DB.
            mMaxItemId = initializeMaxItemId(db)
            onEmptyDbCreated()
        }

        internal open fun onAddOrDeleteOp(db: SQLiteDatabase) {
            if (mBackupTableExists) {
                dropTable(db, Favorites.BACKUP_TABLE_NAME)
                mBackupTableExists = false
            }
        }

        /**
         * Overriden in tests.
         */
        protected open fun onEmptyDbCreated() {
            // Database was just created, so wipe any previous widgets
            if (mWidgetHostResetHandler != null) {
                newLauncherWidgetHost().deleteHost()
                mWidgetHostResetHandler.sendEmptyMessage(
                    ChangeListenerWrapper.MSG_APP_WIDGET_HOST_RESET
                )
            }

            // Set the flag for empty DB
            Utilities.getPrefs(mContext).edit().putBoolean(EMPTY_DATABASE_CREATED, true).commit()
        }

        fun getSerialNumberForUser(user: UserHandle?): Long {
            return UserManagerCompat.getInstance(mContext).getSerialNumberForUser(user)
        }

        val defaultUserSerial: Long
            get() = getSerialNumberForUser(Process.myUserHandle())

        private fun addFavoritesTable(db: SQLiteDatabase, optional: Boolean) {
            Favorites.addTableToDb(db, defaultUserSerial, optional)
        }

        override fun onOpen(db: SQLiteDatabase) {
            super.onOpen(db)

            val schemaFile = mContext.getFileStreamPath(DOWNGRADE_SCHEMA_FILE)
            if (!schemaFile.exists()) {
                handleOneTimeDataUpgrade(db)
            }
            DbDowngradeHelper.updateSchemaFile(schemaFile, SCHEMA_VERSION, mContext)
        }

        /**
         * One-time data updated before support of onDowngrade was added. This update is backwards
         * compatible and can safely be run multiple times.
         * Note: No new logic should be added here after release, as the new logic might not get
         * executed on an existing device.
         * TODO: Move this to db upgrade path, once the downgrade path is released.
         */
        protected open fun handleOneTimeDataUpgrade(db: SQLiteDatabase) {
            // Remove "profile extra"
            val um = UserManagerCompat.getInstance(mContext)
            for (user in um.userProfiles) {
                val serial = um.getSerialNumberForUser(user)
                val sql = "update favorites set intent = replace(intent, " +
                        "';l.profile=" + serial + ";', ';') where itemType = 0;"
                db.execSQL(sql)
            }
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (LOGD) Log.d(TAG, "onUpgrade triggered: $oldVersion")
            // The version cannot be lower that 12, as Launcher3 never supported a lower
            // version of the DB. Each step falls through to the next one, like the original
            // switch statement; a failed step stops the upgrade and wipes old data.
            if (upgradeFrom(db, oldVersion)) {
                // DB Upgraded successfully
                return
            }

            // DB was not upgraded
            Log.w(TAG, "Destroying all old data.")
            createEmptyDB(db)
        }

        /**
         * Runs all upgrade steps starting at [oldVersion].
         * @return true if the DB is now at [SCHEMA_VERSION].
         */
        private fun upgradeFrom(db: SQLiteDatabase, oldVersion: Int): Boolean {
            if (oldVersion < 12 || oldVersion > 28) return false
            if (oldVersion <= 13) {
                try {
                    SQLiteTransaction(db).use { t ->
                        // Insert new column for holding widget provider name
                        db.execSQL("ALTER TABLE favorites ADD COLUMN appWidgetProvider TEXT;")
                        t.commit()
                    }
                } catch (ex: SQLException) {
                    Log.e(TAG, ex.message, ex)
                    // Old version remains, which means we wipe old data
                    return false
                }
            }
            if (oldVersion <= 14) {
                if (!addIntegerColumn(db, Favorites.MODIFIED, 0)) return false
            }
            if (oldVersion <= 15) {
                if (!addIntegerColumn(db, Favorites.RESTORED, 0)) return false
            }
            if (oldVersion <= 19) {
                // Add userId column
                if (!addIntegerColumn(db, Favorites.PROFILE_ID, defaultUserSerial)) return false
            }
            if (oldVersion <= 20) {
                if (!updateFolderItemsRank(db, true)) return false
            }
            if (oldVersion <= 22) {
                if (!addIntegerColumn(db, Favorites.OPTIONS, 0)) return false
            }
            if (oldVersion <= 25) {
                convertShortcutsToLauncherActivities(db)
            }
            if (oldVersion <= 26) {
                // QSB was moved to the grid. Clear the first row on screen 0.
                if (BaseFlags.QSB_ON_FIRST_SCREEN &&
                    !LauncherDbUtils.prepareScreenZeroToHostQsb(mContext, db)
                ) {
                    return false
                }
            }
            if (oldVersion <= 27) {
                // Update the favorites table so that the screen ids are ordered based on
                // workspace page rank.
                val finalScreens = LauncherDbUtils.queryIntArray(
                    db, "workspaceScreens", BaseColumns._ID, null, null, "screenRank"
                )
                val original = finalScreens.toArray()
                Arrays.sort(original)
                var updatemap = ""
                for (i in original.indices) {
                    if (finalScreens.get(i) != original[i]) {
                        updatemap += String.format(
                            Locale.ENGLISH, " WHEN %1\$s=%2\$d THEN %3\$d",
                            Favorites.SCREEN, finalScreens.get(i), original[i]
                        )
                    }
                }
                if (!TextUtils.isEmpty(updatemap)) {
                    val query = String.format(
                        Locale.ENGLISH,
                        "UPDATE %1\$s SET %2\$s=CASE %3\$s ELSE %2\$s END WHERE %4\$s = %5\$d",
                        Favorites.TABLE_NAME, Favorites.SCREEN, updatemap,
                        Favorites.CONTAINER, Favorites.CONTAINER_DESKTOP
                    )
                    db.execSQL(query)
                }
                dropTable(db, "workspaceScreens")
            }
            return true
        }

        override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            try {
                DbDowngradeHelper.parse(mContext.getFileStreamPath(DOWNGRADE_SCHEMA_FILE))
                    .onDowngrade(db, oldVersion, newVersion)
            } catch (e: Exception) {
                Log.d(
                    TAG, "Unable to downgrade from: " + oldVersion + " to " + newVersion +
                            ". Wiping databse.", e
                )
                createEmptyDB(db)
            }
        }

        /**
         * Clears all the data for a fresh start.
         */
        fun createEmptyDB(db: SQLiteDatabase) {
            SQLiteTransaction(db).use { t ->
                dropTable(db, Favorites.TABLE_NAME)
                dropTable(db, "workspaceScreens")
                onCreate(db)
                t.commit()
            }
        }

        /**
         * Removes widgets which are registered to the Launcher's host, but are not present
         * in our model.
         */
        @TargetApi(Build.VERSION_CODES.O)
        fun removeGhostWidgets(db: SQLiteDatabase) {
            // Get all existing widget ids.
            val host = newLauncherWidgetHost()
            val allWidgets: kotlin.IntArray
            try {
                // Although the method was defined in O, it has existed since the beginning of time,
                // so it might work on older platforms as well.
                allWidgets = host.appWidgetIds
            } catch (e: IncompatibleClassChangeError) {
                Log.e(TAG, "getAppWidgetIds not supported", e)
                return
            }
            val validWidgets = IntSet.wrap(
                LauncherDbUtils.queryIntArray(
                    db, Favorites.TABLE_NAME, Favorites.APPWIDGET_ID,
                    "itemType=" + Favorites.ITEM_TYPE_APPWIDGET, null, null
                )
            )
            for (widgetId in allWidgets) {
                if (!validWidgets.contains(widgetId)) {
                    try {
                        FileLog.d(TAG, "Deleting invalid widget $widgetId")
                        host.deleteAppWidgetId(widgetId)
                    } catch (e: RuntimeException) {
                        // Ignore
                    }
                }
            }
        }

        /**
         * Replaces all shortcuts of type [Favorites.ITEM_TYPE_SHORTCUT] which have a valid
         * launcher activity target with [Favorites.ITEM_TYPE_APPLICATION].
         */
        internal fun convertShortcutsToLauncherActivities(db: SQLiteDatabase) {
            try {
                SQLiteTransaction(db).use { t ->
                    // Only consider the primary user as other users can't have a shortcut.
                    db.query(
                        Favorites.TABLE_NAME,
                        arrayOf(Favorites._ID, Favorites.INTENT),
                        "itemType=" + Favorites.ITEM_TYPE_SHORTCUT +
                                " AND profileId=" + defaultUserSerial,
                        null, null, null, null
                    ).use { c ->
                        db.compileStatement(
                            "UPDATE favorites SET itemType=" +
                                    Favorites.ITEM_TYPE_APPLICATION + " WHERE _id=?"
                        ).use { updateStmt ->
                            val idIndex = c.getColumnIndexOrThrow(Favorites._ID)
                            val intentIndex = c.getColumnIndexOrThrow(Favorites.INTENT)

                            while (c.moveToNext()) {
                                val intentDescription = c.getString(intentIndex)
                                val intent: Intent
                                try {
                                    intent = Intent.parseUri(intentDescription, 0)
                                } catch (e: URISyntaxException) {
                                    Log.e(TAG, "Unable to parse intent", e)
                                    continue
                                }

                                if (!PackageManagerHelper.isLauncherAppTarget(intent)) {
                                    continue
                                }

                                val id = c.getInt(idIndex)
                                updateStmt.bindLong(1, id.toLong())
                                updateStmt.executeUpdateDelete()
                            }
                        }
                    }
                    t.commit()
                }
            } catch (ex: SQLException) {
                Log.w(TAG, "Error deduping shortcuts", ex)
            }
        }

        internal fun updateFolderItemsRank(db: SQLiteDatabase, addRankColumn: Boolean): Boolean {
            try {
                SQLiteTransaction(db).use { t ->
                    if (addRankColumn) {
                        // Insert new column for holding rank
                        db.execSQL("ALTER TABLE favorites ADD COLUMN rank INTEGER NOT NULL DEFAULT 0;")
                    }

                    // Get a map for folder ID to folder width
                    val c = db.rawQuery(
                        "SELECT container, MAX(cellX) FROM favorites" +
                                " WHERE container IN (SELECT _id FROM favorites WHERE itemType = ?)" +
                                " GROUP BY container;",
                        arrayOf(Favorites.ITEM_TYPE_FOLDER.toString())
                    )

                    while (c.moveToNext()) {
                        db.execSQL(
                            "UPDATE favorites SET rank=cellX+(cellY*?) WHERE " +
                                    "container=? AND cellX IS NOT NULL AND cellY IS NOT NULL;",
                            arrayOf<Any>(c.getLong(1) + 1, c.getLong(0))
                        )
                    }

                    c.close()
                    t.commit()
                }
            } catch (ex: SQLException) {
                // Old version remains, which means we wipe old data
                Log.e(TAG, ex.message, ex)
                return false
            }
            return true
        }

        private fun addIntegerColumn(db: SQLiteDatabase, columnName: String, defaultValue: Long): Boolean {
            try {
                SQLiteTransaction(db).use { t ->
                    db.execSQL(
                        "ALTER TABLE favorites ADD COLUMN " +
                                columnName + " INTEGER NOT NULL DEFAULT " + defaultValue + ";"
                    )
                    t.commit()
                }
            } catch (ex: SQLException) {
                Log.e(TAG, ex.message, ex)
                return false
            }
            return true
        }

        // Generates a new ID to use for an object in your database. This method should be only
        // called from the main UI thread. As an exception, we do call it when we call the
        // constructor from the worker thread; however, this doesn't extend until after the
        // constructor is called, and we only pass a reference to LauncherProvider to LauncherApp
        // after that point
        override fun generateNewItemId(): Int {
            if (mMaxItemId < 0) {
                throw RuntimeException("Error: max item id was not initialized")
            }
            mMaxItemId += 1
            return mMaxItemId
        }

        fun newLauncherWidgetHost(): AppWidgetHost {
            return LauncherAppWidgetHost(mContext)
        }

        override fun insertAndCheck(db: SQLiteDatabase?, values: ContentValues): Int {
            return dbInsertAndCheck(this, db!!, Favorites.TABLE_NAME, null, values)
        }

        fun checkId(values: ContentValues) {
            val id = values.getAsInteger(Favorites._ID)
            mMaxItemId = Math.max(id, mMaxItemId)

            val screen = values.getAsInteger(Favorites.SCREEN)
            val container = values.getAsInteger(Favorites.CONTAINER)
            if (screen != null && container != null && container == Favorites.CONTAINER_DESKTOP) {
                mMaxScreenId = Math.max(screen, mMaxScreenId)
            }
        }

        private fun initializeMaxItemId(db: SQLiteDatabase): Int {
            return getMaxId(db, "SELECT MAX(%1\$s) FROM %2\$s", Favorites._ID, Favorites.TABLE_NAME)
        }

        // Generates a new ID to use for an workspace screen in your database. This method
        // should be only called from the main UI thread. As an exception, we do call it when we
        // call the constructor from the worker thread; however, this doesn't extend until after the
        // constructor is called, and we only pass a reference to LauncherProvider to LauncherApp
        // after that point
        fun generateNewScreenId(): Int {
            if (mMaxScreenId < 0) {
                throw RuntimeException("Error: max screen id was not initialized")
            }
            mMaxScreenId += 1
            return mMaxScreenId
        }

        private fun initializeMaxScreenId(db: SQLiteDatabase): Int {
            return getMaxId(
                db, "SELECT MAX(%1\$s) FROM %2\$s WHERE %3\$s = %4\$d",
                Favorites.SCREEN, Favorites.TABLE_NAME, Favorites.CONTAINER,
                Favorites.CONTAINER_DESKTOP
            )
        }

        internal fun loadFavorites(db: SQLiteDatabase, loader: AutoInstallsLayout): Int {
            // TODO: Use multiple loaders with fall-back and transaction.
            val count = loader.loadLayout(db, IntArray())

            // Ensure that the max ids are initialized
            mMaxItemId = initializeMaxItemId(db)
            mMaxScreenId = initializeMaxScreenId(db)
            return count
        }
    }

    internal class SqlArguments {
        @JvmField val table: String
        @JvmField val where: String?
        @JvmField val args: Array<out String>?

        constructor(url: Uri, where: String?, args: Array<out String>?) {
            if (url.pathSegments.size == 1) {
                this.table = url.pathSegments[0]
                this.where = where
                this.args = args
            } else if (url.pathSegments.size != 2) {
                throw IllegalArgumentException("Invalid URI: $url")
            } else if (!TextUtils.isEmpty(where)) {
                throw UnsupportedOperationException("WHERE clause not supported: $url")
            } else {
                this.table = url.pathSegments[0]
                this.where = "_id=" + ContentUris.parseId(url)
                this.args = null
            }
        }

        constructor(url: Uri) {
            if (url.pathSegments.size == 1) {
                table = url.pathSegments[0]
                where = null
                args = null
            } else {
                throw IllegalArgumentException("Invalid URI: $url")
            }
        }
    }

    private class ChangeListenerWrapper : Handler.Callback {
        var mListener: LauncherProviderChangeListener? = null

        override fun handleMessage(msg: Message): Boolean {
            val listener = mListener
            if (listener != null) {
                when (msg.what) {
                    MSG_LAUNCHER_PROVIDER_CHANGED -> listener.onLauncherProviderChanged()
                    MSG_APP_WIDGET_HOST_RESET -> listener.onAppWidgetHostReset()
                }
            }
            return true
        }

        companion object {
            const val MSG_LAUNCHER_PROVIDER_CHANGED = 1
            const val MSG_APP_WIDGET_HOST_RESET = 2
        }
    }

    companion object {
        private const val TAG = "LauncherProvider"
        private const val LOGD = false

        private const val DOWNGRADE_SCHEMA_FILE = "downgrade_schema.json"

        /**
         * Represents the schema of the database. Changes in scheme need not be backwards compatible.
         * When increasing the scheme version, ensure that downgrade_schema.json is updated
         */
        const val SCHEMA_VERSION = 28
        const val AUTHORITY = BuildConfig.APPLICATION_ID + ".settings"

        internal const val EMPTY_DATABASE_CREATED = "EMPTY_DATABASE_CREATED"

        internal fun dbInsertAndCheck(
            helper: DatabaseHelper, db: SQLiteDatabase, table: String,
            nullColumnHack: String?, values: ContentValues?
        ): Int {
            if (values == null) {
                throw RuntimeException("Error: attempting to insert null values")
            }
            if (!values.containsKey(Favorites._ID)) {
                throw RuntimeException("Error: attempting to add item without specifying an id")
            }
            helper.checkId(values)
            return db.insert(table, nullColumnHack, values).toInt()
        }

        internal fun addModifiedTime(values: ContentValues) {
            values.put(Favorites.MODIFIED, System.currentTimeMillis())
        }

        /**
         * @return the max _id in the provided table.
         */
        internal fun getMaxId(db: SQLiteDatabase, query: String, vararg args: Any): Int {
            val max = DatabaseUtils.longForQuery(
                db, String.format(Locale.ENGLISH, query, *args), null
            ).toInt()
            if (max < 0) {
                throw RuntimeException("Error: could not query max id")
            }
            return max
        }
    }
}
