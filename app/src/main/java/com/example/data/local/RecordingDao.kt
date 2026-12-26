package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RecordingDao {
    @Query("SELECT * FROM recordings ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<RecordingEntity>>

    @Query("SELECT * FROM recordings WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<RecordingEntity?>

    @Query("SELECT * FROM recordings WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): RecordingEntity?

    @Query("SELECT * FROM recordings WHERE autoResume = 1 AND status = 'RECORDING'")
    suspend fun getPendingAutoResume(): List<RecordingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(recording: RecordingEntity): Long

    @Query("UPDATE recordings SET fileSizeBytes = :sizeBytes, durationMs = :durationMs, endReason = :reason WHERE id = :id")
    suspend fun updateProgress(id: Long, sizeBytes: Long, durationMs: Long, reason: String)

    @Query("UPDATE recordings SET fileSizeBytes = :sizeBytes, durationMs = :durationMs, status = :status, endReason = :reason, autoResume = :autoResume, endedAt = :endedAt WHERE id = :id")
    suspend fun finishRecording(
        id: Long,
        sizeBytes: Long,
        durationMs: Long,
        status: String,
        reason: String,
        autoResume: Boolean,
        endedAt: Long
    )

    @Query("UPDATE recordings SET autoResume = 0 WHERE id = :id")
    suspend fun clearAutoResume(id: Long)

    @Query("UPDATE recordings SET status = :status, endReason = :reason, autoResume = 0, endedAt = :endedAt WHERE status = 'RECORDING' AND autoResume = 0")
    suspend fun markOrphanedRecordingsStopped(
        status: String = RecordingStatus.STOPPED.name,
        reason: String = "任务意外中断",
        endedAt: Long = System.currentTimeMillis()
    )

    @Query("SELECT * FROM recordings WHERE status = 'FAILED' OR fileSizeBytes = 0")
    suspend fun getFailedOrEmpty(): List<RecordingEntity>

    @Query("DELETE FROM recordings WHERE id = :id")
    suspend fun deleteById(id: Long)
}
