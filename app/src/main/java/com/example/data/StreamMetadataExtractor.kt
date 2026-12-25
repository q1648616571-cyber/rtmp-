package com.example.data

import okhttp3.Headers
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class StreamMetadataInfo(
    val streamId: String? = null,
    val nickname: String? = null,
    val videoInfo: String? = null
) {
    val hasIdentity: Boolean
        get() = !streamId.isNullOrBlank() || !nickname.isNullOrBlank()

    fun merge(other: StreamMetadataInfo?): StreamMetadataInfo {
        if (other == null) return this
        return StreamMetadataInfo(
            streamId = this.streamId?.takeIf { it.isNotBlank() } ?: other.streamId?.takeIf { it.isNotBlank() },
            nickname = this.nickname?.takeIf { it.isNotBlank() } ?: other.nickname?.takeIf { it.isNotBlank() },
            videoInfo = this.videoInfo?.takeIf { it.isNotBlank() } ?: other.videoInfo?.takeIf { it.isNotBlank() }
        )
    }

    fun buildDisplayName(): String? {
        val nick = nickname?.trim()?.takeIf { it.isNotEmpty() }
        val id = streamId?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            nick != null && id != null -> {
                if (nick.contains(id, ignoreCase = true)) nick else "$nick ($id)"
            }
            nick != null -> nick
            id != null -> "直播间 $id"
            else -> null
        }
    }
}

object StreamMetadataExtractor {

    private val ID_PARAM_KEYS = setOf(
        "room_id", "roomid", "stream_id", "streamid", "live_id", "liveid",
        "anchor_id", "anchorid", "uid", "cid", "channel_id", "channel",
        "room", "id", "rid", "sid"
    )

    private val NICKNAME_PARAM_KEYS = setOf(
        "nickname", "nick", "room_name", "roomname", "anchor_name", "anchorname",
        "anchor", "streamer", "title", "name", "user_name", "username",
        "author", "artist", "display_name", "displayname", "service_name", "user"
    )

    private val GENERIC_PATH_SEGMENTS = setOf(
        "live", "index", "master", "playlist", "stream", "streams", "hls", "flv",
        "rtmp", "rtmps", "app", "origin", "play", "video", "videos", "tv",
        "channel", "channels", "api", "cdn", "media", "watch", "room", "v1", "v2", "v3",
        "pull", "push", "broadcast", "feed", "hd", "sd", "uhd", "fhd", "chunklist"
    )

    private val AMF_ID_KEYS = setOf(
        "stream_id", "streamid", "room_id", "roomid", "live_id", "liveid",
        "anchor_id", "anchorid", "channel_id", "uid", "id"
    )

    private val AMF_NICK_KEYS = setOf(
        "title", "nickname", "nick", "anchor", "anchor_name", "streamer",
        "author", "artist", "username", "room_name", "service_name",
        "icy-name", "name", "description", "comment"
    )

    fun extractFromUrl(rawUrl: String): StreamMetadataInfo {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return StreamMetadataInfo()
        return try {
            val uri = URI(trimmed)
            var foundId: String? = null
            var foundNick: String? = null

            val query = uri.rawQuery
            if (!query.isNullOrBlank()) {
                query.split('&').forEach { pair ->
                    val idx = pair.indexOf('=')
                    if (idx > 0 && idx + 1 < pair.length) {
                        val key = safeDecode(pair.substring(0, idx)).lowercase()
                        val value = sanitizeValue(safeDecode(pair.substring(idx + 1)))
                        if (value != null) {
                            if (foundId == null && key in ID_PARAM_KEYS) {
                                foundId = value
                            } else if (foundNick == null && key in NICKNAME_PARAM_KEYS) {
                                foundNick = value
                            }
                        }
                    }
                }
            }

            if (foundId == null) {
                val segments = uri.rawPath
                    ?.split('/')
                    ?.map { safeDecode(it).substringBefore('.').trim() }
                    ?.filter { it.isNotEmpty() }
                    .orEmpty()
                // Prefer numeric or ID-like segments scanning from the end
                foundId = segments.asReversed().firstOrNull { seg ->
                    val lower = seg.lowercase()
                    lower !in GENERIC_PATH_SEGMENTS &&
                        seg.length in 3..32 &&
                        seg.any { it.isDigit() }
                } ?: segments.asReversed().firstOrNull { seg ->
                    val lower = seg.lowercase()
                    lower !in GENERIC_PATH_SEGMENTS && seg.length in 3..28
                }
            }

            StreamMetadataInfo(streamId = foundId, nickname = foundNick)
        } catch (_: Exception) {
            StreamMetadataInfo()
        }
    }

