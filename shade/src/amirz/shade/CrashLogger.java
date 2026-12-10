package amirz.shade;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import com.android.launcher3.BuildConfig;

import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Writes uncaught exceptions as text file into the public Downloads folder
 * (MediaStore, no permission needed), so crashes can be reported without adb.
 */
public final class CrashLogger {
    private static boolean sInstalled;

    private CrashLogger() {
    }

    public static synchronized void install(Context context) {
        if (sInstalled) {
            return;
        }
        sInstalled = true;
        final Context appContext = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                write(appContext, thread, throwable);
            } catch (Throwable ignored) {
                // Never hide the original crash.
            }
            if (previous != null) {
                previous.uncaughtException(thread, throwable);
            }
        });
    }

    private static void write(Context context, Thread thread, Throwable throwable)
            throws Exception {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        pw.println("Shade crash " + new Date());
        pw.println("App: " + BuildConfig.APPLICATION_ID + " " + BuildConfig.VERSION_NAME);
        pw.println("Device: " + Build.MANUFACTURER + " " + Build.MODEL
                + ", Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
        pw.println("Thread: " + thread.getName());
        pw.println();
        throwable.printStackTrace(pw);
        pw.flush();

        String name = "shade-crash-"
                + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date())
                + ".txt";
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
        ContentResolver resolver = context.getContentResolver();
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            return;
        }
        try (OutputStream out = resolver.openOutputStream(uri)) {
            if (out != null) {
                out.write(sw.toString().getBytes(StandardCharsets.UTF_8));
            }
        }
    }
}
