package com.example.data.repository

import android.graphics.Bitmap
import android.net.Uri
import com.example.data.StreamMetadataExtractor
import com.example.data.StreamMetadataInfo
import com.example.data.StreamProtocol
import com.example.data.StreamStatus
import com.example.data.StreamUrlUtils
import com.example.data.local.StreamDao
import com.example.data.local.StreamEntity
import com.example.data.network.ProbeResult
import com.example.data.storage.CoverStorageManager
import kotlinx.coroutines.flow.Flow

data class SaveStreamResult(
    val streamId: Long,
    val mergedExisting: Boolean = false,
    val duplicateConflict: Boolean = false
)

class StreamRepository(
    private val dao: StreamDao,
    private val coverStorageManager: CoverStorageManager
) {
    val allStreams: Flow<List<StreamEntity>> = dao.observeAll()
    val favoriteStreams: Flow<List<StreamEntity>> = dao.observeFavorites()

    fun observeStream(id: Long): Flow<StreamEntity?> = dao.observeById(id)

    suspend fun getStreamById(id: Long): StreamEntity? = dao.getById(id)

    suspend fun getAllOnce(): List<StreamEntity> = dao.getAllOnce()

    private suspend fun findDuplicateByNormalizedUrl(
        cleanUrl: String,
        excludeId: Long? = null
    ): StreamEntity? {
        val exact = dao.getByUrl(cleanUrl)
        if (exact != null && exact.id != excludeId) return exact
        val normalized = StreamUrlUtils.normalizeUrlForDedupe(cleanUrl)
        return dao.getAllOnce().firstOrNull { candidate ->
            candidate.id != excludeId &&
                StreamUrlUtils.normalizeUrlForDedupe(candidate.url) == normalized
        }
    }

    suspend fun addStream(
        name: String,
        url: String,
        notes: String = "",
        userAgent: String = ""
    ): SaveStreamResult {
        val cleanUrl = url.trim()
        val protocol = StreamUrlUtils.detectProtocol(cleanUrl)
        val urlMeta = StreamMetadataExtractor.extractFromUrl(cleanUrl)
        val userTypedName = name.trim()
        val finalName = userTypedName.ifEmpty {
            urlMeta.buildDisplayName() ?: StreamUrlUtils.suggestNameFromUrl(cleanUrl)
        }
        val autoNamed = userTypedName.isEmpty() || StreamMetadataExtractor.isGenericName(userTypedName, cleanUrl)

        val existing = findDuplicateByNormalizedUrl(cleanUrl)
        if (existing != null) {
            dao.update(
                existing.copy(
                    name = if (userTypedName.isNotEmpty()) userTypedName else existing.name,
                    url = cleanUrl,
                    protocol = protocol.name,
                    notes = notes.trim().ifEmpty { existing.notes },
                    userAgent = userAgent.trim().ifEmpty { existing.userAgent },
                    streamCode = urlMeta.streamId.orEmpty().ifEmpty { existing.streamCode },
                    streamerName = urlMeta.nickname.orEmpty().ifEmpty { existing.streamerName },
                    autoNamed = if (userTypedName.isNotEmpty()) autoNamed else existing.autoNamed
                )
            )
            return SaveStreamResult(streamId = existing.id, mergedExisting = true)
        }

        val id = dao.insert(
            StreamEntity(
                name = finalName,
                url = cleanUrl,
                protocol = protocol.name,
                notes = notes.trim(),
                userAgent = userAgent.trim(),
                createdAt = System.currentTimeMillis(),
                streamCode = urlMeta.streamId.orEmpty(),
                streamerName = urlMeta.nickname.orEmpty(),
                autoNamed = autoNamed
            )
        )
        return SaveStreamResult(streamId = id, mergedExisting = false)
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
    ): SaveStreamResult {
        val cleanUrl = newUrl.trim()
        val duplicate = findDuplicateByNormalizedUrl(cleanUrl, excludeId = stream.id)
        if (duplicate != null) {
            return SaveStreamResult(streamId = duplicate.id, duplicateConflict = true)
        }

        val protocol: StreamProtocol = StreamUrlUtils.detectProtocol(cleanUrl)
        val urlMeta = StreamMetadataExtractor.extractFromUrl(cleanUrl)
        val userTypedName = newName.trim()
        val finalName = userTypedName.ifEmpty {
            urlMeta.buildDisplayName() ?: StreamUrlUtils.suggestNameFromUrl(cleanUrl)
        }
        val autoNamed = userTypedName.isEmpty() ||
            (userTypedName == stream.name && stream.autoNamed)

        dao.update(
            stream.copy(
                name = finalName,
                url = cleanUrl,
                protocol = protocol.name,
                notes = newNotes.trim(),
                userAgent = newUserAgent.trim(),
                streamCode = urlMeta.streamId.orEmpty().ifEmpty { stream.streamCode },
                streamerName = urlMeta.nickname.orEmpty().ifEmpty { stream.streamerName },
                autoNamed = autoNamed
            )
        )
        return SaveStreamResult(streamId = stream.id)
    }

    suspend fun importM3uEntries(entries: List<StreamUrlUtils.ParsedM3uEntry>): Int {
        var added = 0
        val now = System.currentTimeMillis()
        val existingNormalized = dao.getAllOnce()
            .map { StreamUrlUtils.normalizeUrlForDedupe(it.url) }
            .toMutableSet()

        entries.forEachIndexed { index, entry ->
            val norm = StreamUrlUtils.normalizeUrlForDedupe(entry.url)
            if (existingNormalized.add(norm)) {
                val protocol = StreamUrlUtils.detectProtocol(entry.url)
                val urlMeta = StreamMetadataExtractor.extractFromUrl(entry.url)
                val autoNamed = StreamMetadataExtractor.isGenericName(entry.name, entry.url)
                dao.insert(
                    StreamEntity(
                        name = entry.name,
                        url = entry.url,
                        protocol = protocol.name,
                        createdAt = now + index,
                        streamCode = urlMeta.streamId.orEmpty(),
                        streamerName = urlMeta.nickname.orEmpty(),
                        autoNamed = autoNamed
                    )
                )
                added++
            }
        }
        return added
    }

    suspend fun importBackupStreams(streams: List<StreamEntity>): Int {
        var added = 0
        val existingNormalized = dao.getAllOnce()
            .map { StreamUrlUtils.normalizeUrlForDedupe(it.url) }
            .toMutableSet()

        streams.forEach { incoming ->
            val norm = StreamUrlUtils.normalizeUrlForDedupe(incoming.url)
            if (existingNormalized.add(norm)) {
                dao.insert(incoming.copy(id = 0L))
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
            detail = "正在检测直播状态…",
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
        applyExtractedMetadata(id, result.metadata)
    }

    suspend fun updateLiveStatus(id: Long, status: StreamStatus, detail: String) {
        val current = dao.getById(id) ?: return
        dao.updateProbeStatus(
            id = id,
            status = status.name,
            latencyMs = if (status == StreamStatus.OFFLINE) null else current.latencyMs,
            detail = detail,
            checkedAt = System.currentTimeMillis()
        )
    }

    suspend fun applyExtractedMetadata(id: Long, meta: StreamMetadataInfo) {
        val current = dao.getById(id) ?: return
        val newCode = meta.streamId?.takeIf { it.isNotBlank() } ?: current.streamCode
        val newNick = meta.nickname?.takeIf { it.isNotBlank() } ?: current.streamerName
        val newVideo = meta.videoInfo?.takeIf { it.isNotBlank() } ?: current.videoInfo

        val canAutoRename = current.autoNamed || StreamMetadataExtractor.isGenericName(current.name, current.url)
        val mergedDisplay = StreamMetadataInfo(
            streamId = newCode.takeIf { it.isNotBlank() },
            nickname = newNick.takeIf { it.isNotBlank() }
        ).buildDisplayName()

        val updatedName = if (canAutoRename && !mergedDisplay.isNullOrBlank()) {
            mergedDisplay
        } else {
            current.name
        }

        if (updatedName != current.name ||
            newCode != current.streamCode ||
            newNick != current.streamerName ||
            newVideo != current.videoInfo
        ) {
            dao.updateIdentity(
                id = id,
                name = updatedName,
                streamCode = newCode,
                streamerName = newNick,
                videoInfo = newVideo,
                autoNamed = canAutoRename
            )
        }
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
