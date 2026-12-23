package com.example.data.network

import com.example.data.StreamProtocol
import com.example.data.StreamStatus
import com.example.data.StreamUrlUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    val detail: String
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
        val safeTimeout = timeoutSeconds.coerceIn(2, 20)
        when (protocolHint) {
            StreamProtocol.RTMP -> probeTcpSocket(trimmed, defaultPort = 1935, useTls = false, safeTimeout)
            StreamProtocol.RTMPS -> probeTcpSocket(trimmed, defaultPort = 443, useTls = true, safeTimeout)
            StreamProtocol.HLS, StreamProtocol.FLV, StreamProtocol.OTHER ->
                probeHttpStream(trimmed, protocolHint, userAgent, safeTimeout)
        }
    }

    private fun probeTcpSocket(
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
            val protoName = if (useTls) "RTMPS/TLS" else "RTMP/TCP"
            ProbeResult(StreamStatus.ONLINE, elapsedMs, "$protoName 端口 $port 可达")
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
            .callTimeout((timeoutSeconds + 2).toLong(), TimeUnit.SECONDS)
            .build()

        val ua = userAgent.ifBlank { "LiveStreamCatcher/1.0 (Android)" }
        val start = System.nanoTime()

        // Try lightweight GET with Range header to inspect headers and initial stream bytes
        val request = try {
            Request.Builder()
                .url(url)
                .header("User-Agent", ua)
                .header("Range", "bytes=0-1023")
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
                if (code in 200..299 || code == 206) {
                    val sampleBytes = try {
                        response.peekBody(512).bytes()
                    } catch (_: Exception) {
                        ByteArray(0)
                    }
                    val sampleText = String(sampleBytes, Charsets.UTF_8)
                    val detail = when {
                        sampleText.startsWith("#EXTM3U") -> "HLS 播放列表正常 (HTTP $code)"
                        sampleBytes.size >= 3 &&
                            sampleBytes[0] == 'F'.code.toByte() &&
                            sampleBytes[1] == 'L'.code.toByte() &&
                            sampleBytes[2] == 'V'.code.toByte() -> "FLV 流数据正常 (HTTP $code)"
                        protocol == StreamProtocol.HLS || contentType.contains("mpegurl") ->
                            "HTTP $code"
                        else -> "HTTP $code · ${contentType.substringBefore(';').ifBlank { "可达" }}"
                    }
                    ProbeResult(StreamStatus.ONLINE, elapsedMs, detail)
                } else {
                    ProbeResult(StreamStatus.OFFLINE, elapsedMs, "HTTP $code ${response.message}")
                }
            }
        } catch (e: Exception) {
            val reason = e.message?.take(48)?.ifBlank { null } ?: "网络不可达或超时"
            ProbeResult(StreamStatus.OFFLINE, null, reason)
        }
    }
}
