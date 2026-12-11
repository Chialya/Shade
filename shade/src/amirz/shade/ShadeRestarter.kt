package amirz.shade

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.SystemClock

object ShadeRestarter {
    private const val RESTART_REQUEST_CODE = 100

    @JvmStatic
    fun initiateRestart(context: Context) {
        val pi = getRestartIntent(context)
        getAlarmManager(context).set(
            AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 50, pi)

        Process.killProcess(Process.myPid())
    }

    @JvmStatic
    fun cancelRestart(context: Context) {
        getAlarmManager(context).cancel(getRestartIntent(context))
    }

    private fun getRestartIntent(context: Context): PendingIntent {
        val homeIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, RESTART_REQUEST_CODE, homeIntent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_ONE_SHOT or
                    PendingIntent.FLAG_IMMUTABLE)
    }

    private fun getAlarmManager(context: Context): AlarmManager =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
}
