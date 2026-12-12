package com.android.launcher3.graphics

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.ParcelFileDescriptor.AutoCloseOutputStream
import android.text.TextUtils
import android.util.Log
import android.util.Xml
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.InvariantDeviceProfile.GridOption
import com.android.launcher3.R
import com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.Future

/**
 * Exposes various launcher grid options and allows the caller to change them.
 * APIs:
 * /list_options: List the various available grip options, has following columns
 * name: name of the grid
 * rows: number of rows in the grid
 * cols: number of columns in the grid
 * preview_count: number of previews available for this grid option. The preview uri
 * looks like /preview/<grid-name>/<preview index starting with 0>
 * is_default: true if this grid is currently active
 *
 * /preview: Opens a file stream for the grid preview
 *
 * /default_grid: Call update to set the current grid, with values
 * name: name of the grid to apply
 */
open class GridOptionsProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri, projection: Array<String>?, selection: String?,
        selectionArgs: Array<String>?, sortOrder: String?
    ): Cursor? {
        if (KEY_LIST_OPTIONS != uri.path) {
            return null
        }
        val cursor = MatrixCursor(arrayOf(
            KEY_NAME, KEY_ROWS, KEY_COLS, KEY_PREVIEW_COUNT, KEY_IS_DEFAULT))
        val idp = InvariantDeviceProfile.INSTANCE.get(context!!)
        for (gridOption in parseAllGridOptions()) {
            cursor.newRow()
                .add(KEY_NAME, gridOption.name)
                .add(KEY_ROWS, gridOption.numRows)
                .add(KEY_COLS, gridOption.numColumns)
                .add(KEY_PREVIEW_COUNT, 1)
                .add(KEY_IS_DEFAULT, idp.numColumns == gridOption.numColumns &&
                    idp.numRows == gridOption.numRows)
        }
        return cursor
    }

    private fun parseAllGridOptions(): List<GridOption> {
        val result = ArrayList<GridOption>()
        try {
            context!!.resources.getXml(R.xml.device_profiles).use { parser ->
                val depth = parser.depth
                var type: Int
                while (true) {
                    type = parser.next()
                    if (!((type != XmlPullParser.END_TAG || parser.depth > depth)
                            && type != XmlPullParser.END_DOCUMENT)) {
                        break
                    }
                    if (type == XmlPullParser.START_TAG && GridOption.TAG_NAME == parser.name) {
                        result.add(GridOption(context!!, Xml.asAttributeSet(parser)))
                    }
                }
            }
        } catch (e: IOException) {
            Log.e(TAG, "Error parsing device profile", e)
            return emptyList()
        } catch (e: XmlPullParserException) {
            Log.e(TAG, "Error parsing device profile", e)
            return emptyList()
        }
        return result
    }

    override fun getType(uri: Uri): String {
        val segments = uri.pathSegments
        if (segments.size > 0 && KEY_PREVIEW == segments[0]) {
            return MIME_TYPE_PNG
        }
        return "vnd.android.cursor.dir/launcher_grid"
    }

    override fun insert(uri: Uri, initialValues: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0

    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?
    ): Int {
        if (KEY_DEFAULT_GRID != uri.path) {
            return 0
        }

        val gridName = values!!.getAsString(KEY_NAME)
        // Verify that this is a valid grid option
        var match: GridOption? = null
        for (option in parseAllGridOptions()) {
            if (option.name == gridName) {
                match = option
                break
            }
        }
        if (match == null) {
            return 0
        }

        InvariantDeviceProfile.INSTANCE.get(context!!).setCurrentGrid(context!!, gridName)
        return 1
    }

    @Throws(FileNotFoundException::class)
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val segments = uri.pathSegments
        if (segments.size < 2 || KEY_PREVIEW != segments[0]) {
            throw FileNotFoundException("Invalid preview url")
        }
        val profileName = segments[1]
        if (TextUtils.isEmpty(profileName)) {
            throw FileNotFoundException("Invalid preview url")
        }

        val idp: InvariantDeviceProfile
        try {
            idp = InvariantDeviceProfile(context!!, profileName)
        } catch (e: Exception) {
            throw FileNotFoundException(e.message)
        }

        try {
            return openPipeHelper(uri, MIME_TYPE_PNG, null,
                UI_HELPER_EXECUTOR.submit(LauncherPreviewRenderer(context!!, idp)),
                BITMAP_WRITER)
        } catch (e: Exception) {
            throw FileNotFoundException(e.message)
        }
    }

    companion object {
        private const val TAG = "GridOptionsProvider"

        private const val KEY_NAME = "name"
        private const val KEY_ROWS = "rows"
        private const val KEY_COLS = "cols"
        private const val KEY_PREVIEW_COUNT = "preview_count"
        private const val KEY_IS_DEFAULT = "is_default"

        private const val KEY_LIST_OPTIONS = "/list_options"
        private const val KEY_DEFAULT_GRID = "/default_grid"

        private const val KEY_PREVIEW = "preview"
        private const val MIME_TYPE_PNG = "image/png"

        @JvmField
        val BITMAP_WRITER: PipeDataWriter<Future<Bitmap>> =
            object : PipeDataWriter<Future<Bitmap>> {
                override fun writeDataToPipe(
                    output: ParcelFileDescriptor, uri: Uri, s: String,
                    bundle: Bundle?, bitmap: Future<Bitmap>?
                ) {
                    try {
                        AutoCloseOutputStream(output).use { os ->
                            bitmap!!.get().compress(Bitmap.CompressFormat.PNG, 100, os)
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "fail to write to pipe", e)
                    }
                }
            }
    }
}
