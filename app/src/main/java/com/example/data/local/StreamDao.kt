package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface StreamDao {
    @Query("SELECT * FROM streams ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<StreamEntity>>

    @Query("SELECT * FROM streams WHERE isFavorite = 1 ORDER BY createdAt DESC")
    fun observeFavorites(): Flow<List<StreamEntity>>

    @Query("SELECT * FROM streams WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<StreamEntity?>

    @Query("SELECT * FROM streams WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): StreamEntity?

    @Query("SELECT * FROM streams")
    suspend fun getAllOnce(): List<StreamEntity>

    @Query("SELECT * FROM streams WHERE url = :url LIMIT 1")
    suspend fun getByUrl(url: String): StreamEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(stream: StreamEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(streams: List<StreamEntity>): List<Long>

    @Update
    suspend fun update(stream: StreamEntity)

    @Query("UPDATE streams SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: Long, isFavorite: Boolean)

    @Query("UPDATE streams SET coverPath = :coverPath WHERE id = :id")
    suspend fun updateCover(id: Long, coverPath: String?)

    @Query("UPDATE streams SET coverPath = NULL")
    suspend fun clearAllCovers()

    @Query("UPDATE streams SET status = :status, latencyMs = :latencyMs, statusDetail = :detail, lastCheckedAt = :checkedAt WHERE id = :id")
    suspend fun updateProbeStatus(
        id: Long,
        status: String,
        latencyMs: Long?,
        detail: String?,
        checkedAt: Long
    )

    @Query(
        """
        UPDATE streams
        SET name = :name,
            streamCode = :streamCode,
            streamerName = :streamerName,
            videoInfo = :videoInfo,
            autoNamed = :autoNamed
        WHERE id = :id
        """
    )
    suspend fun updateIdentity(
        id: Long,
        name: String,
        streamCode: String,
        streamerName: String,
        videoInfo: String,
        autoNamed: Boolean
    )

    @Query("UPDATE streams SET lastPlayedAt = :playedAt WHERE id = :id")
    suspend fun markPlayed(id: Long, playedAt: Long)

    @Query("DELETE FROM streams WHERE id = :id")
    suspend fun deleteById(id: Long)
}
