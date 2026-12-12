
package com.android.launcher3.logging

import android.os.Handler
import android.os.HandlerThread
import android.os.Message
import android.util.Log
import android.util.Pair
import com.android.launcher3.util.Executors.createAndStartNewLooper
import com.android.launcher3.util.IOUtils
import java.io.BufferedReader
import java.io.File
import java.io.FileReader
import java.io.FileWriter
import java.io.PrintWriter
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Wrapper around [Log] to allow writing to a file.
 * This class can safely be called from main thread.
 *
 * Note: This should only be used for logging errors which have a persistent effect on user's data,
 * but whose effect may not be visible immediately.
 */
object FileLog {

    const val ENABLED = true
    private const val FILE_NAME_PREFIX = "log-"
    private val DATE_FORMAT: DateFormat =
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)

    private const val MAX_LOG_FILE_SIZE = (4 shl 20).toLong() // 4 mb

    private var sHandler: Handler? = null
    private var sLogsDirectory: File? = null

    @JvmStatic
    fun setDir(logsDir: File?) {
        if (ENABLED) {
            synchronized(DATE_FORMAT) {
                // If the target directory changes, stop any active thread.
                val handler = sHandler
                if (handler != null && logsDir != sLogsDirectory) {
                    (handler.looper.thread as HandlerThread).quit()
                    sHandler = null
                }
            }
        }
        sLogsDirectory = logsDir
    }

    @JvmStatic
    fun d(tag: String?, msg: String?, e: Exception?) {
        Log.d(tag, msg, e)
        print(tag, msg, e)
    }

    @JvmStatic
    fun d(tag: String?, msg: String?) {
        Log.d(tag, msg ?: "null")
        print(tag, msg)
    }

    @JvmStatic
    fun e(tag: String?, msg: String?, e: Exception?) {
        Log.e(tag, msg, e)
        print(tag, msg, e)
    }

    @JvmStatic
    fun e(tag: String?, msg: String?) {
        Log.e(tag, msg ?: "null")
        print(tag, msg)
    }

    @JvmStatic
    fun print(tag: String?, msg: String?) {
        print(tag, msg, null)
    }

    @JvmStatic
    fun print(tag: String?, msg: String?, e: Exception?) {
        if (!ENABLED) {
            return
        }
        var out = String.format("%s %s %s", DATE_FORMAT.format(Date()), tag, msg)
        if (e != null) {
            out += "\n" + Log.getStackTraceString(e)
        }
        Message.obtain(getHandler(), LogWriterCallback.MSG_WRITE, out).sendToTarget()
    }

    private fun getHandler(): Handler {
        synchronized(DATE_FORMAT) {
            var handler = sHandler
            if (handler == null) {
                handler = Handler(createAndStartNewLooper("file-logger"), LogWriterCallback())
                sHandler = handler
            }
            return handler
        }
    }

    /**
     * Blocks until all the pending logs are written to the disk
     * @param out if not null, all the persisted logs are copied to the writer.
     */
    @JvmStatic
    @Throws(InterruptedException::class)
    fun flushAll(out: PrintWriter?) {
        if (!ENABLED) {
            return
        }
        val latch = CountDownLatch(1)
        Message.obtain(getHandler(), LogWriterCallback.MSG_FLUSH,
            Pair.create(out, latch)).sendToTarget()

        latch.await(2, TimeUnit.SECONDS)
    }

    private fun dumpFile(out: PrintWriter, fileName: String) {
        val logFile = File(sLogsDirectory, fileName)
        if (logFile.exists()) {
            var reader: BufferedReader? = null
            try {
                reader = BufferedReader(FileReader(logFile))
                out.println()
                out.println("--- logfile: $fileName ---")
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    out.println(line)
                }
            } catch (e: Exception) {
                // ignore
            } finally {
                IOUtils.closeSilently(reader)
            }
        }
    }

    /**
     * Writes logs to the file.
     * Log files are named log-0 for even days of the year and log-1 for odd days of the year.
     * Logs older than 36 hours are purged.
     */
    private class LogWriterCallback : Handler.Callback {

        private var mCurrentFileName: String? = null
        private var mCurrentWriter: PrintWriter? = null

        private fun closeWriter() {
            IOUtils.closeSilently(mCurrentWriter)
            mCurrentWriter = null
        }

        override fun handleMessage(msg: Message): Boolean {
            if (sLogsDirectory == null || !ENABLED) {
                return true
            }
            when (msg.what) {
                MSG_WRITE -> {
                    val cal = Calendar.getInstance()
                    // suffix with 0 or 1 based on the day of the year.
                    val fileName = FILE_NAME_PREFIX + (cal.get(Calendar.DAY_OF_YEAR) and 1)

                    if (fileName != mCurrentFileName) {
                        closeWriter()
                    }

                    try {
                        var writer = mCurrentWriter
                        if (writer == null) {
                            mCurrentFileName = fileName

                            var append = false
                            val logFile = File(sLogsDirectory, fileName)
                            if (logFile.exists()) {
                                val modifiedTime = Calendar.getInstance()
                                modifiedTime.timeInMillis = logFile.lastModified()

                                // If the file was modified more that 36 hours ago, purge the file.
                                // We use instead of 24 to account for day-365 followed by day-1
                                modifiedTime.add(Calendar.HOUR, 36)
                                append = cal.before(modifiedTime) &&
                                        logFile.length() < MAX_LOG_FILE_SIZE
                            }
                            writer = PrintWriter(FileWriter(logFile, append))
                            mCurrentWriter = writer
                        }

                        writer.println(msg.obj as String?)
                        writer.flush()

                        // Auto close file stream after some time.
                        sHandler!!.removeMessages(MSG_CLOSE)
                        sHandler!!.sendEmptyMessageDelayed(MSG_CLOSE, CLOSE_DELAY)
                    } catch (e: Exception) {
                        Log.e("FileLog", "Error writing logs to file", e)
                        // Close stream, will try reopening during next log
                        closeWriter()
                    }
                    return true
                }
                MSG_CLOSE -> {
                    closeWriter()
                    return true
                }
                MSG_FLUSH -> {
                    closeWriter()
                    @Suppress("UNCHECKED_CAST")
                    val p = msg.obj as Pair<PrintWriter?, CountDownLatch>

                    val first = p.first
                    if (first != null) {
                        dumpFile(first, FILE_NAME_PREFIX + 0)
                        dumpFile(first, FILE_NAME_PREFIX + 1)
                    }
                    p.second.countDown()
                    return true
                }
            }
            return true
        }

        companion object {
            const val CLOSE_DELAY: Long = 5000 // 5 seconds

            const val MSG_WRITE = 1
            const val MSG_CLOSE = 2
            const val MSG_FLUSH = 3
        }
    }
}
