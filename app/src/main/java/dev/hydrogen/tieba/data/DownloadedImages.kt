package dev.hydrogen.tieba.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.IOException

internal data class DownloadItem(val uri: Uri, val name: String, val mime: String, val size: Long, val seconds: Long)

internal fun isSavedImage(name: String, mime: String, size: Long): Boolean =
    name.startsWith("HTieBa_") && '/' !in name && '\\' !in name && mime.startsWith("image/") && size > 0

internal fun savedImages(context: Context): List<DownloadItem> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
    val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
    val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED)
    val where = "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.IS_PENDING}=0"
    val folder = "${Environment.DIRECTORY_DOWNLOADS}/${DownloadStorage.FOLDER}/"
    val cursor = context.contentResolver.query(collection, columns, where, arrayOf(folder),
        "${MediaStore.MediaColumns.DATE_ADDED} DESC, ${MediaStore.MediaColumns._ID} DESC") ?: throw IOException()
    return cursor.use {
        buildList {
            while (it.moveToNext()) {
                val name = it.getString(1) ?: continue
                val mime = it.getString(2) ?: continue
                val size = it.getLong(3)
                if (isSavedImage(name, mime, size)) add(DownloadItem(ContentUris.withAppendedId(collection, it.getLong(0)),
                    name, mime, size, it.getLong(4)))
            }
        }
    }
}