    fun extractFromHeaders(headers: Headers): StreamMetadataInfo {
        var foundId: String? = null
        var foundNick: String? = null

        val nickHeaderKeys = listOf(
            "icy-name", "x-stream-title", "x-room-name", "x-anchor-name",
            "x-nickname", "x-stream-name", "icy-description"
        )
        for (key in nickHeaderKeys) {
            val raw = headers[key] ?: continue
            val value = sanitizeValue(tryFixEncoding(raw))
            if (value != null) {
                foundNick = value
                break
            }
        }

        val idHeaderKeys = listOf(
            "x-room-id", "x-stream-id", "x-anchor-id", "x-live-id", "x-channel-id"
        )
        for (key in idHeaderKeys) {
            val value = sanitizeValue(headers[key])
            if (value != null) {
                foundId = value
                break
            }
        }

        if (foundNick == null) {
            val disp = headers["Content-Disposition"]
            if (!disp.isNullOrBlank()) {
                val match = Regex("""filename\*?=(?:UTF-8'')?["']?([^"';]+)["']?""", RegexOption.IGNORE_CASE)
                    .find(disp)
                val fileName = match?.groupValues?.getOrNull(1)
                    ?.let { safeDecode(it).substringBeforeLast('.') }
                foundNick = sanitizeValue(fileName)
            }
        }

        return StreamMetadataInfo(streamId = foundId, nickname = foundNick)
    }

