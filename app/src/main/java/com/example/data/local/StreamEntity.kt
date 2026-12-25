package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.StreamProtocol
import com.example.data.StreamStatus

@Entity(tableName = "streams")
data class StreamEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val url: String,
    val protocol: String,
    val isFavorite: Boolean = false,
    val coverPath: String? = null,
    val status: String = StreamStatus.UNKNOWN.name,
    val latencyMs: Long? = null,
    val statusDetail: String? = null,
    val notes: String = "",
    val userAgent: String = "",
    val lastCheckedAt: Long? = null,
    val lastPlayedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val streamCode: String = "",
    val streamerName: String = "",
    val videoInfo: String = "",
    val autoNamed: Boolean = false
) {
    val protocolEnum: StreamProtocol
        get() = StreamProtocol.fromName(protocol)

    val statusEnum: StreamStatus
        get() = StreamStatus.fromName(status)
}
