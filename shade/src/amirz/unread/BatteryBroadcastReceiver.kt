package amirz.unread

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

class BatteryBroadcastReceiver(
    private val mContext: Context,
    onReceive: Runnable
) : AutoRegisterReceiver(onReceive) {
    private val mManager = mContext.getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    override fun getFilter(): IntentFilter = IntentFilter().apply {
        addAction(Intent.ACTION_POWER_CONNECTED)
        addAction(Intent.ACTION_POWER_DISCONNECTED)
        addAction(Intent.ACTION_BATTERY_CHANGED)
    }

    fun isCharging(): Boolean {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus = mContext.registerReceiver(null, filter) ?: return false
        val status = batteryStatus.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
    }

    fun getLevel(): Int = mManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
}