    fun extractFromHlsPlaylist(playlist: String): StreamMetadataInfo {
        var foundId: String? = null
        var foundNick: String? = null

        val sessionDataRegex = Regex("""#EXT-X-SESSION-DATA:.*DATA-ID="([^"]+)".*VALUE="([^"]+)"""", RegexOption.IGNORE_CASE)
        val attrRegex = Regex("""([a-zA-Z0-9_-]+)="([^"]+)"""")
        val commentKvRegex = Regex("""(room_id|stream_id|nickname|nick|anchor|title|name)\s*[:=]\s*([^\r\n,;"']+)""", RegexOption.IGNORE_CASE)

        for (rawLine in playlist.lineSequence()) {
            val line = rawLine.trim()
            if (!line.startsWith("#")) continue

            if (line.startsWith("#EXT-X-SESSION-DATA", ignoreCase = true)) {
                val match = sessionDataRegex.find(line)
                if (match != null) {
                    val key = match.groupValues[1].lowercase()
                    val value = sanitizeValue(match.groupValues[2])
                    if (value != null) {
                        if (foundId == null && (key.contains("id") || key.contains("room"))) {
                            foundId = value
                        } else if (foundNick == null && (key.contains("title") || key.contains("name") || key.contains("nick") || key.contains("anchor") || key.contains("author"))) {
                            foundNick = value
                        }
                    }
                }
            } else if (line.startsWith("#EXTINF", ignoreCase = true)) {
                attrRegex.findAll(line).forEach { m ->
                    val k = m.groupValues[1].lowercase()
                    val v = sanitizeValue(m.groupValues[2]) ?: return@forEach
                    if (foundId == null && (k == "tvg-id" || k == "room-id" || k == "stream-id")) {
                        foundId = v
                    } else if (foundNick == null && (k == "tvg-name" || k == "nickname" || k == "title" || k == "anchor")) {
                        foundNick = v
                    }
                }
            } else if (!line.startsWith("#EXTM3U") && !line.startsWith("#EXT-X-STREAM-INF") &&
                !line.startsWith("#EXT-X-MEDIA-SEQUENCE") && !line.startsWith("#EXT-X-TARGETDURATION")
            ) {
                commentKvRegex.findAll(line).forEach { m ->
                    val k = m.groupValues[1].lowercase()
                    val v = sanitizeValue(m.groupValues[2]) ?: return@forEach
                    if (foundId == null && k in ID_PARAM_KEYS) {
                        foundId = v
                    } else if (foundNick == null && k in NICKNAME_PARAM_KEYS) {
                        foundNick = v
                    }
                }
            }
            if (foundId != null && foundNick != null) break
        }

        return StreamMetadataInfo(streamId = foundId, nickname = foundNick)
    }

    /**
     * Parses FLV header + AMF0 script tag (onMetaData) from the first few kilobytes of an HTTP-FLV stream.
     */
    fun extractFromFlvHeader(bytes: ByteArray): StreamMetadataInfo {
        if (bytes.size < 24) return StreamMetadataInfo()
        if (bytes[0] != 'F'.code.toByte() || bytes[1] != 'L'.code.toByte() || bytes[2] != 'V'.code.toByte()) {
            return StreamMetadataInfo()
        }
        val headerSize = readUInt32BE(bytes, 5).toInt()
        var pos = headerSize + 4 // skip PreviousTagSize0
        var scannedTags = 0

        while (pos + 11 < bytes.size && scannedTags < 6) {
            val tagType = bytes[pos].toInt() and 0xFF
            val dataSize = readUInt24BE(bytes, pos + 1)
            val dataStart = pos + 11
            if (tagType == 18 && dataSize > 0) {
                val dataEnd = (dataStart + dataSize).coerceAtMost(bytes.size)
                val parsed = parseAmf0ScriptData(bytes, dataStart, dataEnd)
                if (parsed.hasIdentity) return parsed
            }
            pos = dataStart + dataSize + 4
            scannedTags++
        }
        return StreamMetadataInfo()
    }

    private fun parseAmf0ScriptData(data: ByteArray, start: Int, end: Int): StreamMetadataInfo {
        var idx = start
        var foundId: String? = null
        var foundNick: String? = null

        fun readU16(): Int {
            if (idx + 2 > end) return -1
            val v = ((data[idx].toInt() and 0xFF) shl 8) or (data[idx + 1].toInt() and 0xFF)
            idx += 2
            return v
        }

        fun readString(len: Int): String? {
            if (len < 0 || idx + len > end) return null
            val s = String(data, idx, len, StandardCharsets.UTF_8)
            idx += len
            return s
        }

        // First value is usually string "onMetaData" (marker 0x02)
        if (idx >= end || (data[idx].toInt() and 0xFF) != 0x02) return StreamMetadataInfo()
        idx++
        val eventLen = readU16()
        if (eventLen < 0) return StreamMetadataInfo()
        readString(eventLen) // skip name

        if (idx >= end) return StreamMetadataInfo()
        val objType = data[idx++].toInt() and 0xFF
        if (objType == 0x08) {
            // ECMA Array: skip 4-byte count
            if (idx + 4 > end) return StreamMetadataInfo()
            idx += 4
        } else if (objType != 0x03) {
            return StreamMetadataInfo()
        }

        var maxProps = 80
        while (idx + 3 <= end && maxProps-- > 0) {
            val keyLen = readU16()
            if (keyLen <= 0) break // 0x0000 0x09 end-of-object marker
            val key = readString(keyLen)?.lowercase() ?: break
            if (idx >= end) break
            val valType = data[idx++].toInt() and 0xFF
            var extractedVal: String? = null
            when (valType) {
                0x00 -> { // Number (IEEE 754 double)
                    if (idx + 8 > end) break
                    val bits = (0 until 8).fold(0L) { acc, shift ->
                        (acc shl 8) or (data[idx + shift].toLong() and 0xFFL)
                    }
                    idx += 8
                    val num = java.lang.Double.longBitsToDouble(bits)
                    if (num > 0 && num == num.toLong().toDouble() && key in AMF_ID_KEYS) {
                        extractedVal = num.toLong().toString()
                    }
                }
                0x01 -> { // Boolean
                    if (idx + 1 > end) break
                    idx += 1
                }
                0x02 -> { // String
                    val strLen = readU16()
                    if (strLen < 0) break
                    extractedVal = sanitizeValue(readString(strLen))
                }
                0x0C -> { // LongString
                    if (idx + 4 > end) break
                    val strLen = readUInt32BE(data, idx).toInt()
                    idx += 4
                    if (strLen < 0 || idx + strLen > end) break
                    extractedVal = sanitizeValue(readString(strLen))
                }
                else -> break // Stop cleanly on nested complex AMF values
            }

            if (extractedVal != null) {
                if (foundId == null && key in AMF_ID_KEYS) {
                    foundId = extractedVal
                } else if (foundNick == null && key in AMF_NICK_KEYS) {
                    foundNick = extractedVal
                }
            }
        }

        return StreamMetadataInfo(streamId = foundId, nickname = foundNick)
    }

    fun extractFromFfprobeJson(jsonStr: String?): StreamMetadataInfo {
        if (jsonStr.isNullOrBlank()) return StreamMetadataInfo()
        return try {
            val root = JSONObject(jsonStr)
            var foundId: String? = null
            var foundNick: String? = null
            var videoInfo: String? = null

            fun inspectTags(tags: JSONObject?) {
                if (tags == null) return
                val keys = tags.keys()
                while (keys.hasNext()) {
                    val rawKey = keys.next()
                    val key = rawKey.lowercase()
                    val value = sanitizeValue(tags.optString(rawKey)) ?: continue
                    if (foundId == null && (key in AMF_ID_KEYS || key in ID_PARAM_KEYS)) {
                        foundId = value
                    } else if (foundNick == null && (key in AMF_NICK_KEYS || key in NICKNAME_PARAM_KEYS)) {
                        foundNick = value
                    }
                }
            }

            val format = root.optJSONObject("format")
            inspectTags(format?.optJSONObject("tags"))

            val streams = root.optJSONArray("streams")
            if (streams != null) {
                for (i in 0 until streams.length()) {
                    val s = streams.optJSONObject(i) ?: continue
                    inspectTags(s.optJSONObject("tags"))
                    val codecType = s.optString("codec_type")
                    if (videoInfo == null && codecType.equals("video", ignoreCase = true)) {
                        val w = s.optInt("width", 0)
                        val h = s.optInt("height", 0)
                        val codec = s.optString("codec_name").takeIf { it.isNotBlank() }?.uppercase()
                        videoInfo = buildString {
                            if (w > 0 && h > 0) append("${w}×${h}")
                            if (codec != null) {
                                if (isNotEmpty()) append(" · ")
                                append(codec)
                            }
                        }.takeIf { it.isNotEmpty() }
                    }
                }
            }

            StreamMetadataInfo(streamId = foundId, nickname = foundNick, videoInfo = videoInfo)
        } catch (_: Exception) {
            StreamMetadataInfo()
        }
    }

    fun isGenericName(name: String, url: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return true
        val suggested = StreamUrlUtils.suggestNameFromUrl(url)
        if (clean == suggested) return true
        if (clean.startsWith("直播流") || clean.startsWith("直播间 ")) return true
        return try {
            val host = URI(url.trim()).host?.removePrefix("www.") ?: return false
            clean.startsWith(host, ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    private fun readUInt24BE(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            (bytes[offset + 2].toInt() and 0xFF)
    }

    private fun readUInt32BE(bytes: ByteArray, offset: Int): Long {
        return ((bytes[offset].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
            (bytes[offset + 3].toLong() and 0xFFL)
    }

    private fun safeDecode(raw: String): String {
        return try {
            URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
        } catch (_: Exception) {
            raw
        }
    }

    private fun tryFixEncoding(raw: String): String {
        // Many ICY servers send UTF-8 bytes inside ISO-8859-1 headers
        return if (raw.any { it.code in 0x80..0xFF } && raw.none { it.code > 0xFF }) {
            try {
                String(raw.toByteArray(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8)
            } catch (_: Exception) {
                raw
            }
        } else {
            raw
        }
    }

    private fun sanitizeValue(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw
            .replace(Regex("[\\u0000-\\u001F\\u007F]"), "")
            .trim()
            .take(48)
        if (cleaned.isEmpty()) return null
        val lower = cleaned.lowercase()
        if (lower in setOf("null", "undefined", "none", "unknown", "ffmpeg", "lavf", "obs", "rtmp", "hls")) {
            return null
        }
        return cleaned
    }
}
