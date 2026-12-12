package com.android.launcher3

import android.content.ComponentName
import android.content.Context
import android.os.UserHandle
import com.android.launcher3.util.ResourceBasedOverride

open class AppFilter : ResourceBasedOverride {

    open fun shouldShowApp(app: ComponentName): Boolean {
        return true
    }

    open fun shouldShowApp(app: ComponentName, user: UserHandle): Boolean {
        return shouldShowApp(app)
    }

    companion object {
        @JvmStatic
        fun newInstance(context: Context): AppFilter {
            return ResourceBasedOverride.Overrides.getObject(
                AppFilter::class.java, context, R.string.app_filter_class
            )
        }
    }
}
