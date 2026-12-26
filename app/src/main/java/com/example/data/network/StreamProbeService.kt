package com.example.data.network

import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.example.data.StreamMetadataExtractor
import com.example.data.StreamMetadataInfo
import com.example.data.StreamProtocol
import com.example.data.StreamStatus
import com.example.data.StreamUrlUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocketFactory

data class ProbeResult(
    val status: StreamStatus,
    val latencyMs: Long?,
    val detail: String,
    val metadata: StreamMetadataInfo = StreamMetadataInfo()
)

class StreamProbeService(
    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {

    suspend fun probe(
        url: String,
        protocolHint: StreamProtocol = StreamUrlUtils.detectProtocol(url),
        userAgent: String = "",
        timeoutSeconds: Int = 6
    ): ProbeResult = withContext(Dispatchers.IO) {
        val trimmed = url.trim()
        if (!StreamUrlUtils.isValidStreamUrl(trimmed)) {
            return@withContext ProbeResult(StreamStatus.OFFLINE, null, "地址格式无效")
        }
        val urlMeta = StreamMetadataExtractor.extractFromUrl(trimmed)
        val safeTimeout = timeoutSeconds.coerceIn(3, 20)
        val result = when (protocolHint) {
            StreamProtocol.RTMP ->
                probeRtmpWithFfprobe(trimmed, defaultPort = 1935, useTls = false, userAgent, safeTimeout)
            StreamProtocol.RTMPS ->
                probeRtmpWithFfprobe(trimmed, defaultPort = 443, useTls = true, userAgent, safeTimeout)
            StreamProtocol.HLS, StreamProtocol.FLV, StreamProtocol.OTHER ->
                probeHttpStream(trimmed, protocolHint, userAgent, safeTimeout)
        }
        result.copy(metadata = result.metadata.merge(urlMeta))
    }

    /**
     * Real stream-level probe for RTMP/RTMPS using FFprobe so an open CDN port with no
     * live broadcast is accurately reported as OFFLINE instead of falsely ONLINE.
     */
    private fun probeRtmpWithFfprobe(
        url: String,
        defaultPort: Int,
        useTls: Boolean,
        userAgent: String,
        timeoutSeconds: Int
    ): ProbeResult {
        val start = System.nanoTime()
        val protoLabel = if (useTls) "RTMPS" else "RTMP"
        val rwTimeoutUs = (timeoutSeconds * 1_000_000L).toString()

        fun buildProbeArgs(minimal: Boolean): Array<String> {
            val args = mutableListOf(
                "-v", "error"
            )
            if (!minimal) {
                args.addAll(
                    listOf(
                        "-rw_timeout", rwTimeoutUs,
                        "-analyzeduration", "2500000",
                        "-probesize", "1048576"
                    )
                )
            }
            args.addAll(
                listOf(
                    "-print_format", "json",
                    "-show_format",
                    "-show_streams",
                    url
                )
            )
            return args.toTypedArray()
        }

        return try {
            var session = FFprobeKit.executeWithArguments(buildProbeArgs(minimal = false))
            var rawLogs = session.allLogsAsString.orEmpty()
            if (!ReturnCode.isSuccess(session.returnCode) &&
                rawLogs.contains("Option ", ignoreCase = true) &&
                rawLogs.contains("not found", ignoreCase = true)
            ) {
                session = FFprobeKit.executeWithArguments(buildProbeArgs(minimal = true))
                rawLogs = session.allLogsAsString.orEmpty()
            }
            val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            val rc = session.returnCode
            val output = session.output.orEmpty()

            if (ReturnCode.isSuccess(rc) && output.contains("\"streams\"")) {
                val meta = StreamMetadataExtractor.extractFromFfprobeJson(output)
                val hasMediaStream = output.contains("\"codec_type\": \"video\"") ||
                    output.contains("\"codec_type\":\"video\"") ||
                    output.contains("\"codec_type\": \"audio\"") ||
                    output.contains("\"codec_type\":\"audio\"")
                if (hasMediaStream) {
                    val infoSuffix = meta.videoInfo?.let { " · $it" }.orEmpty()
                    ProbeResult(
                        status = StreamStatus.ONLINE,
                        latencyMs = elapsedMs,
                        detail = "$protoLabel 正在直播$infoSuffix",
                        metadata = meta
                    )
                } else {
                    ProbeResult(
                        status = StreamStatus.OFFLINE,
                        latencyMs = elapsedMs,
                        detail = "$protoLabel 无有效音视频流（可能已下播）",
                        metadata = meta
                    )
                }
            } else {
                val errLine = rawLogs
                    .lineSequence()
                    .map { it.trim() }
                    .lastOrNull { it.isNotEmpty() && !it.startsWith("{") && !it.startsWith("}") }
                    ?.take(56)
                val friendlyReason = mapFfprobeOfflineReason(errLine, protoLabel)
                ProbeResult(
                    status = StreamStatus.OFFLINE,
                    latencyMs = elapsedMs,
                    detail = friendlyReason
                )
            }
        } catch (_: Throwable) {
            // Only fallback if FFprobe native library cannot initialize on this runtime
            probeTcpFallback(url, defaultPort, useTls, timeoutSeconds)
        }
    }

    private fun mapFfprobeOfflineReason(rawError: String?, protoLabel: String): String {
        val lower = rawError?.lowercase().orEmpty()
        return when {
            lower.contains("stream not found") || lower.contains("netstream.play.streamnotfound") ->
                "$protoLabel 流不存在或已下播"
            lower.contains("timed out") || lower.contains("timeout") ->
                "$protoLabel 探测超时（可能已下播）"
            lower.contains("connection refused") ->
                "$protoLabel 连接被拒绝"
            lower.contains("end of file") || lower.contains("eof") ->
                "$protoLabel 已断开或已下播"
            lower.contains("protocol not found") ->
                "$protoLabel 协议不受当前 FFmpeg 支持"
            lower.contains("404") || lower.contains("not found") ->
                "$protoLabel 地址无效或已下播"
            !rawError.isNullOrBlank() -> "$protoLabel 离线：$rawError"
            else -> "$protoLabel 未检测到活动直播流"
        }
    }

    private fun probeTcpFallback(
        url: String,
        defaultPort: Int,
        useTls: Boolean,
        timeoutSeconds: Int
    ): ProbeResult {
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return ProbeResult(StreamStatus.OFFLINE, null, "地址解析失败")
        }
        val host = uri.host ?: return ProbeResult(StreamStatus.OFFLINE, null, "缺少主机名")
        val port = if (uri.port > 0) uri.port else defaultPort
        val timeoutMs = timeoutSeconds * 1000
        val start = System.nanoTime()

        return try {
            if (useTls) {
                val socketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                Socket().use { raw ->
                    raw.connect(InetSocketAddress(host, port), timeoutMs)
                    raw.soTimeout = timeoutMs
                    socketFactory.createSocket(raw, host, port, true).use { sslSocket ->
                        (sslSocket as javax.net.ssl.SSLSocket).startHandshake()
                    }
                }
            } else {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                }
            }
            val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            val protoName = if (useTls) "RTMPS" else "RTMP"
            // Mark UNKNOWN (not ONLINE) because TCP port open does not prove broadcast is live
            ProbeResult(
                StreamStatus.UNKNOWN,
                elapsedMs,
                "$protoName 端口 $port 可达（未验证推流状态）"
            )
        } catch (e: Exception) {
            val reason = e.message?.take(42)?.ifBlank { null } ?: "连接超时或被拒绝"
            ProbeResult(StreamStatus.OFFLINE, null, reason)
        }
    }

    private fun probeHttpStream(
        url: String,
        protocol: StreamProtocol,
        userAgent: String,
        timeoutSeconds: Int
    ): ProbeResult {
        val client = baseClient.newBuilder()
            .connectTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
            .callTimeout((timeoutSeconds + 3).toLong(), TimeUnit.SECONDS)
            .build()

        val ua = userAgent.ifBlank { "LiveStreamCatcher/1.1 (Android)" }
        val start = System.nanoTime()

        if (protocol == StreamProtocol.HLS || url.substringBefore('?').lowercase().endsWith(".m3u8")) {
            return probeHlsPlaylist(client, url, ua, start, depth = 0)
        }

        val request = try {
            Request.Builder()
                .url(url)
                .header("User-Agent", ua)
                .header("Range", "bytes=0-8191")
                .get()
                .build()
        } catch (_: Exception) {
            return ProbeResult(StreamStatus.OFFLINE, null, "无效的 HTTP 地址")
        }

        return try {
            client.newCall(request).execute().use { response ->
                val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                val code = response.code
                val contentType = response.header("Content-Type")?.lowercase().orEmpty()
                val headerMeta = StreamMetadataExtractor.extractFromHeaders(response.headers)

                if (code !in 200..299 && code != 206) {
                    return ProbeResult(
                        status = StreamStatus.OFFLINE,
                        latencyMs = elapsedMs,
                        detail = "已离线 (HTTP $code ${response.message})",
                        metadata = headerMeta
                    )
                }

                val sampleBytes = readSampleBytes(response.body?.byteStream(), maxBytes = 8192)
                if (sampleBytes.isEmpty()) {
                    return ProbeResult(
                        status = StreamStatus.OFFLINE,
                        latencyMs = elapsedMs,
                        detail = "响应为空（直播可能已下播）",
                        metadata = headerMeta
                    )
                }

                val samplePrefix = String(
                    sampleBytes,
                    0,
                    sampleBytes.size.coerceAtMost(512),
                    Charsets.UTF_8
                ).trimStart('\uFEFF', ' ', '\t', '\r', '\n')

                // Some CDNs return HTTP 200 HTML/JSON error pages when a room is offline
                val looksLikeHtmlOrJson = contentType.contains("text/html") ||
                    contentType.contains("application/json") ||
                    samplePrefix.startsWith("<!DOCTYPE", ignoreCase = true) ||
                    samplePrefix.startsWith("<html", ignoreCase = true) ||
                    (samplePrefix.startsWith("{") && samplePrefix.contains("\""))

                if (samplePrefix.startsWith("#EXTM3U")) {
                    // Server returned HLS playlist even without .m3u8 extension
                    return probeHlsPlaylistBody(
                        client = client,
                        playlistUrl = url,
                        ua = ua,
                        body = String(sampleBytes, Charsets.UTF_8),
                        headerMeta = headerMeta,
                        elapsedMs = elapsedMs,
                        start = start,
                        depth = 0
                    )
                }

                val isFlvMagic = sampleBytes.size >= 3 &&
                    sampleBytes[0] == 'F'.code.toByte() &&
                    sampleBytes[1] == 'L'.code.toByte() &&
                    sampleBytes[2] == 'V'.code.toByte()

                if (looksLikeHtmlOrJson && !isFlvMagic) {
                    return ProbeResult(
                        status = StreamStatus.OFFLINE,
                        latencyMs = elapsedMs,
                        detail = "源返回非视频页面（可能已下播）",
                        metadata = headerMeta
                    )
                }

                if (protocol == StreamProtocol.FLV && !isFlvMagic && !contentType.contains("flv") && !contentType.contains("octet-stream")) {
                    return ProbeResult(
                        status = StreamStatus.OFFLINE,
                        latencyMs = elapsedMs,
                        detail = "未收到有效 FLV 流头（可能已下播）",
                        metadata = headerMeta
                    )
                }

                val flvMeta = if (isFlvMagic) {
                    StreamMetadataExtractor.extractFromFlvHeader(sampleBytes)
                } else {
                    StreamMetadataInfo()
                }
                val mergedMeta = flvMeta.merge(headerMeta)
                val detail = when {
                    isFlvMagic -> "FLV 正在直播 (HTTP $code)"
                    else -> "HTTP $code · ${contentType.substringBefore(';').ifBlank { "流可达" }}"
                }
                ProbeResult(
                    status = StreamStatus.ONLINE,
                    latencyMs = elapsedMs,
                    detail = detail,
                    metadata = mergedMeta
                )
            }
        } catch (e: Exception) {
            val reason = e.message?.take(48)?.ifBlank { null } ?: "网络不可达或超时"
            ProbeResult(StreamStatus.OFFLINE, null, reason)
        }
    }

    private fun probeHlsPlaylist(
        client: OkHttpClient,
        url: String,
        ua: String,
        start: Long,
        depth: Int
    ): ProbeResult {
        val request = try {
            Request.Builder()
                .url(url)
                .header("User-Agent", ua)
                .get()
                .build()
        } catch (_: Exception) {
            return ProbeResult(StreamStatus.OFFLINE, null, "无效的 HLS 地址")
        }

        return try {
            client.newCall(request).execute().use { response ->
                val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                val code = response.code
                val headerMeta = StreamMetadataExtractor.extractFromHeaders(response.headers)
                if (!response.isSuccessful) {
                    return ProbeResult(
                        status = StreamStatus.OFFLINE,
                        latencyMs = elapsedMs,
                        detail = "HLS 离线 (HTTP $code ${response.message})",
                        metadata = headerMeta
                    )
                }
                val bytes = readSampleBytes(response.body?.byteStream(), maxBytes = 24 * 1024)
                val body = String(bytes, Charsets.UTF_8)
                probeHlsPlaylistBody(client, url, ua, body, headerMeta, elapsedMs, start, depth)
            }
        } catch (e: Exception) {
            val reason = e.message?.take(48)?.ifBlank { null } ?: "HLS 连接超时或离线"
            ProbeResult(StreamStatus.OFFLINE, null, reason)
        }
    }

    private fun probeHlsPlaylistBody(
        client: OkHttpClient,
        playlistUrl: String,
        ua: String,
        body: String,
        headerMeta: StreamMetadataInfo,
        elapsedMs: Long,
        start: Long,
        depth: Int
    ): ProbeResult {
        val trimmed = body.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (!trimmed.startsWith("#EXTM3U")) {
            return ProbeResult(
                status = StreamStatus.OFFLINE,
                latencyMs = elapsedMs,
                detail = "非有效 HLS 列表（可能已下播）",
                metadata = headerMeta
            )
        }

        val hlsMeta = StreamMetadataExtractor.extractFromHlsPlaylist(trimmed).merge(headerMeta)

        // Follow master playlist one level down to verify the actual media playlist is live
        if (trimmed.contains("#EXT-X-STREAM-INF") && depth == 0) {
            val variantUrl = findFirstVariantUrl(trimmed, playlistUrl)
            if (variantUrl != null) {
                val subResult = probeHlsPlaylist(client, variantUrl, ua, start, depth = 1)
                return subResult.copy(metadata = subResult.metadata.merge(hlsMeta))
            }
            return ProbeResult(
                status = StreamStatus.OFFLINE,
                latencyMs = elapsedMs,
                detail = "HLS 主列表无可用清晰度流",
                metadata = hlsMeta
            )
        }

        if (trimmed.contains("#EXT-X-ENDLIST")) {
            return ProbeResult(
                status = StreamStatus.OFFLINE,
                latencyMs = elapsedMs,
                detail = "直播已结束（HLS 已写入 ENDLIST）",
                metadata = hlsMeta
            )
        }

        val hasSegments = trimmed.lineSequence()
            .map { it.trim() }
            .any { it.isNotEmpty() && !it.startsWith("#") }

        return if (!hasSegments) {
            ProbeResult(
                status = StreamStatus.OFFLINE,
                latencyMs = elapsedMs,
                detail = "HLS 列表为空（可能已下播）",
                metadata = hlsMeta
            )
        } else {
            val detail = if (hlsMeta.videoInfo != null) {
                "HLS 正在直播 · ${hlsMeta.videoInfo}"
            } else {
                "HLS 正在直播"
            }
            ProbeResult(
                status = StreamStatus.ONLINE,
                latencyMs = elapsedMs,
                detail = detail,
                metadata = hlsMeta
            )
        }
    }

    private fun findFirstVariantUrl(masterPlaylist: String, baseUrl: String): String? {
        val lines = masterPlaylist.lines().map { it.trim() }
        for (i in lines.indices) {
            if (lines[i].startsWith("#EXT-X-STREAM-INF")) {
                val next = lines.getOrNull(i + 1)?.takeIf { it.isNotEmpty() && !it.startsWith("#") }
                if (next != null) {
                    return if (next.startsWith("http://", ignoreCase = true) ||
                        next.startsWith("https://", ignoreCase = true)
                    ) {
                        next
                    } else {
                        baseUrl.toHttpUrlOrNull()?.resolve(next)?.toString()
                    }
                }
            }
        }
        return null
    }

    private fun readSampleBytes(input: java.io.InputStream?, maxBytes: Int): ByteArray {
        if (input == null) return ByteArray(0)
        val buffer = ByteArray(minOf(4096, maxBytes))
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        while (total < maxBytes) {
            val toRead = minOf(buffer.size, maxBytes - total)
            val read = try {
                input.read(buffer, 0, toRead)
            } catch (_: Exception) {
                break
            }
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
            // Stop quickly once we have enough FLV bytes or an HLS playlist chunk
            if (total >= maxBytes) break
        }
        return out.toByteArray()
    }
}
