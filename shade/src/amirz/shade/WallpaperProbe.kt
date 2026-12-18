package amirz.shade

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.os.Build

/** Temporärer Test (F10/5): Darf Shade das Hintergrundbild lesen? Danach entfernen. */
object WallpaperProbe {
    private var shown = false

    fun run(activity: Activity) {
        if (shown) return
        shown = true
        val wm = WallpaperManager.getInstance(activity)
        val sb = StringBuilder("Android ${Build.VERSION.SDK_INT}\n")
        sb.append("Live-Hintergrund: ${wm.wallpaperInfo != null}\n")
        sb.append("getDrawable: ${probe { wm.drawable?.let { "${it.intrinsicWidth}x${it.intrinsicHeight}" } }}\n")
        sb.append("peekDrawable: ${probe { wm.peekDrawable()?.let { "${it.intrinsicWidth}x${it.intrinsicHeight}" } }}\n")
        sb.append("Datei System: ${probe { wm.getWallpaperFile(WallpaperManager.FLAG_SYSTEM)?.also { it.close() }?.let { "lesbar" } }}\n")
        AlertDialog.Builder(activity).setTitle("Hintergrund-Test").setMessage(sb.toString())
            .setPositiveButton("OK", null).show()
    }

    private fun probe(block: () -> String?): String =
        try {
            block() ?: "null"
        } catch (e: Throwable) {
            e.javaClass.simpleName
        }
}
