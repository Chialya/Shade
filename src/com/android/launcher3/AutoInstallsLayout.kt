/*
 * Copyright (C) 2014 The Android Open Source Project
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

import android.appwidget.AppWidgetHost
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Build.VERSION
import android.os.Bundle
import android.os.Process
import android.text.TextUtils
import android.util.ArrayMap
import android.util.Log
import android.util.Patterns
import android.util.Xml
import com.android.launcher3.LauncherProvider.SqlArguments
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.config.FeatureFlags.Companion.PARTNER_CUSTOMIZATION
import com.android.launcher3.icons.GraphicsUtils
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.qsb.QsbContainerView
import com.android.launcher3.util.IntArray
import com.android.launcher3.util.PackageManagerHelper
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.util.Locale
import java.util.function.Supplier

/**
 * Layout parsing code for auto installs layout
 */
open class AutoInstallsLayout(
    @JvmField protected val mContext: Context,
    @JvmField protected val mAppWidgetHost: AppWidgetHost?,
    @JvmField protected val mCallback: LayoutParserCallback,
    res: Resources,
    @JvmField protected val mInitialLayoutSupplier: Supplier<XmlPullParser>,
    @JvmField protected val mRootTag: String
) {

    @JvmField
    protected val mPackageManager: PackageManager = mContext.packageManager
    @JvmField
    protected val mSourceRes: Resources = res

    private val mIdp: InvariantDeviceProfile = LauncherAppState.getIDP(mContext)
    private val mRowCount: Int = mIdp.numRows
    private val mColumnCount: Int = mIdp.numColumns

    private val mTemp = kotlin.IntArray(2)
    @JvmField
    protected val mValues = ContentValues()

    @JvmField
    protected var mDb: SQLiteDatabase? = null

    constructor(
        context: Context, appWidgetHost: AppWidgetHost?,
        callback: LayoutParserCallback, res: Resources,
        layoutId: Int, rootTag: String
    ) : this(context, appWidgetHost, callback, res, Supplier { res.getXml(layoutId) }, rootTag)

    /**
     * Loads the layout in the db and returns the number of entries added on the desktop.
     */
    fun loadLayout(db: SQLiteDatabase?, screenIds: IntArray): Int {
        mDb = db
        return try {
            parseLayout(mInitialLayoutSupplier.get(), screenIds)
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing layout: ", e)
            -1
        }
    }

    /**
     * Parses the layout and returns the number of elements added on the homescreen.
     */
    @Throws(XmlPullParserException::class, IOException::class)
    protected open fun parseLayout(parser: XmlPullParser, screenIds: IntArray): Int {
        beginDocument(parser, mRootTag)
        val depth = parser.depth
        var type: Int
        val tagParserMap = getLayoutElementsMap()
        var count = 0

        while (true) {
            type = parser.next()
            if (!((type != XmlPullParser.END_TAG || parser.depth > depth) &&
                        type != XmlPullParser.END_DOCUMENT)) break
            if (type != XmlPullParser.START_TAG) {
                continue
            }
            count += parseAndAddNode(parser, tagParserMap, screenIds)
        }
        return count
    }

    /**
     * Parses container and screenId attribute from the current tag, and puts it in the out.
     * @param out array of size 2.
     */
    protected open fun parseContainerAndScreen(parser: XmlPullParser, out: kotlin.IntArray) {
        if (HOTSEAT_CONTAINER_NAME == getAttributeValue(parser, ATTR_CONTAINER)) {
            out[0] = Favorites.CONTAINER_HOTSEAT
            // Hack: hotseat items are stored using screen ids
            out[1] = getAttributeValue(parser, ATTR_RANK)!!.toInt()
        } else {
            out[0] = Favorites.CONTAINER_DESKTOP
            out[1] = getAttributeValue(parser, ATTR_SCREEN)!!.toInt()
        }
    }

    /**
     * Parses the current node and returns the number of elements added.
     */
    @Throws(XmlPullParserException::class, IOException::class)
    protected open fun parseAndAddNode(
        parser: XmlPullParser, tagParserMap: ArrayMap<String, TagParser>, screenIds: IntArray
    ): Int {
        if (TAG_INCLUDE == parser.name) {
            val resId = getAttributeResourceValue(parser, ATTR_WORKSPACE, 0)
            return if (resId != 0) {
                // recursively load some more favorites, why not?
                parseLayout(mSourceRes.getXml(resId), screenIds)
            } else {
                0
            }
        }

        mValues.clear()
        parseContainerAndScreen(parser, mTemp)
        val container = mTemp[0]
        val screenId = mTemp[1]

        mValues.put(Favorites.CONTAINER, container)
        mValues.put(Favorites.SCREEN, screenId)

        mValues.put(Favorites.CELLX,
            convertToDistanceFromEnd(getAttributeValue(parser, ATTR_X), mColumnCount))
        mValues.put(Favorites.CELLY,
            convertToDistanceFromEnd(getAttributeValue(parser, ATTR_Y), mRowCount))

        val tagParser = tagParserMap[parser.name]
        if (tagParser == null) {
            if (LOGD) Log.d(TAG, "Ignoring unknown element tag: " + parser.name)
            return 0
        }
        val newElementId = tagParser.parseAndAdd(parser)
        if (newElementId >= 0) {
            // Keep track of the set of screens which need to be added to the db.
            if (!screenIds.contains(screenId) && container == Favorites.CONTAINER_DESKTOP) {
                screenIds.add(screenId)
            }
            return 1
        }
        return 0
    }

    protected fun addShortcut(title: String?, intent: Intent, type: Int): Int {
        val id = mCallback.generateNewItemId()
        mValues.put(Favorites.INTENT, intent.toUri(0))
        mValues.put(Favorites.TITLE, title)
        mValues.put(Favorites.ITEM_TYPE, type)
        mValues.put(Favorites.SPANX, 1)
        mValues.put(Favorites.SPANY, 1)
        mValues.put(Favorites._ID, id)
        return if (mCallback.insertAndCheck(mDb, mValues) < 0) {
            -1
        } else {
            id
        }
    }

    protected open fun getFolderElementsMap(): ArrayMap<String, TagParser> {
        val parsers = ArrayMap<String, TagParser>()
        parsers[TAG_APP_ICON] = AppShortcutParser()
        parsers[TAG_AUTO_INSTALL] = AutoInstallParser()
        parsers[TAG_SHORTCUT] = ShortcutParser(mSourceRes)
        return parsers
    }

    protected open fun getLayoutElementsMap(): ArrayMap<String, TagParser> {
        val parsers = ArrayMap<String, TagParser>()
        parsers[TAG_APP_ICON] = AppShortcutParser()
        parsers[TAG_AUTO_INSTALL] = AutoInstallParser()
        parsers[TAG_FOLDER] = FolderParser()
        parsers[TAG_APPWIDGET] = PendingWidgetParser()
        parsers[TAG_SEARCH_WIDGET] = SearchWidgetParser()
        parsers[TAG_SHORTCUT] = ShortcutParser(mSourceRes)
        return parsers
    }

    fun interface TagParser {
        /**
         * Parses the tag and adds to the db
         * @return the id of the row added or -1;
         */
        @Throws(XmlPullParserException::class, IOException::class)
        fun parseAndAdd(parser: XmlPullParser): Int
    }

    /**
     * App shortcuts: required attributes packageName and className
     */
    open inner class AppShortcutParser : TagParser {

        override fun parseAndAdd(parser: XmlPullParser): Int {
            val packageName = getAttributeValue(parser, ATTR_PACKAGE_NAME)
            val className = getAttributeValue(parser, ATTR_CLASS_NAME)

            if (!TextUtils.isEmpty(packageName) && !TextUtils.isEmpty(className)) {
                var info: ActivityInfo
                try {
                    var cn: ComponentName
                    try {
                        cn = ComponentName(packageName!!, className!!)
                        info = mPackageManager.getActivityInfo(cn, 0)
                    } catch (nnfe: PackageManager.NameNotFoundException) {
                        val packages = mPackageManager.currentToCanonicalPackageNames(
                            arrayOf(packageName))
                        cn = ComponentName(packages[0], className!!)
                        info = mPackageManager.getActivityInfo(cn, 0)
                    }
                    val intent = Intent(Intent.ACTION_MAIN, null)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(cn)
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

                    return addShortcut(info.loadLabel(mPackageManager).toString(),
                        intent, Favorites.ITEM_TYPE_APPLICATION)
                } catch (e: PackageManager.NameNotFoundException) {
                    Log.e(TAG, "Favorite not found: $packageName/$className")
                }
                return -1
            } else {
                return invalidPackageOrClass(parser)
            }
        }

        /**
         * Helper method to allow extending the parser capabilities
         */
        protected open fun invalidPackageOrClass(parser: XmlPullParser): Int {
            Log.w(TAG, "Skipping invalid <favorite> with no component")
            return -1
        }
    }

    /**
     * AutoInstall: required attributes packageName and className
     */
    open inner class AutoInstallParser : TagParser {

        override fun parseAndAdd(parser: XmlPullParser): Int {
            val packageName = getAttributeValue(parser, ATTR_PACKAGE_NAME)
            val className = getAttributeValue(parser, ATTR_CLASS_NAME)
            if (TextUtils.isEmpty(packageName) || TextUtils.isEmpty(className)) {
                if (LOGD) Log.d(TAG, "Skipping invalid <favorite> with no component")
                return -1
            }

            mValues.put(Favorites.RESTORED, WorkspaceItemInfo.FLAG_AUTOINSTALL_ICON)
            val intent = Intent(Intent.ACTION_MAIN, null)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(ComponentName(packageName!!, className!!))
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            return addShortcut(mContext.getString(R.string.package_state_unknown), intent,
                Favorites.ITEM_TYPE_APPLICATION)
        }
    }

    /**
     * Parses a web shortcut. Required attributes url, icon, title
     */
    open inner class ShortcutParser(private val mIconRes: Resources) : TagParser {

        override fun parseAndAdd(parser: XmlPullParser): Int {
            val titleResId = getAttributeResourceValue(parser, ATTR_TITLE, 0)
            val iconId = getAttributeResourceValue(parser, ATTR_ICON, 0)

            if (titleResId == 0 || iconId == 0) {
                if (LOGD) Log.d(TAG, "Ignoring shortcut")
                return -1
            }

            val intent = parseIntent(parser) ?: return -1

            val icon = mIconRes.getDrawable(iconId, null)
            if (icon == null) {
                if (LOGD) Log.d(TAG, "Ignoring shortcut, can't load icon")
                return -1
            }

            // Auto installs should always support the current platform version.
            val li = LauncherIcons.obtain(mContext)
            mValues.put(Favorites.ICON, GraphicsUtils.flattenBitmap(
                li.createBadgedIconBitmap(icon, Process.myUserHandle(), VERSION.SDK_INT).icon!!))
            li.recycle()

            mValues.put(Favorites.ICON_PACKAGE, mIconRes.getResourcePackageName(iconId))
            mValues.put(Favorites.ICON_RESOURCE, mIconRes.getResourceName(iconId))

            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            return addShortcut(mSourceRes.getString(titleResId),
                intent, Favorites.ITEM_TYPE_SHORTCUT)
        }

        protected open fun parseIntent(parser: XmlPullParser): Intent? {
            val url = getAttributeValue(parser, ATTR_URL)
            if (TextUtils.isEmpty(url) || !Patterns.WEB_URL.matcher(url!!).matches()) {
                if (LOGD) Log.d(TAG, "Ignoring shortcut, invalid url: $url")
                return null
            }
            return Intent(Intent.ACTION_VIEW, null).setData(Uri.parse(url))
        }
    }

    /**
     * AppWidget parser: Required attributes packageName, className, spanX and spanY.
     * Options child nodes: <extra key=... value=... />
     * It adds a pending widget which allows the widget to come later. If there are extras, those
     * are passed to widget options during bind.
     * The config activity for the widget (if present) is not shown, so any optional configurations
     * should be passed as extras and the widget should support reading these widget options.
     */
    open inner class PendingWidgetParser : TagParser {

        open fun getComponentName(parser: XmlPullParser): ComponentName? {
            val packageName = getAttributeValue(parser, ATTR_PACKAGE_NAME)
            val className = getAttributeValue(parser, ATTR_CLASS_NAME)
            if (TextUtils.isEmpty(packageName) || TextUtils.isEmpty(className)) {
                return null
            }
            return ComponentName(packageName!!, className!!)
        }

        @Throws(XmlPullParserException::class, IOException::class)
        override fun parseAndAdd(parser: XmlPullParser): Int {
            val cn = getComponentName(parser)
            if (cn == null) {
                if (LOGD) Log.d(TAG, "Skipping invalid <appwidget> with no component")
                return -1
            }

            mValues.put(Favorites.SPANX, getAttributeValue(parser, ATTR_SPAN_X))
            mValues.put(Favorites.SPANY, getAttributeValue(parser, ATTR_SPAN_Y))
            mValues.put(Favorites.ITEM_TYPE, Favorites.ITEM_TYPE_APPWIDGET)

            // Read the extras
            val extras = Bundle()
            val widgetDepth = parser.depth
            var type: Int
            while (true) {
                type = parser.next()
                if (!(type != XmlPullParser.END_TAG || parser.depth > widgetDepth)) break
                if (type != XmlPullParser.START_TAG) {
                    continue
                }

                if (TAG_EXTRA == parser.name) {
                    val key = getAttributeValue(parser, ATTR_KEY)
                    val value = getAttributeValue(parser, ATTR_VALUE)
                    if (key != null && value != null) {
                        extras.putString(key, value)
                    } else {
                        throw RuntimeException("Widget extras must have a key and value")
                    }
                } else {
                    throw RuntimeException("Widgets can contain only extras")
                }
            }
            return verifyAndInsert(cn, extras)
        }

        protected open fun verifyAndInsert(cn: ComponentName, extras: Bundle): Int {
            mValues.put(Favorites.APPWIDGET_PROVIDER, cn.flattenToString())
            mValues.put(Favorites.RESTORED,
                LauncherAppWidgetInfo.FLAG_ID_NOT_VALID or
                        LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY or
                        LauncherAppWidgetInfo.FLAG_DIRECT_CONFIG)
            mValues.put(Favorites._ID, mCallback.generateNewItemId())
            if (!extras.isEmpty) {
                mValues.put(Favorites.INTENT, Intent().putExtras(extras).toUri(0))
            }

            val insertedId = mCallback.insertAndCheck(mDb, mValues)
            return if (insertedId < 0) {
                -1
            } else {
                insertedId
            }
        }
    }

    open inner class SearchWidgetParser : PendingWidgetParser() {
        override fun getComponentName(parser: XmlPullParser): ComponentName? =
            QsbContainerView.getSearchComponentName(mContext)

        override fun verifyAndInsert(cn: ComponentName, extras: Bundle): Int {
            mValues.put(Favorites.OPTIONS, LauncherAppWidgetInfo.OPTION_SEARCH_WIDGET)
            val flags = mValues.getAsInteger(Favorites.RESTORED) or
                    WorkspaceItemInfo.FLAG_RESTORE_STARTED
            mValues.put(Favorites.RESTORED, flags)
            return super.verifyAndInsert(cn, extras)
        }
    }

    open inner class FolderParser(
        private val mFolderElements: ArrayMap<String, TagParser>
    ) : TagParser {

        constructor() : this(getFolderElementsMap())

        @Throws(XmlPullParserException::class, IOException::class)
        override fun parseAndAdd(parser: XmlPullParser): Int {
            val titleResId = getAttributeResourceValue(parser, ATTR_TITLE, 0)
            val title: String = if (titleResId != 0) {
                mSourceRes.getString(titleResId)
            } else {
                ""
            }

            mValues.put(Favorites.TITLE, title)
            mValues.put(Favorites.ITEM_TYPE, Favorites.ITEM_TYPE_FOLDER)
            mValues.put(Favorites.SPANX, 1)
            mValues.put(Favorites.SPANY, 1)
            mValues.put(Favorites._ID, mCallback.generateNewItemId())
            val folderId = mCallback.insertAndCheck(mDb, mValues)
            if (folderId < 0) {
                if (LOGD) Log.e(TAG, "Unable to add folder")
                return -1
            }

            val myValues = ContentValues(mValues)
            val folderItems = IntArray()

            var type: Int
            val folderDepth = parser.depth
            var rank = 0
            while (true) {
                type = parser.next()
                if (!(type != XmlPullParser.END_TAG || parser.depth > folderDepth)) break
                if (type != XmlPullParser.START_TAG) {
                    continue
                }
                mValues.clear()
                mValues.put(Favorites.CONTAINER, folderId)
                mValues.put(Favorites.RANK, rank)

                val tagParser = mFolderElements[parser.name]
                if (tagParser != null) {
                    val id = tagParser.parseAndAdd(parser)
                    if (id >= 0) {
                        folderItems.add(id)
                        rank++
                    }
                } else {
                    throw RuntimeException("Invalid folder item " + parser.name)
                }
            }

            var addedId = folderId

            // We can only have folders with >= 2 items, so we need to remove the
            // folder and clean up if less than 2 items were included, or some
            // failed to add, and less than 2 were actually added
            if (folderItems.size() < 2) {
                // Delete the folder
                val uri = Favorites.getContentUri(folderId)
                val args = SqlArguments(uri, null, null)
                mDb!!.delete(args.table, args.where, args.args)
                addedId = -1

                // If we have a single item, promote it to where the folder
                // would have been.
                if (folderItems.size() == 1) {
                    val childValues = ContentValues()
                    copyInteger(myValues, childValues, Favorites.CONTAINER)
                    copyInteger(myValues, childValues, Favorites.SCREEN)
                    copyInteger(myValues, childValues, Favorites.CELLX)
                    copyInteger(myValues, childValues, Favorites.CELLY)

                    addedId = folderItems[0]
                    mDb!!.update(Favorites.TABLE_NAME, childValues,
                        Favorites._ID + "=" + addedId, null)
                }
            }
            return addedId
        }
    }

    interface LayoutParserCallback {
        fun generateNewItemId(): Int

        fun insertAndCheck(db: SQLiteDatabase?, values: ContentValues): Int
    }

    companion object {
        private const val TAG = "AutoInstalls"
        private const val LOGD = false

        /** Marker action used to discover a package which defines launcher customization */
        const val ACTION_LAUNCHER_CUSTOMIZATION =
            "android.autoinstalls.config.action.PLAY_AUTO_INSTALL"

        /**
         * Layout resource which also includes grid size and hotseat count, e.g.,
         * default_layout_6x6_h5
         */
        private const val FORMATTED_LAYOUT_RES_WITH_HOSTEAT = "default_layout_%dx%d_h%s"
        private const val FORMATTED_LAYOUT_RES = "default_layout_%dx%d"
        private const val LAYOUT_RES = "default_layout"

        // Object Tags
        private const val TAG_INCLUDE = "include"
        const val TAG_WORKSPACE = "workspace"
        private const val TAG_APP_ICON = "appicon"
        private const val TAG_AUTO_INSTALL = "autoinstall"
        private const val TAG_FOLDER = "folder"
        private const val TAG_APPWIDGET = "appwidget"
        const val TAG_SEARCH_WIDGET = "searchwidget"
        private const val TAG_SHORTCUT = "shortcut"
        private const val TAG_EXTRA = "extra"

        private const val ATTR_CONTAINER = "container"
        private const val ATTR_RANK = "rank"

        private const val ATTR_PACKAGE_NAME = "packageName"
        private const val ATTR_CLASS_NAME = "className"
        private const val ATTR_TITLE = "title"
        private const val ATTR_SCREEN = "screen"

        // x and y can be specified as negative integers, in which case -1 represents the
        // last row / column, -2 represents the second last, and so on.
        private const val ATTR_X = "x"
        private const val ATTR_Y = "y"

        private const val ATTR_SPAN_X = "spanX"
        private const val ATTR_SPAN_Y = "spanY"
        private const val ATTR_ICON = "icon"
        private const val ATTR_URL = "url"

        // Attrs for "Include"
        private const val ATTR_WORKSPACE = "workspace"

        // Style attrs -- "Extra"
        private const val ATTR_KEY = "key"
        private const val ATTR_VALUE = "value"

        private val HOTSEAT_CONTAINER_NAME: String =
            Favorites.containerToString(Favorites.CONTAINER_HOTSEAT)

        @JvmStatic
        fun get(
            context: Context, appWidgetHost: AppWidgetHost?, callback: LayoutParserCallback
        ): AutoInstallsLayout? {
            if (!PARTNER_CUSTOMIZATION) {
                return null
            }
            val customizationApkInfo = PackageManagerHelper.findSystemApk(
                ACTION_LAUNCHER_CUSTOMIZATION, context.packageManager) ?: return null
            val pkg = customizationApkInfo.first
            val targetRes = customizationApkInfo.second
            val grid = LauncherAppState.getIDP(context)

            // Try with grid size and hotseat count
            var layoutName = String.format(Locale.ENGLISH, FORMATTED_LAYOUT_RES_WITH_HOSTEAT,
                grid.numColumns, grid.numRows, grid.numHotseatIcons)
            var layoutId = targetRes.getIdentifier(layoutName, "xml", pkg)

            // Try with only grid size
            if (layoutId == 0) {
                Log.d(TAG, "Formatted layout: " + layoutName +
                        " not found. Trying layout without hosteat")
                layoutName = String.format(Locale.ENGLISH, FORMATTED_LAYOUT_RES,
                    grid.numColumns, grid.numRows)
                layoutId = targetRes.getIdentifier(layoutName, "xml", pkg)
            }

            // Try the default layout
            if (layoutId == 0) {
                Log.d(TAG, "Formatted layout: $layoutName not found. Trying the default layout")
                layoutId = targetRes.getIdentifier(LAYOUT_RES, "xml", pkg)
            }

            if (layoutId == 0) {
                Log.e(TAG, "Layout definition not found in package: $pkg")
                return null
            }
            return AutoInstallsLayout(context, appWidgetHost, callback, targetRes, layoutId,
                TAG_WORKSPACE)
        }

        @JvmStatic
        @Throws(XmlPullParserException::class, IOException::class)
        fun beginDocument(parser: XmlPullParser, firstElementName: String) {
            var type: Int
            do {
                type = parser.next()
            } while (type != XmlPullParser.START_TAG && type != XmlPullParser.END_DOCUMENT)

            if (type != XmlPullParser.START_TAG) {
                throw XmlPullParserException("No start tag found")
            }

            if (parser.name != firstElementName) {
                throw XmlPullParserException("Unexpected start tag: found " + parser.name +
                        ", expected " + firstElementName)
            }
        }

        private fun convertToDistanceFromEnd(value: String?, endValue: Int): String? {
            if (!TextUtils.isEmpty(value)) {
                val x = value!!.toInt()
                if (x < 0) {
                    return (endValue + x).toString()
                }
            }
            return value
        }

        /**
         * Return attribute value, attempting launcher-specific namespace first
         * before falling back to anonymous attribute.
         */
        @JvmStatic
        fun getAttributeValue(parser: XmlPullParser, attribute: String): String? {
            var value: String? = parser.getAttributeValue(
                "http://schemas.android.com/apk/res-auto/com.android.launcher3", attribute)
            if (value == null) {
                value = parser.getAttributeValue(null, attribute)
            }
            return value
        }

        /**
         * Return attribute resource value, attempting launcher-specific namespace
         * first before falling back to anonymous attribute.
         */
        @JvmStatic
        fun getAttributeResourceValue(
            parser: XmlPullParser, attribute: String, defaultValue: Int
        ): Int {
            val attrs = Xml.asAttributeSet(parser)
            var value = attrs.getAttributeResourceValue(
                "http://schemas.android.com/apk/res-auto/com.android.launcher3", attribute,
                defaultValue)
            if (value == defaultValue) {
                value = attrs.getAttributeResourceValue(null, attribute, defaultValue)
            }
            return value
        }

        @JvmStatic
        fun copyInteger(from: ContentValues, to: ContentValues, key: String) {
            to.put(key, from.getAsInteger(key))
        }
    }
}
