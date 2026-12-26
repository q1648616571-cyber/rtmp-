package com.example.data.recording

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.rtmp.RtmpDataSource
import com.example.data.StreamProtocol
import com.example.data.local.RecordingStatus
import com.example.data.storage.RecordingStorageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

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
        url: String
    ): String {
        val cleanPath = url.substringBefore('?').lowercase()
        return when {
            protocol == StreamProtocol.RTMP || protocol == StreamProtocol.RTMPS -> "flv"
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
        val httpUa = userAgent.trim().ifBlank { "LiveStreamCatcher/1.4 (Android)" }
        val startMs = System.currentTimeMillis()
        try {
            when {
                protocol == StreamProtocol.RTMP || protocol == StreamProtocol.RTMPS ->
                    recordRtmpWithDataSource(url, protocol, outputFile, startMs, onProgress)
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

    /**
     * Lightweight, ultra-low-power direct RTMP/RTMPS -> FLV recorder backed by Media3's
     * built-in librtmp-jni (~92 KB). Writes raw FLV bytes straight to disk with 64 KB buffering
     * and zero FFmpeg overhead.
     */
    @OptIn(UnstableApi::class)
    private suspend fun recordRtmpWithDataSource(
        url: String,
        protocol: StreamProtocol,
        outputFile: File,
        startMs: Long,
        onProgress: (Long, Long, Long, Int, String) -> Unit
    ): RecordingOutcome {
        val protoLabel = protocol.displayName
        val maxAttempts = 3
        var attempt = 0
        var totalBytes = outputFile.length()
        var lastTickMs = startMs
        var lastTickBytes = totalBytes
        var currentSpeed = 0L

        BufferedOutputStream(FileOutputStream(outputFile, true), 64 * 1024).use { fos ->
            val buffer = ByteArray(64 * 1024)
            while (currentCoroutineContext().isActive && attempt < maxAttempts) {
                attempt++
                val statusPrefix = if (attempt == 1) {
                    "正在连接 $protoLabel…"
                } else {
                    "重连中 ($attempt/$maxAttempts)…"
                }
                onProgress(totalBytes, System.currentTimeMillis() - startMs, 0L, 0, statusPrefix)

                val dataSource = RtmpDataSource()
                val closed = AtomicBoolean(false)
                fun safeClose() {
                    if (closed.compareAndSet(false, true)) {
                        try {
                            dataSource.close()
                        } catch (_: Throwable) {
                            Unit
                        }
                    }
                }

                val cancelHandle = currentCoroutineContext()[kotlinx.coroutines.Job]
                    ?.invokeOnCompletion { safeClose() }

                try {
                    val dataSpec = DataSpec(Uri.parse(url))
                    dataSource.open(dataSpec)

                    var receivedAnyInAttempt = false
                    while (currentCoroutineContext().isActive) {
                        val read = dataSource.read(buffer, 0, buffer.size)
                        if (read == C.RESULT_END_OF_INPUT || read < 0) {
                            return RecordingOutcome(
                                finalStatus = if (totalBytes > 0L) RecordingStatus.COMPLETED else RecordingStatus.FAILED,
                                endReason = if (totalBytes > 0L) "直播已下播" else "$protoLabel 未收到音视频数据",
                                bytesWritten = totalBytes,
                                durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L),
                                streamWentOffline = true
                            )
                        }
                        if (read == 0) continue

                        fos.write(buffer, 0, read)
                        totalBytes += read
                        receivedAnyInAttempt = true

                        val now = System.currentTimeMillis()
                        val deltaMs = now - lastTickMs
                        if (deltaMs >= 2000L) {
                            currentSpeed = ((totalBytes - lastTickBytes) * 1000L / deltaMs).coerceAtLeast(0L)
                            lastTickMs = now
                            lastTickBytes = totalBytes
                            onProgress(
                                totalBytes,
                                (now - startMs).coerceAtLeast(0L),
                                currentSpeed,
                                0,
                                "$protoLabel 轻量直录中"
                            )
                        }
                    }

                    if (!currentCoroutineContext().isActive) {
                        fos.flush()
                        return RecordingOutcome(
                            finalStatus = RecordingStatus.STOPPED,
                            endReason = "手动停止",
                            bytesWritten = totalBytes,
                            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                        )
                    }
                    if (receivedAnyInAttempt && totalBytes > 0L) {
                        fos.flush()
                        return RecordingOutcome(
                            finalStatus = RecordingStatus.COMPLETED,
                            endReason = "直播已下播",
                            bytesWritten = totalBytes,
                            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L),
                            streamWentOffline = true
                        )
                    }
                } catch (c: CancellationException) {
                    fos.flush()
                    throw c
                } catch (t: Throwable) {
                    fos.flush()
                    if (!currentCoroutineContext().isActive) {
                        return RecordingOutcome(
                            finalStatus = RecordingStatus.STOPPED,
                            endReason = "手动停止",
                            bytesWritten = totalBytes,
                            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                        )
                    }
                    val reason = mapRtmpErrorToChinese(t.localizedMessage.orEmpty(), protoLabel)
                    if (totalBytes > 0L && attempt >= maxAttempts) {
                        return RecordingOutcome(
                            finalStatus = RecordingStatus.COMPLETED,
                            endReason = "直播已下播或连接中断",
                            bytesWritten = totalBytes,
                            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L),
                            streamWentOffline = true
                        )
                    }
                    if (attempt >= maxAttempts) {
                        return RecordingOutcome(
                            finalStatus = RecordingStatus.FAILED,
                            endReason = reason,
                            bytesWritten = totalBytes,
                            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L),
                            streamWentOffline = true
                        )
                    }
                } finally {
                    cancelHandle?.dispose()
                    safeClose()
                }

                delay(2500L)
            }
        }

        return RecordingOutcome(
            finalStatus = if (totalBytes > 0L) RecordingStatus.COMPLETED else RecordingStatus.FAILED,
            endReason = if (totalBytes > 0L) "直播已下播" else "无法连接 $protoLabel 直播流",
            bytesWritten = totalBytes,
            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L),
            streamWentOffline = true
        )
    }

    private fun mapRtmpErrorToChinese(rawErr: String, protoLabel: String): String {
        val lower = rawErr.lowercase()
        return when {
            lower.contains("timeout") || lower.contains("timed out") ->
                "连接超时，请检查网络或稍后重试"
            lower.contains("refused") ->
                "服务器拒绝连接（可能已下播）"
            lower.contains("failed to connect") || lower.contains("rtmp") ->
                "$protoLabel 连接失败（可能未开播或地址已失效）"
            lower.contains("reset") || lower.contains("broken pipe") ->
                "网络连接被重置，请重试"
            lower.contains("ssl") || lower.contains("tls") ->
                "TLS/SSL 安全握手失败"
            rawErr.isNotBlank() -> rawErr.take(52)
            else -> "无法连接 $protoLabel 直播流（可能已下播）"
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

        BufferedOutputStream(FileOutputStream(outputFile, true), 64 * 1024).use { fos ->
            val buffer = ByteArray(64 * 1024)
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
                                if (deltaMs >= 2000L) {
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

        BufferedOutputStream(FileOutputStream(outputFile, true), 64 * 1024).use { fos ->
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

                val waitMs = (targetDurationSec * 700L).coerceIn(2000L, 6000L)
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
