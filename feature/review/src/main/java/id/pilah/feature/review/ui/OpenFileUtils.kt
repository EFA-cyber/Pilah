package id.pilah.feature.review.ui

import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/** Buka file dengan aplikasi yang sesuai. Prioritaskan URI MediaStore agar kompatibel dengan semua app. */
internal fun openFile(context: Context, path: String) {
    val file = File(path)
    if (!file.exists()) {
        Toast.makeText(context, "File tidak ditemukan", Toast.LENGTH_SHORT).show()
        return
    }
    val ext = file.extension.lowercase()
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"

    // Gunakan MediaStore URI jika tersedia — lebih kompatibel dengan semua app
    val mediaUri = queryMediaStoreUri(context, path)

    val (uri, needsGrantFlag) = if (mediaUri != null) {
        mediaUri to false
    } else {
        val fpUri = try {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } catch (e: Exception) {
            Toast.makeText(context, "Tidak dapat membuka file", Toast.LENGTH_SHORT).show()
            return
        }
        fpUri to true
    }

    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime)
        if (needsGrantFlag) addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Tidak ada aplikasi untuk membuka .$ext", Toast.LENGTH_SHORT).show()
    }
}

private fun queryMediaStoreUri(context: Context, path: String): Uri? {
    val selection = MediaStore.MediaColumns.DATA + "=?"
    val args = arrayOf(path)
    val idCol = arrayOf(MediaStore.MediaColumns._ID)

    val collections = listOf(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        MediaStore.Files.getContentUri("external"),
    )
    for (col in collections) {
        context.contentResolver.query(col, idCol, selection, args, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(0)
                return ContentUris.withAppendedId(col, id)
            }
        }
    }
    return null
}
