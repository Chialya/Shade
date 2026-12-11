package amirz.unread

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter

abstract class AutoRegisterReceiver(private val mOnReceive: Runnable) : BroadcastReceiver() {
    @Suppress("LeakingThis")
    private val mFilter: IntentFilter = getFilter()

    fun onResume(context: Context) {
        context.registerReceiver(this, mFilter)
    }

    fun onPause(context: Context) {
        context.unregisterReceiver(this)
    }

    final override fun onReceive(context: Context, intent: Intent) {
        mOnReceive.run()
    }

    abstract fun getFilter(): IntentFilter
}
