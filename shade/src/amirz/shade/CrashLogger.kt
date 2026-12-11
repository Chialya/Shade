package amirz.shade

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import com.android.launcher3.BuildConfig
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes uncaught exceptions as text file into the public Downloads folder
 * (MediaStore, no permission needed), so crashes can be reported without adb.
 */
object CrashLogger {
    private var sInstalled = false

    @JvmStatic
    @Synchronized
    fun install(context: Context) {
        if (sInstalled) {
            return
        }
        sInstalled = true

        val appContext = context.applicationContext ?: context
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                write(appContext, thread, throwable)
            } catch (ignored: Throwable) {
                // Never hide the original crash.
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun write(context: Context, thread: Thread, throwable: Throwable) {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        pw.println("Shade crash " + Date())
        pw.println("App: " + BuildConfig.APPLICATION_ID + " " + BuildConfig.VERSION_NAME)
        pw.println("Device: " + Build.MANUFACTURER + " " + Build.MODEL +
                ", Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")")
        pw.println("Thread: " + thread.name)
        pw.println()
        throwable.printStackTrace(pw)
        pw.flush()

        val name = "shade-crash-" +
                SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        val values = ContentValues()
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        resolver.openOutputStream(uri)?.use { out ->
            out.write(sw.toString().toByteArray(Charsets.UTF_8))
        }
    }
}
