package com.example.data.recording

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.example.data.StreamProtocol
import com.example.data.local.RecordingStatus
import com.example.data.storage.RecordingStorageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class ActiveRecordingProgress(
    val recordingId: Long,
    val streamId: Long,
    val streamName: String,
    val protocol: StreamProtocol,
    val filePath: String,
    val bytesWritten: Long,
    val elapsedMs: Long,
    val speedBytesPerSec: Long,
    val segmentCount: Int,
    val statusText: String,
    val startedAtMs: Long = System.currentTimeMillis()
)

data class RecordingOutcome(
    val finalStatus: RecordingStatus,
    val endReason: String,
    val bytesWritten: Long,
    val durationMs: Long,
    val streamWentOffline: Boolean = false
)

class StreamRecorderEngine(
    private val storageManager: RecordingStorageManager
) {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun pickOutputExtension(
        protocol: StreamProtocol,
        url: String,
        preferredRtmpFormat: String = "flv"
    ): String {
        val cleanPath = url.substringBefore('?').lowercase()
        return when {
            protocol == StreamProtocol.RTMP || protocol == StreamProtocol.RTMPS ->
                if (preferredRtmpFormat.equals("ts", ignoreCase = true)) "ts" else "flv"
            protocol == StreamProtocol.FLV || cleanPath.endsWith(".flv") -> "flv"
            cleanPath.endsWith(".mp4") || cleanPath.endsWith(".m4s") -> "mp4"
            protocol == StreamProtocol.HLS -> "ts"
            else -> "mp4"
        }
    }

    suspend fun recordStream(
        streamId: Long,
        streamName: String,
        url: String,
        protocol: StreamProtocol,
        userAgent: String,
        outputFile: File,
        onProgress: (bytesWritten: Long, elapsedMs: Long, speedBps: Long, segments: Int, statusText: String) -> Unit
    ): RecordingOutcome = withContext(Dispatchers.IO) {
        val customUa = userAgent.trim()
        val httpUa = customUa.ifBlank { "LiveStreamCatcher/1.2 (Android)" }
        val startMs = System.currentTimeMillis()
        try {
            when {
                protocol == StreamProtocol.RTMP || protocol == StreamProtocol.RTMPS ->
                    recordWithFfmpeg(url, protocol, customUa, outputFile, startMs, onProgress)
                protocol == StreamProtocol.HLS || url.lowercase().contains(".m3u8") ->
                    recordHls(url, httpUa, outputFile, startMs, onProgress)
                else ->
                    recordProgressive(url, httpUa, outputFile, startMs, onProgress)
            }
        } catch (_: CancellationException) {
            RecordingOutcome(
                finalStatus = RecordingStatus.STOPPED,
                endReason = "手动停止",
                bytesWritten = outputFile.length(),
                durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
            )
        } catch (e: Exception) {
            val wroteBytes = outputFile.length()
            val status = if (wroteBytes > 0L) RecordingStatus.COMPLETED else RecordingStatus.FAILED
            val reason = if (wroteBytes > 0L) {
                "连接中断，已保存已有内容"
            } else {
                e.localizedMessage?.take(40) ?: "无法连接直播流"
            }
            RecordingOutcome(
                finalStatus = status,
                endReason = reason,
                bytesWritten = wroteBytes,
                durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L),
                streamWentOffline = wroteBytes <= 0L
            )
        }
    }

    private suspend fun recordWithFfmpeg(
        url: String,
        protocol: StreamProtocol,
        customUserAgent: String,
        outputFile: File,
        startMs: Long,
        onProgress: (Long, Long, Long, Int, String) -> Unit
    ): RecordingOutcome {
        val protoLabel = protocol.displayName
        val isHttpLike = url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true)
        val outputFormat = when (outputFile.extension.lowercase()) {
            "ts" -> "mpegts"
            "mp4" -> "mp4"
            else -> "flv"
        }

        // NOTE: Never pass -user_agent for rtmp:// or rtmps:// — FFmpeg's RTMP demuxer
        // rejects it immediately with "Option user_agent not found."
        fun buildArgs(minimal: Boolean): Array<String> {
            val args = mutableListOf(
                "-y",
                "-loglevel", "warning"
            )
            if (!minimal) {
                args.addAll(listOf("-rw_timeout", "15000000"))
                if (protocol == StreamProtocol.RTMP || protocol == StreamProtocol.RTMPS) {
                    args.addAll(listOf("-rtmp_live", "any"))
                }
                if (isHttpLike && customUserAgent.isNotBlank()) {
                    args.addAll(listOf("-user_agent", customUserAgent))
                }
                args.addAll(listOf("-fflags", "+discardcorrupt"))
            }
            args.addAll(
                listOf(
                    "-i", url,
                    "-c", "copy",
                    "-f", outputFormat,
                    outputFile.absolutePath
                )
            )
            return args.toTypedArray()
        }

        var useMinimalArgs = false
        var attempt = 0
        val maxAttempts = 3

        while (currentCoroutineContext().isActive && attempt < maxAttempts) {
            attempt++
            val statusPrefix = if (attempt == 1) {
                "FFmpeg 正在连接 $protoLabel…"
            } else {
                "FFmpeg 重连中 ($attempt/$maxAttempts)…"
            }
            onProgress(outputFile.length(), System.currentTimeMillis() - startMs, 0L, 0, statusPrefix)

            val runResult = executeFfmpegOnce(
                args = buildArgs(minimal = useMinimalArgs),
                protoLabel = protoLabel,
                outputFile = outputFile,
                startMs = startMs,
                onProgress = onProgress
            )

            // If a specific FFmpeg build rejected an optional flag, immediately retry with minimal args
            if (runResult.unknownOptionDetected && !useMinimalArgs) {
                useMinimalArgs = true
                attempt-- // Don't count option fallback against network retries
                continue
            }

            if (runResult.outcome.finalStatus == RecordingStatus.STOPPED ||
                runResult.outcome.finalStatus == RecordingStatus.COMPLETED ||
                runResult.outcome.bytesWritten > 0L
            ) {
                return runResult.outcome
            }

            // Fail fast on deterministic offline / unsupported protocol errors
            if (runResult.isTerminalOffline || attempt >= maxAttempts) {
                return runResult.outcome
            }

            delay(2500L)
        }

        return RecordingOutcome(
            finalStatus = if (outputFile.length() > 0L) RecordingStatus.COMPLETED else RecordingStatus.FAILED,
            endReason = if (outputFile.length() > 0L) "直播已下播" else "无法连接 $protoLabel 直播流",
            bytesWritten = outputFile.length(),
            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L),
            streamWentOffline = true
        )
    }

    private data class FfmpegAttemptResult(
        val outcome: RecordingOutcome,
        val unknownOptionDetected: Boolean = false,
        val isTerminalOffline: Boolean = false
    )

    private suspend fun executeFfmpegOnce(
        args: Array<String>,
        protoLabel: String,
        outputFile: File,
        startMs: Long,
        onProgress: (Long, Long, Long, Int, String) -> Unit
    ): FfmpegAttemptResult {
        var lastTickMs = startMs
        var lastTickBytes = outputFile.length()
        var currentSpeed = 0L

        return try {
            suspendCancellableCoroutine { cont ->
                val session = FFmpegKit.executeWithArgumentsAsync(
                    args,
                    { completedSession ->
                        val wroteBytes = outputFile.length()
                        val durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                        val rc = completedSession.returnCode
                        val rawLog = completedSession.allLogsAsString.orEmpty()
                        val lastErrLine = rawLog
                            .lineSequence()
                            .map { it.trim() }
                            .lastOrNull { it.isNotEmpty() }
                            .orEmpty()
                        val lowerLog = rawLog.lowercase()

                        val unknownOpt = lowerLog.contains("option ") && lowerLog.contains("not found")
                        val terminalOffline = lowerLog.contains("stream not found") ||
                            lowerLog.contains("netstream.play.streamnotfound") ||
                            lowerLog.contains("protocol not found") ||
                            lowerLog.contains("server returned 404") ||
                            lowerLog.contains("server returned 403")

                        val outcome = when {
                            ReturnCode.isCancel(rc) -> RecordingOutcome(
                                finalStatus = RecordingStatus.STOPPED,
                                endReason = "手动停止",
                                bytesWritten = wroteBytes,
                                durationMs = durationMs
                            )
                            ReturnCode.isSuccess(rc) || wroteBytes > 0L -> RecordingOutcome(
                                finalStatus = RecordingStatus.COMPLETED,
                                endReason = "直播已下播",
                                bytesWritten = wroteBytes,
                                durationMs = durationMs,
                                streamWentOffline = true
                            )
                            else -> RecordingOutcome(
                                finalStatus = RecordingStatus.FAILED,
                                endReason = mapFfmpegErrorToChinese(lastErrLine, protoLabel),
                                bytesWritten = wroteBytes,
                                durationMs = durationMs,
                                streamWentOffline = terminalOffline || lowerLog.contains("timed out") || lowerLog.contains("refused")
                            )
                        }
                        if (cont.isActive) {
                            cont.resume(
                                FfmpegAttemptResult(
                                    outcome = outcome,
                                    unknownOptionDetected = unknownOpt,
                                    isTerminalOffline = terminalOffline
                                )
                            )
                        }
                    },
                    null,
                    { statistics ->
                        val now = System.currentTimeMillis()
                        val fileBytes = outputFile.length().coerceAtLeast(statistics.size)
                        val deltaMs = (now - lastTickMs).coerceAtLeast(1L)
                        if (deltaMs >= 800L) {
                            currentSpeed = ((fileBytes - lastTickBytes) * 1000L / deltaMs).coerceAtLeast(0L)
                            lastTickMs = now
                            lastTickBytes = fileBytes
                        }
                        val fpsText = if (statistics.videoFps > 0.1f) {
                            String.format(Locale.US, " · %.0ffps", statistics.videoFps)
                        } else ""
                        val bitrateText = if (statistics.bitrate > 1.0) {
                            String.format(Locale.US, " · %.0f kbps", statistics.bitrate)
                        } else ""
                        onProgress(
                            fileBytes,
                            (now - startMs).coerceAtLeast(0L),
                            currentSpeed,
                            0,
                            "FFmpeg $protoLabel 直录中$fpsText$bitrateText"
                        )
                    }
                )

                cont.invokeOnCancellation {
                    try {
                        FFmpegKit.cancel(session.sessionId)
                    } catch (_: Throwable) {
                        Unit
                    }
                }
            }
        } catch (t: Throwable) {
            FfmpegAttemptResult(
                outcome = RecordingOutcome(
                    finalStatus = RecordingStatus.FAILED,
                    endReason = "FFmpeg 组件初始化失败：${t.localizedMessage?.take(32) ?: "不支持"}",
                    bytesWritten = outputFile.length(),
                    durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                ),
                isTerminalOffline = true
            )
        }
    }

    private fun mapFfmpegErrorToChinese(rawErr: String, protoLabel: String): String {
        val lower = rawErr.lowercase()
        return when {
            lower.contains("option ") && lower.contains("not found") ->
                "FFmpeg 参数不兼容（正在自动回退重试）"
            lower.contains("stream not found") || lower.contains("netstream.play.streamnotfound") ->
                "$protoLabel 直播间未开播或已下播"
            lower.contains("connection refused") ->
                "服务器拒绝连接（可能已下播或端口未开放）"
            lower.contains("timed out") || lower.contains("timeout") ->
                "连接超时，请检查网络/VPN 或稍后重试"
            lower.contains("protocol not found") ->
                "当前 FFmpeg 版本不支持 $protoLabel 协议"
            lower.contains("403") ->
                "源地址拒绝访问 (403)，可能签名已过期"
            lower.contains("404") ->
                "流地址不存在 (404)，可能已下播"
            lower.contains("broken pipe") || lower.contains("connection reset") ->
                "网络连接被重置，请重试"
            lower.contains("tls") || lower.contains("ssl") ->
                "TLS/SSL 安全握手失败"
            lower.contains("end of file") || lower.contains("eof") ->
                "服务端已断开连接（可能已下播）"
            rawErr.isNotBlank() -> rawErr.take(56)
            else -> "FFmpeg 无法连接 $protoLabel 直播流"
        }
    }

    private suspend fun recordProgressive(
        url: String,
        userAgent: String,
        outputFile: File,
        startMs: Long,
        onProgress: (Long, Long, Long, Int, String) -> Unit
    ): RecordingOutcome {
        var totalBytes = 0L
        var lastTickMs = startMs
        var lastTickBytes = 0L
        var currentSpeed = 0L
        var consecutiveFailures = 0
        val maxRetries = 3

        FileOutputStream(outputFile, true).use { fos ->
            val buffer = ByteArray(32 * 1024)
            while (currentCoroutineContext().isActive) {
                try {
                    val request = Request.Builder()
                        .url(url)
                        .header("User-Agent", userAgent)
                        .get()
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            consecutiveFailures++
                            if (totalBytes > 0L && consecutiveFailures >= maxRetries) {
                                return RecordingOutcome(
                                    RecordingStatus.COMPLETED,
                                    "直播已下播 (HTTP ${response.code})",
                                    totalBytes,
                                    System.currentTimeMillis() - startMs,
                                    streamWentOffline = true
                                )
                            } else if (totalBytes == 0L && consecutiveFailures >= 2) {
                                return RecordingOutcome(
                                    RecordingStatus.FAILED,
                                    "连接失败 (HTTP ${response.code})",
                                    0L,
                                    System.currentTimeMillis() - startMs,
                                    streamWentOffline = true
                                )
                            }
                            onProgress(totalBytes, System.currentTimeMillis() - startMs, 0L, 0, "重连中 ($consecutiveFailures/$maxRetries)…")
                            delay(3000L)
                        } else {
                            consecutiveFailures = 0
                            val stream = response.body?.byteStream()
                            if (stream == null) {
                                return RecordingOutcome(
                                    RecordingStatus.FAILED,
                                    "空响应流",
                                    totalBytes,
                                    System.currentTimeMillis() - startMs,
                                    streamWentOffline = true
                                )
                            }
                            while (currentCoroutineContext().isActive) {
                                val read = stream.read(buffer)
                                if (read == -1) {
                                    return RecordingOutcome(
                                        finalStatus = if (totalBytes > 0L) RecordingStatus.COMPLETED else RecordingStatus.FAILED,
                                        endReason = if (totalBytes > 0L) "直播已下播" else "未收到视频数据",
                                        bytesWritten = totalBytes,
                                        durationMs = System.currentTimeMillis() - startMs,
                                        streamWentOffline = true
                                    )
                                }
                                fos.write(buffer, 0, read)
                                totalBytes += read
                                val now = System.currentTimeMillis()
                                val deltaMs = now - lastTickMs
                                if (deltaMs >= 1000L) {
                                    currentSpeed = ((totalBytes - lastTickBytes) * 1000L / deltaMs).coerceAtLeast(0L)
                                    lastTickMs = now
                                    lastTickBytes = totalBytes
                                    onProgress(totalBytes, now - startMs, currentSpeed, 0, "直链录制中")
                                }
                            }
                        }
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    consecutiveFailures++
                    if (consecutiveFailures >= maxRetries) {
                        val hasData = totalBytes > 0L
                        return RecordingOutcome(
                            finalStatus = if (hasData) RecordingStatus.COMPLETED else RecordingStatus.FAILED,
                            endReason = if (hasData) "直播已下播或网络断开" else (e.localizedMessage?.take(36) ?: "网络错误"),
                            bytesWritten = totalBytes,
                            durationMs = System.currentTimeMillis() - startMs,
                            streamWentOffline = true
                        )
                    }
                    onProgress(totalBytes, System.currentTimeMillis() - startMs, 0L, 0, "重连中 ($consecutiveFailures/$maxRetries)…")
                    delay(3000L)
                }
            }
        }
        return RecordingOutcome(
            RecordingStatus.STOPPED,
            "手动停止",
            totalBytes,
            System.currentTimeMillis() - startMs
        )
    }

    private suspend fun recordHls(
        initialUrl: String,
        userAgent: String,
        outputFile: File,
        startMs: Long,
        onProgress: (Long, Long, Long, Int, String) -> Unit
    ): RecordingOutcome {
        var mediaPlaylistUrl = initialUrl
        var initSegmentWritten = false
        val seenSegments = LinkedHashSet<String>()
        var totalBytes = 0L
        var segmentCount = 0
        var lastTickMs = startMs
        var lastTickBytes = 0L
        var currentSpeed = 0L
        var consecutiveErrors = 0
        var idlePolls = 0
        val maxConsecutiveErrors = 8
        val maxIdlePolls = 12

        FileOutputStream(outputFile, true).use { fos ->
            while (currentCoroutineContext().isActive) {
                val playlistText = fetchText(mediaPlaylistUrl, userAgent)
                if (playlistText == null) {
                    consecutiveErrors++
                    if (consecutiveErrors >= maxConsecutiveErrors) {
                        return RecordingOutcome(
                            finalStatus = if (totalBytes > 0L) RecordingStatus.COMPLETED else RecordingStatus.FAILED,
                            endReason = if (totalBytes > 0L) "直播已下播或源离线" else "无法读取 HLS 列表",
                            bytesWritten = totalBytes,
                            durationMs = System.currentTimeMillis() - startMs,
                            streamWentOffline = true
                        )
                    }
                    onProgress(
                        totalBytes,
                        System.currentTimeMillis() - startMs,
                        0L,
                        segmentCount,
                        "等待重连 ($consecutiveErrors/$maxConsecutiveErrors)…"
                    )
                    delay(3000L)
                    continue
                }

                consecutiveErrors = 0

                if (playlistText.contains("#EXT-X-STREAM-INF")) {
                    val bestVariant = resolveBestVariantUrl(playlistText, mediaPlaylistUrl)
                    if (bestVariant != null && bestVariant != mediaPlaylistUrl) {
                        mediaPlaylistUrl = bestVariant
                        continue
                    }
                }

                val targetDurationSec = parseTargetDurationSec(playlistText).coerceIn(2, 12)
                val initMapUri = parseInitMapUri(playlistText, mediaPlaylistUrl)
                if (initMapUri != null && !initSegmentWritten) {
                    val initBytes = fetchBytes(initMapUri, userAgent)
                    if (initBytes != null && initBytes.isNotEmpty()) {
                        fos.write(initBytes)
                        totalBytes += initBytes.size
                        initSegmentWritten = true
                    }
                }

                val segmentUrls = parseSegmentUrls(playlistText, mediaPlaylistUrl)
                val newSegments = segmentUrls.filter { seenSegments.add(it) }
                while (seenSegments.size > 600) {
                    val it = seenSegments.iterator()
                    if (it.hasNext()) {
                        it.next()
                        it.remove()
                    }
                }

                if (newSegments.isEmpty()) {
                    idlePolls++
                    if (playlistText.contains("#EXT-X-ENDLIST")) {
                        return RecordingOutcome(
                            finalStatus = if (totalBytes > 0L) RecordingStatus.COMPLETED else RecordingStatus.FAILED,
                            endReason = if (totalBytes > 0L) "直播已下播" else "空播放列表",
                            bytesWritten = totalBytes,
                            durationMs = System.currentTimeMillis() - startMs,
                            streamWentOffline = true
                        )
                    }
                    if (idlePolls >= maxIdlePolls) {
                        return RecordingOutcome(
                            finalStatus = if (totalBytes > 0L) RecordingStatus.COMPLETED else RecordingStatus.FAILED,
                            endReason = if (totalBytes > 0L) "长时间无新分片，已自动结束" else "未获取到直播分片",
                            bytesWritten = totalBytes,
                            durationMs = System.currentTimeMillis() - startMs,
                            streamWentOffline = true
                        )
                    }
                } else {
                    idlePolls = 0
                    for (segUrl in newSegments) {
                        if (!currentCoroutineContext().isActive) break
                        val bytes = fetchBytes(segUrl, userAgent)
                        if (bytes != null && bytes.isNotEmpty()) {
                            fos.write(bytes)
                            totalBytes += bytes.size
                            segmentCount++
                            val now = System.currentTimeMillis()
                            val deltaMs = (now - lastTickMs).coerceAtLeast(1L)
                            if (deltaMs >= 700L) {
                                currentSpeed = ((totalBytes - lastTickBytes) * 1000L / deltaMs).coerceAtLeast(0L)
                                lastTickMs = now
                                lastTickBytes = totalBytes
                            }
                            onProgress(
                                totalBytes,
                                now - startMs,
                                currentSpeed,
                                segmentCount,
                                "HLS 分片录制中"
                            )
                        }
                    }
                }

                if (playlistText.contains("#EXT-X-ENDLIST")) {
                    return RecordingOutcome(
                        finalStatus = if (totalBytes > 0L) RecordingStatus.COMPLETED else RecordingStatus.FAILED,
                        endReason = if (totalBytes > 0L) "直播已下播" else "未收到视频分片",
                        bytesWritten = totalBytes,
                        durationMs = System.currentTimeMillis() - startMs,
                        streamWentOffline = true
                    )
                }

                val waitMs = (targetDurationSec * 500L).coerceIn(1200L, 4500L)
                delay(waitMs)
            }
        }

        return RecordingOutcome(
            RecordingStatus.STOPPED,
            "手动停止",
            totalBytes,
            System.currentTimeMillis() - startMs
        )
    }

    private fun fetchText(url: String, userAgent: String): String? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchBytes(url: String, userAgent: String): ByteArray? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.bytes()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveBestVariantUrl(masterPlaylist: String, baseUrl: String): String? {
        val lines = masterPlaylist.lines().map { it.trim() }
        var bestBandwidth = -1L
        var bestUrl: String? = null
        val bandwidthRegex = Regex("""BANDWIDTH=(\d+)""")

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                val bw = bandwidthRegex.find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                val nextUrl = lines.getOrNull(i + 1)?.takeIf { it.isNotEmpty() && !it.startsWith("#") }
                if (nextUrl != null && bw >= bestBandwidth) {
                    bestBandwidth = bw
                    bestUrl = resolveUrl(baseUrl, nextUrl)
                }
            }
            i++
        }
        return bestUrl
    }

    private fun parseTargetDurationSec(playlist: String): Int {
        val match = Regex("""#EXT-X-TARGETDURATION:(\d+)""").find(playlist)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 4
    }

    private fun parseInitMapUri(playlist: String, baseUrl: String): String? {
        val match = Regex("""#EXT-X-MAP:.*URI="([^"]+)"""").find(playlist) ?: return null
        return resolveUrl(baseUrl, match.groupValues[1])
    }

    private fun parseSegmentUrls(playlist: String, baseUrl: String): List<String> {
        val result = mutableListOf<String>()
        for (rawLine in playlist.lineSequence()) {
            val line = rawLine.trim()
            if (line.isNotEmpty() && !line.startsWith("#")) {
                resolveUrl(baseUrl, line)?.let { result.add(it) }
            }
        }
        return result
    }

    private fun resolveUrl(baseUrl: String, relativeOrAbsolute: String): String? {
        if (relativeOrAbsolute.startsWith("http://", ignoreCase = true) ||
            relativeOrAbsolute.startsWith("https://", ignoreCase = true)
        ) {
            return relativeOrAbsolute
        }
        return baseUrl.toHttpUrlOrNull()?.resolve(relativeOrAbsolute)?.toString()
    }
}
