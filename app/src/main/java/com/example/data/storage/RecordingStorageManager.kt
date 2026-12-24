package com.example.data.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.local.RecordingEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RecordingStorageManager(private val context: Context) {

    val recordingsDir: File
        get() = File(context.filesDir, "recordings").apply { if (!exists()) mkdirs() }

    fun createRecordingFile(streamName: String, extension: String): File {
        val safeName = streamName
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "live" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(recordingsDir, "${safeName}_${stamp}.$extension")
    }

    suspend fun deleteFile(path: String?) = withContext(Dispatchers.IO) {
        if (path.isNullOrBlank()) return@withContext
        try {
            val file = File(path)
            if (file.exists() && file.parentFile?.absolutePath == recordingsDir.absolutePath) {
                file.delete()
            }
        } catch (_: Exception) {
            Unit
        }
    }

    suspend fun getTotalSizeBytes(): Long = withContext(Dispatchers.IO) {
        recordingsDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    suspend fun exportToDownloads(recording: RecordingEntity): Boolean =
        withContext(Dispatchers.IO) {
            val source = File(recording.filePath)
            if (!source.exists() || source.length() <= 0L) return@withContext false
            val extension = source.extension.ifBlank { "ts" }
            val mimeType = when (extension.lowercase()) {
                "mp4" -> "video/mp4"
                "flv" -> "video/x-flv"
                else -> "video/mp2t"
            }
            val displayName = source.name
            return@withContext try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                        put(MediaStore.Downloads.MIME_TYPE, mimeType)
                        put(
                            MediaStore.Downloads.RELATIVE_PATH,
                            "${Environment.DIRECTORY_DOWNLOADS}/LiveStreamCatcher"
                        )
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: return@withContext false
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(source).use { input ->
                            input.copyTo(out, bufferSize = 32 * 1024)
                        }
                    } ?: return@withContext false
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    true
                } else {
                    val targetDir = File(
                        context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                        "LiveStreamCatcher"
                    ).apply { if (!exists()) mkdirs() }
                    val dest = File(targetDir, displayName)
                    FileInputStream(source).use { input ->
                        FileOutputStream(dest).use { out ->
                            input.copyTo(out, bufferSize = 32 * 1024)
                        }
                    }
                    true
                }
            } catch (_: Exception) {
                false
            }
        }

    fun shareRecordingFile(recording: RecordingEntity): Boolean {
        return try {
            val file = File(recording.filePath)
            if (!file.exists()) return false
            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val mimeType = when (file.extension.lowercase()) {
                "mp4" -> "video/mp4"
                "flv" -> "video/x-flv"
                else -> "video/mp2t"
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(
                intent,
                context.getString(R.string.chooser_share_file)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun formatDuration(durationMs: Long): String {
        val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 KB/s"
        val kb = bytesPerSec / 1024.0
        return if (kb < 1024.0) {
            String.format(Locale.US, "%.0f KB/s", kb)
        } else {
            String.format(Locale.US, "%.2f MB/s", kb / 1024.0)
        }
    }
}
