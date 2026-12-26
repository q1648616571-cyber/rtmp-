package com.example.data.repository

import com.example.data.local.RecordingDao
import com.example.data.local.RecordingEntity
import com.example.data.local.RecordingStatus
import com.example.data.storage.RecordingStorageManager
import kotlinx.coroutines.flow.Flow

class RecordingRepository(
    private val dao: RecordingDao,
    private val storageManager: RecordingStorageManager
) {
    val allRecordings: Flow<List<RecordingEntity>> = dao.observeAll()

    fun observeById(id: Long): Flow<RecordingEntity?> = dao.observeById(id)

    suspend fun getPendingAutoResume(): List<RecordingEntity> = dao.getPendingAutoResume()

    suspend fun insert(recording: RecordingEntity): Long = dao.insert(recording)

    suspend fun updateProgress(id: Long, sizeBytes: Long, durationMs: Long, reason: String) {
        dao.updateProgress(id, sizeBytes, durationMs, reason)
    }

    suspend fun finishRecording(
        id: Long,
        sizeBytes: Long,
        durationMs: Long,
        status: RecordingStatus,
        reason: String,
        keepAutoResume: Boolean = false
    ) {
        dao.finishRecording(
            id = id,
            sizeBytes = sizeBytes,
            durationMs = durationMs,
            status = status.name,
            reason = reason,
            autoResume = keepAutoResume,
            endedAt = System.currentTimeMillis()
        )
    }

    suspend fun clearAutoResume(id: Long) {
        dao.clearAutoResume(id)
    }

    suspend fun cleanupOrphans() {
        dao.markOrphanedRecordingsStopped()
    }

    suspend fun deleteRecording(recording: RecordingEntity) {
        storageManager.deleteFile(recording.filePath)
        dao.deleteById(recording.id)
    }

    suspend fun clearFailedOrEmpty(): Int {
        val list = dao.getFailedOrEmpty()
        list.forEach { rec ->
            storageManager.deleteFile(rec.filePath)
            dao.deleteById(rec.id)
        }
        return list.size
    }

    suspend fun exportToDownloads(recording: RecordingEntity): Boolean =
        storageManager.exportToDownloads(recording)

    fun shareRecording(recording: RecordingEntity): Boolean =
        storageManager.shareRecordingFile(recording)

    suspend fun getTotalStorageFormatted(): String =
        storageManager.formatBytes(storageManager.getTotalSizeBytes())
}
