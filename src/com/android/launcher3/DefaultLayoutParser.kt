package com.android.launcher3

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.Resources
import android.os.Bundle
import android.text.TextUtils
import android.util.ArrayMap
import android.util.Log
import com.android.launcher3.AutoInstallsLayout.LayoutParserCallback
import com.android.launcher3.AutoInstallsLayout.TagParser
import com.android.launcher3.LauncherSettings.Favorites
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.net.URISyntaxException

/**
 * Implements the layout parser with rules for internal layouts and partner layouts.
 */
open class DefaultLayoutParser(
    context: Context, appWidgetHost: AppWidgetHost?,
    callback: LayoutParserCallback, sourceRes: Resources, layoutId: Int
) : AutoInstallsLayout(context, appWidgetHost, callback, sourceRes, layoutId, TAG_FAVORITES) {

    override fun getFolderElementsMap(): ArrayMap<String, TagParser> =
        getFolderElementsMap(mSourceRes)

    fun getFolderElementsMap(res: Resources): ArrayMap<String, TagParser> {
        val parsers = ArrayMap<String, TagParser>()
        parsers[TAG_FAVORITE] = AppShortcutWithUriParser()
        parsers[TAG_SHORTCUT] = UriShortcutParser(res)
        return parsers
    }

    override fun getLayoutElementsMap(): ArrayMap<String, TagParser> {
        val parsers = ArrayMap<String, TagParser>()
        parsers[TAG_FAVORITE] = AppShortcutWithUriParser()
        parsers[TAG_APPWIDGET] = AppWidgetParser()
        parsers[TAG_SEARCH_WIDGET] = SearchWidgetParser()
        parsers[TAG_SHORTCUT] = UriShortcutParser(mSourceRes)
        parsers[TAG_RESOLVE] = ResolveParser()
        parsers[TAG_FOLDER] = MyFolderParser()
        parsers[TAG_PARTNER_FOLDER] = PartnerFolderParser()
        return parsers
    }

    override fun parseContainerAndScreen(parser: XmlPullParser, out: IntArray) {
        out[0] = Favorites.CONTAINER_DESKTOP
        val strContainer = getAttributeValue(parser, ATTR_CONTAINER)
        if (strContainer != null) {
            out[0] = strContainer.toInt()
        }
        out[1] = getAttributeValue(parser, ATTR_SCREEN)!!.toInt()
    }

    /**
     * AppShortcutParser which also supports adding URI based intents
     */
    open inner class AppShortcutWithUriParser : AppShortcutParser() {

        override fun invalidPackageOrClass(parser: XmlPullParser): Int {
            val uri = getAttributeValue(parser, ATTR_URI)
            if (TextUtils.isEmpty(uri)) {
                Log.e(TAG, "Skipping invalid <favorite> with no component or uri")
                return -1
            }

            val metaIntent: Intent
            try {
                metaIntent = Intent.parseUri(uri, 0)
            } catch (e: URISyntaxException) {
                Log.e(TAG, "Unable to add meta-favorite: $uri", e)
                return -1
            }

            var resolved = mPackageManager.resolveActivity(
                metaIntent, PackageManager.MATCH_DEFAULT_ONLY)
            val appList = mPackageManager.queryIntentActivities(
                metaIntent, PackageManager.MATCH_DEFAULT_ONLY)

            // Verify that the result is an app and not just the resolver dialog asking which
            // app to use.
            if (wouldLaunchResolverActivity(resolved, appList)) {
                // If only one of the results is a system app then choose that as the default.
                val systemApp = getSingleSystemActivity(appList)
                if (systemApp == null) {
                    // There is no logical choice for this meta-favorite, so rather than making
                    // a bad choice just add nothing.
                    Log.w(TAG, "No preference or single system activity found for " +
                            metaIntent.toString())
                    return -1
                }
                resolved = systemApp
            }
            val info = resolved!!.activityInfo
            val intent = mPackageManager.getLaunchIntentForPackage(info.packageName) ?: return -1
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

            return addShortcut(info.loadLabel(mPackageManager).toString(), intent,
                Favorites.ITEM_TYPE_APPLICATION)
        }

        private fun getSingleSystemActivity(appList: List<ResolveInfo>): ResolveInfo? {
            var systemResolve: ResolveInfo? = null
            val n = appList.size
            for (i in 0 until n) {
                try {
                    val info = mPackageManager.getApplicationInfo(
                        appList[i].activityInfo.packageName, 0)
                    if ((info.flags and ApplicationInfo.FLAG_SYSTEM) != 0) {
                        if (systemResolve != null) {
                            return null
                        } else {
                            systemResolve = appList[i]
                        }
                    }
                } catch (e: PackageManager.NameNotFoundException) {
                    Log.w(TAG, "Unable to get info about resolve results", e)
                    return null
                }
            }
            return systemResolve
        }

        private fun wouldLaunchResolverActivity(
            resolved: ResolveInfo?, appList: List<ResolveInfo>
        ): Boolean {
            // If the list contains the above resolved activity, then it can't be
            // ResolverActivity itself.
            for (i in appList.indices) {
                val tmp = appList[i]
                if (tmp.activityInfo.name == resolved!!.activityInfo.name &&
                    tmp.activityInfo.packageName == resolved.activityInfo.packageName) {
                    return false
                }
            }
            return true
        }
    }

    /**
     * Shortcut parser which allows any uri and not just web urls.
     */
    open inner class UriShortcutParser(iconRes: Resources) : ShortcutParser(iconRes) {

        override fun parseIntent(parser: XmlPullParser): Intent? {
            var uri: String? = null
            return try {
                uri = getAttributeValue(parser, ATTR_URI)
                Intent.parseUri(uri, 0)
            } catch (e: URISyntaxException) {
                Log.w(TAG, "Shortcut has malformed uri: $uri")
                null // Oh well
            }
        }
    }

    /**
     * Contains a list of <favorite> nodes, and accepts the first successfully parsed node.
     */
    open inner class ResolveParser : TagParser {

        private val mChildParser = AppShortcutWithUriParser()

        @Throws(XmlPullParserException::class, IOException::class)
        override fun parseAndAdd(parser: XmlPullParser): Int {
            val groupDepth = parser.depth
            var type: Int
            var addedId = -1
            while (true) {
                type = parser.next()
                if (!(type != XmlPullParser.END_TAG || parser.depth > groupDepth)) break
                if (type != XmlPullParser.START_TAG || addedId > -1) {
                    continue
                }
                val fallbackItemName = parser.name
                if (TAG_FAVORITE == fallbackItemName) {
                    addedId = mChildParser.parseAndAdd(parser)
                } else {
                    Log.e(TAG, "Fallback groups can contain only favorites, found " +
                            fallbackItemName)
                }
            }
            return addedId
        }
    }

    /**
     * A parser which adds a folder whose contents come from partner apk.
     */
    inner class PartnerFolderParser : TagParser {

        @Throws(XmlPullParserException::class, IOException::class)
        override fun parseAndAdd(parser: XmlPullParser): Int {
            // Folder contents come from an external XML resource
            val partner = Partner.get(mPackageManager)
            if (partner != null) {
                val partnerRes = partner.resources
                val resId = partnerRes.getIdentifier(Partner.RES_FOLDER,
                    "xml", partner.packageName)
                if (resId != 0) {
                    val partnerParser: XmlPullParser = partnerRes.getXml(resId)
                    beginDocument(partnerParser, TAG_FOLDER)

                    val folderParser = FolderParser(getFolderElementsMap(partnerRes))
                    return folderParser.parseAndAdd(partnerParser)
                }
            }
            return -1
        }
    }

    /**
     * An extension of FolderParser which allows adding items from a different xml.
     */
    inner class MyFolderParser : FolderParser() {

        @Throws(XmlPullParserException::class, IOException::class)
        override fun parseAndAdd(parser: XmlPullParser): Int {
            var p = parser
            val resId = getAttributeResourceValue(p, ATTR_FOLDER_ITEMS, 0)
            if (resId != 0) {
                p = mSourceRes.getXml(resId)
                beginDocument(p, TAG_FOLDER)
            }
            return super.parseAndAdd(p)
        }
    }

    /**
     * AppWidget parser which enforces that the app is already installed when the layout is parsed.
     */
    open inner class AppWidgetParser : PendingWidgetParser() {

        override fun verifyAndInsert(cn: ComponentName, extras: Bundle): Int {
            var component = cn
            try {
                mPackageManager.getReceiverInfo(component, 0)
            } catch (e: Exception) {
                val packages = mPackageManager.currentToCanonicalPackageNames(
                    arrayOf(component.packageName))
                component = ComponentName(packages[0], component.className)
                try {
                    mPackageManager.getReceiverInfo(component, 0)
                } catch (e1: Exception) {
                    Log.d(TAG, "Can't find widget provider: " + component.className)
                    return -1
                }
            }

            val appWidgetManager = AppWidgetManager.getInstance(mContext)
            var insertedId = -1
            try {
                val host = mAppWidgetHost!!
                val appWidgetId = host.allocateAppWidgetId()

                if (!appWidgetManager.bindAppWidgetIdIfAllowed(appWidgetId, component)) {
                    Log.e(TAG, "Unable to bind app widget id $component")
                    host.deleteAppWidgetId(appWidgetId)
                    return -1
                }

                mValues.put(Favorites.APPWIDGET_ID, appWidgetId)
                mValues.put(Favorites.APPWIDGET_PROVIDER, component.flattenToString())
                mValues.put(Favorites._ID, mCallback.generateNewItemId())
                insertedId = mCallback.insertAndCheck(mDb, mValues)
                if (insertedId < 0) {
                    host.deleteAppWidgetId(appWidgetId)
                    return insertedId
                }

                // Send a broadcast to configure the widget
                if (!extras.isEmpty) {
                    val intent = Intent(ACTION_APPWIDGET_DEFAULT_WORKSPACE_CONFIGURE)
                    intent.setComponent(component)
                    intent.putExtras(extras)
                    intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    mContext.sendBroadcast(intent)
                }
            } catch (ex: RuntimeException) {
                Log.e(TAG, "Problem allocating appWidgetId", ex)
            }
            return insertedId
        }
    }

    companion object {
        private const val TAG = "DefaultLayoutParser"

        const val TAG_RESOLVE = "resolve"
        private const val TAG_FAVORITES = "favorites"
        const val TAG_FAVORITE = "favorite"
        private const val TAG_APPWIDGET = "appwidget"
        const val TAG_SHORTCUT = "shortcut"
        private const val TAG_FOLDER = "folder"
        private const val TAG_PARTNER_FOLDER = "partner-folder"

        const val ATTR_URI = "uri"
        private const val ATTR_CONTAINER = "container"
        private const val ATTR_SCREEN = "screen"
        private const val ATTR_FOLDER_ITEMS = "folderItems"

        // TODO: Remove support for this broadcast, instead use widget options to send bind time
        // options
        private const val ACTION_APPWIDGET_DEFAULT_WORKSPACE_CONFIGURE =
            "com.android.launcher.action.APPWIDGET_DEFAULT_WORKSPACE_CONFIGURE"
    }
}
