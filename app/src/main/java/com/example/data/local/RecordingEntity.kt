package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.StreamProtocol

enum class RecordingStatus {
    RECORDING,
    COMPLETED,
    STOPPED,
    FAILED;

    companion object {
        fun fromName(name: String): RecordingStatus =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: FAILED
    }
}

@Entity(tableName = "recordings")
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val streamId: Long,
    val streamName: String,
    val streamUrl: String,
    val protocol: String,
    val filePath: String,
    val fileSizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val status: String = RecordingStatus.RECORDING.name,
    val endReason: String = "正在录制",
    val autoResume: Boolean = false,
    val userAgent: String = "",
    val startedAt: Long = System.currentTimeMillis(),
    val endedAt: Long? = null
) {
    val protocolEnum: StreamProtocol
        get() = StreamProtocol.fromName(protocol)

    val statusEnum: RecordingStatus
        get() = RecordingStatus.fromName(status)
}
