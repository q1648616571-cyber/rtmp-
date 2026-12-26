package com.example.data.storage

import com.example.data.StreamProtocol
import com.example.data.StreamUrlUtils
import com.example.data.local.StreamEntity
import org.json.JSONArray
import org.json.JSONObject

object StreamBackupManager {

    private const val BACKUP_VERSION = 1

    fun encodeStreamsToJson(streams: List<StreamEntity>): String {
        val array = JSONArray()
        streams.forEach { s ->
            val obj = JSONObject().apply {
                put("name", s.name)
                put("url", s.url)
                put("protocol", s.protocol)
                put("isFavorite", s.isFavorite)
                put("notes", s.notes)
                put("userAgent", s.userAgent)
                put("streamCode", s.streamCode)
                put("streamerName", s.streamerName)
                put("autoNamed", s.autoNamed)
            }
            array.put(obj)
        }
        val root = JSONObject().apply {
            put("app", "LiveStreamCatcher")
            put("version", BACKUP_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("streams", array)
        }
        return root.toString(2)
    }

    fun decodeStreamsFromJson(rawJson: String): List<StreamEntity> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        return try {
            val array = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                JSONObject(trimmed).optJSONArray("streams") ?: return emptyList()
            }
            val now = System.currentTimeMillis()
            val result = mutableListOf<StreamEntity>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (!StreamUrlUtils.isValidStreamUrl(url)) continue
                val protocol = obj.optString("protocol")
                    .takeIf { it.isNotBlank() }
                    ?.let { StreamProtocol.fromName(it).name }
                    ?: StreamUrlUtils.detectProtocol(url).name
                val name = obj.optString("name").trim()
                    .ifEmpty { StreamUrlUtils.suggestNameFromUrl(url) }
                result.add(
                    StreamEntity(
                        name = name,
                        url = url,
                        protocol = protocol,
                        isFavorite = obj.optBoolean("isFavorite", false),
                        notes = obj.optString("notes", ""),
                        userAgent = obj.optString("userAgent", ""),
                        streamCode = obj.optString("streamCode", ""),
                        streamerName = obj.optString("streamerName", ""),
                        autoNamed = obj.optBoolean("autoNamed", false),
                        createdAt = now + i
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }
}
