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

    fun suggestNameFromUrl(url: String): String {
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
                    if (seenUrls.add(line)) {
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
