package com.example.data.repository

import android.graphics.Bitmap
import android.net.Uri
import com.example.data.StreamProtocol
import com.example.data.StreamStatus
import com.example.data.StreamUrlUtils
import com.example.data.local.StreamDao
import com.example.data.local.StreamEntity
import com.example.data.network.ProbeResult
import com.example.data.storage.CoverStorageManager
import kotlinx.coroutines.flow.Flow

class StreamRepository(
    private val dao: StreamDao,
    private val coverStorageManager: CoverStorageManager
) {
    val allStreams: Flow<List<StreamEntity>> = dao.observeAll()
    val favoriteStreams: Flow<List<StreamEntity>> = dao.observeFavorites()

    fun observeStream(id: Long): Flow<StreamEntity?> = dao.observeById(id)

    suspend fun getStreamById(id: Long): StreamEntity? = dao.getById(id)

    suspend fun getAllOnce(): List<StreamEntity> = dao.getAllOnce()

    suspend fun addStream(
        name: String,
        url: String,
        notes: String = "",
        userAgent: String = ""
    ): Long {
        val cleanUrl = url.trim()
        val protocol = StreamUrlUtils.detectProtocol(cleanUrl)
        val finalName = name.trim().ifEmpty { StreamUrlUtils.suggestNameFromUrl(cleanUrl) }
        val existing = dao.getByUrl(cleanUrl)
        if (existing != null) {
            dao.update(
                existing.copy(
                    name = finalName,
                    protocol = protocol.name,
                    notes = notes.trim(),
                    userAgent = userAgent.trim()
                )
            )
            return existing.id
        }
        return dao.insert(
            StreamEntity(
                name = finalName,
                url = cleanUrl,
                protocol = protocol.name,
                notes = notes.trim(),
                userAgent = userAgent.trim(),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun restoreStream(stream: StreamEntity): Long {
        return dao.insert(stream)
    }

    suspend fun updateStream(
        stream: StreamEntity,
        newName: String,
        newUrl: String,
        newNotes: String,
        newUserAgent: String
    ) {
        val cleanUrl = newUrl.trim()
        val protocol: StreamProtocol = StreamUrlUtils.detectProtocol(cleanUrl)
        val finalName = newName.trim().ifEmpty { StreamUrlUtils.suggestNameFromUrl(cleanUrl) }
        dao.update(
            stream.copy(
                name = finalName,
                url = cleanUrl,
                protocol = protocol.name,
                notes = newNotes.trim(),
                userAgent = newUserAgent.trim()
            )
        )
    }

    suspend fun importM3uEntries(entries: List<StreamUrlUtils.ParsedM3uEntry>): Int {
        var added = 0
        val now = System.currentTimeMillis()
        entries.forEachIndexed { index, entry ->
            if (dao.getByUrl(entry.url) == null) {
                val protocol = StreamUrlUtils.detectProtocol(entry.url)
                dao.insert(
                    StreamEntity(
                        name = entry.name,
                        url = entry.url,
                        protocol = protocol.name,
                        createdAt = now + index
                    )
                )
                added++
            }
        }
        return added
    }

    suspend fun setFavorite(id: Long, favorite: Boolean) {
        dao.setFavorite(id, favorite)
    }

    suspend fun markChecking(id: Long) {
        dao.updateProbeStatus(
            id = id,
            status = StreamStatus.CHECKING.name,
            latencyMs = null,
            detail = "正在连接测试…",
            checkedAt = System.currentTimeMillis()
        )
    }

    suspend fun saveProbeResult(id: Long, result: ProbeResult) {
        dao.updateProbeStatus(
            id = id,
            status = result.status.name,
            latencyMs = result.latencyMs,
            detail = result.detail,
            checkedAt = System.currentTimeMillis()
        )
    }

    suspend fun markPlayed(id: Long) {
        dao.markPlayed(id, System.currentTimeMillis())
    }

    suspend fun saveScreenshotCover(streamId: Long, bitmap: Bitmap): String? {
        val path = coverStorageManager.saveBitmapCover(streamId, bitmap) ?: return null
        dao.updateCover(streamId, path)
        return path
    }

    suspend fun saveCustomCover(streamId: Long, uri: Uri): String? {
        val path = coverStorageManager.saveUriCover(streamId, uri) ?: return null
        dao.updateCover(streamId, path)
        return path
    }

    suspend fun resetCover(streamId: Long) {
        val current = dao.getById(streamId)
        coverStorageManager.deleteCoverFile(current?.coverPath)
        dao.updateCover(streamId, null)
    }

    suspend fun deleteStream(stream: StreamEntity, deleteCover: Boolean = true) {
        if (deleteCover) {
            coverStorageManager.deleteCoverFile(stream.coverPath)
        }
        dao.deleteById(stream.id)
    }

    suspend fun getCoverCacheSizeFormatted(): String =
        coverStorageManager.formatBytes(coverStorageManager.getCacheSizeBytes())

    suspend fun clearAllCovers() {
        coverStorageManager.clearAllCovers()
        dao.clearAllCovers()
    }
}
