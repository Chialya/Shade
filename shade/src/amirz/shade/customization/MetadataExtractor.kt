package amirz.shade.customization

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageManager.GET_META_DATA
import android.net.Uri
import android.text.TextUtils
import android.text.format.DateUtils
import com.android.launcher3.R
import java.io.File

internal class MetadataExtractor(private val mContext: Context, cn: ComponentName) {
    private val mPm: PackageManager = mContext.packageManager
    private var mSourcePkg: String? = ""
    var marketIntent: Intent? = null
        private set
    private var mLastUpdate = 0L
    private var mVersionName: String? = null
    var versionCode = 0L
        private set

    init {
        val pkg = cn.packageName
        try {
            mSourcePkg = mPm.getInstallSourceInfo(pkg).installingPackageName
            if (!TextUtils.isEmpty(mSourcePkg)) {
                marketIntent = Intent(Intent.ACTION_VIEW)
                    .setData(Uri.parse("market://details?id=$pkg"))
                    .setPackage(mSourcePkg)
            }
        } catch (e: PackageManager.NameNotFoundException) {
            e.printStackTrace()
        } catch (e: IllegalArgumentException) {
            e.printStackTrace()
        }

        try {
            val pi = mPm.getPackageInfo(pkg, GET_META_DATA)
            mLastUpdate = File(pi.applicationInfo!!.sourceDir).lastModified()
            mVersionName = pi.versionName
            versionCode = pi.longVersionCode
        } catch (e: PackageManager.NameNotFoundException) {
            e.printStackTrace()
        }
    }

    fun getSource(): CharSequence? {
        val sourcePkg = mSourcePkg
        if (sourcePkg.isNullOrEmpty()) {
            return mContext.getString(R.string.app_info_source_unknown)
        }
        try {
            return mPm.getApplicationInfo(sourcePkg, 0).loadLabel(mPm)
        } catch (e: PackageManager.NameNotFoundException) {
            e.printStackTrace()
        }
        return sourcePkg
    }

    fun getLastUpdate(): String = DateUtils.formatDateTime(mContext, mLastUpdate,
        DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE)

    fun getVersionName(): String = mVersionName.takeUnless { it.isNullOrEmpty() }
        ?: mContext.getString(R.string.app_info_source_unknown)
}
