package com.example.data

import java.net.URI

enum class StreamProtocol(val displayName: String, val mimeType: String) {
    HLS("HLS", "application/x-mpegURL"),
    FLV("FLV", "video/x-flv"),
    RTMP("RTMP", "video/*"),
    RTMPS("RTMPS", "video/*"),
    OTHER("HTTP", "video/*");

    companion object {
        fun fromName(name: String): StreamProtocol =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: OTHER
    }
}

enum class StreamStatus {
    UNKNOWN,
    CHECKING,
    ONLINE,
    OFFLINE;

    companion object {
        fun fromName(name: String): StreamStatus =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: UNKNOWN
    }
}

enum class StreamFilter {
    ALL,
    ONLINE,
    FAVORITE,
    HLS,
    FLV,
    RTMP,
    RTMPS
}

enum class SortOrder {
    RECENT_ADDED,
    RECENT_PLAYED,
    NAME,
    STATUS
}

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM;

    companion object {
        fun fromName(name: String): ThemeMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DARK
    }
}

enum class DefaultPlayerMode {
    INTERNAL,
    EXTERNAL;

    companion object {
        fun fromName(name: String): DefaultPlayerMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: INTERNAL
    }
}

enum class GridLayoutMode {
    LIST,
    GRID_2,
    GRID_3;

    companion object {
        fun fromName(name: String): GridLayoutMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: GRID_2
    }
}

object StreamUrlUtils {
    private val URL_REGEX = Regex("""(rtmps?|https?)://[^\s"'<>]+""", RegexOption.IGNORE_CASE)

    fun extractFirstStreamUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val match = URL_REGEX.find(rawText.trim())?.value ?: return null
        return match.trimEnd('.', ',', ';', ')', ']', '}', '。', '，', '；')
            .takeIf { isValidStreamUrl(it) }
    }

    fun isValidStreamUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host
            scheme in setOf("rtmp", "rtmps", "http", "https") && !host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun detectProtocol(url: String): StreamProtocol {
        val lower = url.trim().lowercase()
        return when {
            lower.startsWith("rtmps://") -> StreamProtocol.RTMPS
            lower.startsWith("rtmp://") -> StreamProtocol.RTMP
            lower.substringBefore('?').endsWith(".m3u8") ||
                lower.substringBefore('?').endsWith(".m3u") ||
                lower.contains("m3u8") -> StreamProtocol.HLS
            lower.substringBefore('?').endsWith(".flv") ||
                lower.contains(".flv?") ||
                lower.contains("format=flv") -> StreamProtocol.FLV
            else -> StreamProtocol.OTHER
        }
    }

    private val VOLATILE_QUERY_PARAMS = setOf(
        "token", "sign", "signature", "auth_key", "auth", "t", "time", "ts",
        "expire", "expires", "wssecret", "wstime", "txsecret", "txtime",
        "k", "key", "nonce", "rand", "r", "sid", "_", "st", "e"
    )

    fun normalizeUrlForDedupe(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase().orEmpty()
            val host = uri.host?.lowercase().orEmpty()
            val port = uri.port
            val isDefaultPort = (scheme == "http" && port == 80) ||
                (scheme == "https" && port == 443) ||
                (scheme == "rtmp" && port == 1935) ||
                (scheme == "rtmps" && port == 443)
            val portPart = if (port > 0 && !isDefaultPort) ":$port" else ""
            val path = (uri.rawPath ?: "").trimEnd('/')
            val stableQuery = uri.rawQuery
                ?.split('&')
                ?.filter { pair ->
                    val k = pair.substringBefore('=').lowercase()
                    pair.isNotBlank() && k !in VOLATILE_QUERY_PARAMS
                }
                ?.sorted()
                ?.joinToString("&")
                .orEmpty()
            val queryPart = if (stableQuery.isNotEmpty()) "?$stableQuery" else ""
            "$scheme://$host$portPart$path$queryPart"
        } catch (_: Exception) {
            trimmed.lowercase()
        }
    }

    fun suggestNameFromUrl(url: String): String {
        val extracted = StreamMetadataExtractor.extractFromUrl(url)
        extracted.buildDisplayName()?.let { return it }
        return try {
            val uri = URI(url.trim())
            val lastSegment = uri.path
                ?.split('/')
                ?.lastOrNull { it.isNotBlank() }
                ?.substringBefore('.')
                ?.takeIf { it.length in 2..36 }
            val host = uri.host?.removePrefix("www.") ?: "直播流"
            if (lastSegment != null && !lastSegment.equals("master", ignoreCase = true) &&
                !lastSegment.equals("index", ignoreCase = true) &&
                !lastSegment.equals("playlist", ignoreCase = true)
            ) {
                "$host · $lastSegment"
            } else {
                "$host (${detectProtocol(url).displayName})"
            }
        } catch (_: Exception) {
            "直播流 (${detectProtocol(url).displayName})"
        }
    }

    data class ParsedM3uEntry(
        val name: String,
        val url: String
    )

    fun parseM3uPlaylist(content: String): List<ParsedM3uEntry> {
        val results = mutableListOf<ParsedM3uEntry>()
        val seenUrls = mutableSetOf<String>()
        var pendingTitle: String? = null

        content.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val commaIdx = line.lastIndexOf(',')
                    if (commaIdx != -1 && commaIdx + 1 < line.length) {
                        pendingTitle = line.substring(commaIdx + 1).trim().takeIf { it.isNotEmpty() }
                    }
                }
                line.startsWith("#") -> Unit
                isValidStreamUrl(line) -> {
                    if (seenUrls.add(normalizeUrlForDedupe(line))) {
                        val name = pendingTitle ?: suggestNameFromUrl(line)
                        results.add(ParsedM3uEntry(name = name, url = line))
                    }
                    pendingTitle = null
                }
                else -> pendingTitle = null
            }
        }
        return results
    }
}
