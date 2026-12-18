package amirz.shade.customization

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.view.WindowManager
import com.android.launcher3.Utilities
import java.io.File

/**
 * Hintergrundbild mit Unschärfe: Android erlaubt Apps nicht, das aktuelle Hintergrundbild zu lesen.
 * Darum wählt der Nutzer ein Bild in Shade; Shade behält das Original privat und setzt eine
 * einmal berechnete unscharfe Fassung als normales Hintergrundbild (kein Rechenaufwand im Betrieb).
 */
object WallpaperBlur {
    const val KEY_BLUR = "pref_wallpaper_blur"
    private const val KEY_ID = "pref_wallpaper_blur_id"
    private const val ORIGINAL = "wallpaper_original.jpg"

    /** Stärke bei 100 % in Pixeln auf der verkleinerten Fassung (1/[SCALE]). Im Test einstellbar. */
    private const val MAX_RADIUS = 7.2f
    private const val SCALE = 4

    fun hasOriginal(context: Context): Boolean = File(context.filesDir, ORIGINAL).exists()

    /** True, wenn das aktuelle System-Hintergrundbild das von Shade gesetzte ist. */
    fun isOurs(context: Context): Boolean {
        val id = Utilities.getPrefs(context).getInt(KEY_ID, -1)
        return id > 0 && id == WallpaperManager.getInstance(context)
            .getWallpaperId(WallpaperManager.FLAG_SYSTEM)
    }

    /** Kopiert das gewählte Bild in den privaten Speicher. Läuft im Hintergrund. */
    fun storeOriginal(context: Context, uri: Uri): Boolean = try {
        val target = File(context.filesDir, ORIGINAL)
        // Auf Bildschirmgröße x2 verkleinert speichern, spart Platz und Rechenzeit.
        val (w, h) = screenSize(context)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= w * 2 && bounds.outHeight / (sample * 2) >= h * 2) sample *= 2
        val bmp = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
        if (bmp == null) {
            false
        } else {
            target.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            bmp.recycle()
            true
        }
    } catch (e: Exception) {
        false
    }

    /** Berechnet die unscharfe Fassung (percent 0 = scharf) und setzt sie als Hintergrundbild. */
    fun apply(context: Context, percent: Int): Boolean = try {
        val file = File(context.filesDir, ORIGINAL)
        val original = BitmapFactory.decodeFile(file.path)
        if (original == null) {
            false
        } else {
            val (w, h) = screenSize(context)
            var result = centerCrop(original, w, h)
            original.recycle()
            if (percent > 0) {
                val sw = w / SCALE
                val sh = h / SCALE
                val small = Bitmap.createScaledBitmap(result, sw, sh, true)
                result.recycle()
                val src = IntArray(sw * sh)
                small.getPixels(src, 0, sw, 0, 0, sw, sh)
                // Bruchteile eines Pixels: zwischen zwei ganzzahligen Radien überblenden,
                // damit jeder 10-%-Schritt sichtbar anders wirkt.
                val radius = MAX_RADIUS * percent / 100f
                val r0 = radius.toInt()
                val frac = radius - r0
                val a = if (r0 < 1) src else boxBlur(src, sw, sh, r0)
                val b = boxBlur(src, sw, sh, r0 + 1)
                val mixed = IntArray(sw * sh) { i -> mix(a[i], b[i], frac) }
                small.setPixels(mixed, 0, sw, 0, 0, sw, sh)
                result = Bitmap.createScaledBitmap(small, w, h, true)
                small.recycle()
            }
            val wm = WallpaperManager.getInstance(context)
            wm.setBitmap(result, null, true, WallpaperManager.FLAG_SYSTEM)
            result.recycle()
            Utilities.getPrefs(context).edit()
                .putInt(KEY_ID, wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM)).apply()
            true
        }
    } catch (e: Exception) {
        false
    }

    private fun screenSize(context: Context): Pair<Int, Int> {
        val b = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        // Hochformat, Seitenverhältnis des Geräts.
        return Pair(minOf(b.width(), b.height()), maxOf(b.width(), b.height()))
    }

    private fun centerCrop(src: Bitmap, w: Int, h: Int): Bitmap {
        val scale = maxOf(w / src.width.toFloat(), h / src.height.toFloat())
        val m = Matrix().apply {
            setScale(scale, scale)
            postTranslate((w - src.width * scale) / 2f, (h - src.height * scale) / 2f)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun mix(x: Int, y: Int, t: Float): Int {
        fun ch(shift: Int): Int {
            val c0 = (x ushr shift) and 255
            val c1 = (y ushr shift) and 255
            return (c0 + (c1 - c0) * t).toInt().coerceIn(0, 255) shl shift
        }
        return ch(24) or ch(16) or ch(8) or ch(0)
    }

    /** Dreifacher Box-Blur (nähert Gauß an); gibt eine neue Pixelliste zurück. */
    private fun boxBlur(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val px = src.copyOf()
        val tmp = IntArray(w * h)
        repeat(3) {
            blurPass(px, tmp, w, h, radius, true)
            blurPass(tmp, px, w, h, radius, false)
        }
        return px
    }

    private fun blurPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val step = if (horizontal) 1 else w
        val div = 2 * r + 1
        for (line in 0 until lines) {
            val base = if (horizontal) line * w else line
            var a = 0; var rr = 0; var g = 0; var b = 0
            for (i in -r..r) {
                val p = src[base + i.coerceIn(0, len - 1) * step]
                a += p ushr 24; rr += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255
            }
            for (i in 0 until len) {
                dst[base + i * step] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
                val add = src[base + (i + r + 1).coerceAtMost(len - 1) * step]
                val sub = src[base + (i - r).coerceAtLeast(0) * step]
                a += (add ushr 24) - (sub ushr 24)
                rr += ((add shr 16) and 255) - ((sub shr 16) and 255)
                g += ((add shr 8) and 255) - ((sub shr 8) and 255)
                b += (add and 255) - (sub and 255)
            }
        }
    }
}
