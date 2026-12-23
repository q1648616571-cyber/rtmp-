package com.example.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class CoverStorageManager(private val context: Context) {

    private val coversDir: File
        get() = File(context.filesDir, "covers").apply { if (!exists()) mkdirs() }

    suspend fun saveBitmapCover(streamId: Long, bitmap: Bitmap): String? =
        withContext(Dispatchers.IO) {
            try {
                deleteExistingCoversForStream(streamId)
                val target = File(coversDir, "cover_${streamId}_${System.currentTimeMillis()}.jpg")
                FileOutputStream(target).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                    out.flush()
                }
                target.absolutePath
            } catch (_: Exception) {
                null
            }
        }

    suspend fun saveUriCover(streamId: Long, uri: Uri): String? =
        withContext(Dispatchers.IO) {
            try {
                val inputStream = context.contentResolver.openInputStream(uri) ?: return@withContext null
                val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                val bytes = inputStream.use { it.readBytes() }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOptions)

                val maxDim = 1280
                var sampleSize = 1
                while (boundsOptions.outWidth / sampleSize > maxDim ||
                    boundsOptions.outHeight / sampleSize > maxDim
                ) {
                    sampleSize *= 2
                }
                val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
                    ?: return@withContext null
                val saved = saveBitmapCover(streamId, bitmap)
                bitmap.recycle()
                saved
            } catch (_: Exception) {
                null
            }
        }

    suspend fun deleteCoverFile(path: String?) = withContext(Dispatchers.IO) {
        if (path.isNullOrBlank()) return@withContext
        try {
            val file = File(path)
            if (file.exists() && file.parentFile?.absolutePath == coversDir.absolutePath) {
                file.delete()
            }
        } catch (_: Exception) {
            Unit
        }
    }

    private fun deleteExistingCoversForStream(streamId: Long) {
        val prefix = "cover_${streamId}_"
        coversDir.listFiles()
            ?.filter { it.name.startsWith(prefix) }
            ?.forEach { it.delete() }
    }

    suspend fun getCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        coversDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    suspend fun clearAllCovers() = withContext(Dispatchers.IO) {
        coversDir.listFiles()?.forEach { it.delete() }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format("%.2f MB", mb)
    }
}
