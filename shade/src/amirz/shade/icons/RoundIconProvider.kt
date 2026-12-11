package amirz.shade.icons

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.graphics.drawable.Drawable
import com.android.launcher3.IconProvider
import org.xmlpull.v1.XmlPullParser

/**
 * Extracts roundIcon attribute from AndroidManifest.xml, then uses it as the drawer icon.
 */
open class RoundIconProvider(private val mContext: Context) : IconProvider() {

    override fun getIcon(
        launcherActivityInfo: LauncherActivityInfo,
        iconDpi: Int,
        flattenDrawable: Boolean
    ): Drawable? {
        val component = launcherActivityInfo.componentName
        // Fall back on the default icon if round icon extraction fails.
        return getRoundIcon(component, iconDpi)
            ?: super.getIcon(launcherActivityInfo, iconDpi, flattenDrawable)
    }

    private fun getRoundIcon(component: ComponentName, iconDpi: Int): Drawable? {
        val pkg = component.packageName
        var appIcon: String? = null
        val elementTags = HashMap<String, String>()

        try {
            val res = mContext.packageManager.getResourcesForApplication(pkg)
            val assets = res.assets

            val parseXml = assets.openXmlResourceParser("AndroidManifest.xml")
            while (parseXml.next() != XmlPullParser.END_DOCUMENT) {
                if (parseXml.eventType == XmlPullParser.START_TAG) {
                    val name = parseXml.name
                    for (i in 0 until parseXml.attributeCount) {
                        elementTags[parseXml.getAttributeName(i)] = parseXml.getAttributeValue(i)
                    }
                    if (elementTags.containsKey("icon")) {
                        if (name == "application") {
                            appIcon = elementTags["roundIcon"]
                        } else if ((name == "activity" || name == "activity-alias") &&
                                elementTags["name"] == component.className) {
                            appIcon = elementTags["roundIcon"]
                            break
                        }
                    }
                    elementTags.clear()
                }
            }
            parseXml.close()

            val icon = appIcon
            if (icon != null) {
                // Sometimes this is a reference, then we need to use getIdentifier
                // to get the actual resource id.
                val resId = res.getIdentifier(icon, null, pkg)
                return res.getDrawableForDensity(
                    if (resId == 0) icon.substring(1).toInt() else resId, iconDpi, null)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }
}
