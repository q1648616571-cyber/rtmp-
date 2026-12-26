package com.example.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.LiveStreamApp
import com.example.MainActivity
import com.example.R
import com.example.data.StreamProtocol
import com.example.data.StreamStatus
import com.example.data.local.RecordingEntity
import com.example.data.local.RecordingStatus
import com.example.data.local.StreamEntity
import com.example.data.recording.ActiveRecordingProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class StreamRecordService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = mutableMapOf<Long, Job>()
    private val manuallyStoppedStreamIds = mutableSetOf<Long>()
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastNotificationUpdateMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val streamId = intent.getLongExtra(EXTRA_STREAM_ID, -1L)
                val streamName = intent.getStringExtra(EXTRA_STREAM_NAME).orEmpty()
                val streamUrl = intent.getStringExtra(EXTRA_STREAM_URL).orEmpty()
                val protocol = StreamProtocol.fromName(
                    intent.getStringExtra(EXTRA_PROTOCOL) ?: StreamProtocol.OTHER.name
                )
                val userAgent = intent.getStringExtra(EXTRA_USER_AGENT).orEmpty()

                if (streamId > 0L && streamUrl.isNotBlank() && !jobs.containsKey(streamId)) {
                    manuallyStoppedStreamIds.remove(streamId)
                    enterForegroundCompat(streamName.ifBlank { "直播流" })
                    acquireWakeLockIfNeeded()
                    launchRecording(streamId, streamName, streamUrl, protocol, userAgent)
                }
            }
            ACTION_RESUME_PENDING, null -> {
                enterForegroundCompat("恢复后台录制")
                acquireWakeLockIfNeeded()
                serviceScope.launch {
                    val app = application as LiveStreamApp
                    val pending = app.container.recordingRepository.getPendingAutoResume()
                    if (pending.isEmpty()) {
                        stopForegroundAndSelf()
                        return@launch
                    }
                    pending.forEach { rec ->
                        if (!jobs.containsKey(rec.streamId)) {
                            app.container.recordingRepository.clearAutoResume(rec.id)
                            launchRecording(
                                streamId = rec.streamId,
                                streamName = rec.streamName,
                                streamUrl = rec.streamUrl,
                                protocol = rec.protocolEnum,
                                userAgent = rec.userAgent
                            )
                        }
                    }
                }
            }
            ACTION_STOP_STREAM -> {
                val streamId = intent.getLongExtra(EXTRA_STREAM_ID, -1L)
                manuallyStoppedStreamIds.add(streamId)
                jobs[streamId]?.cancel()
            }
            ACTION_STOP_ALL -> {
                manuallyStoppedStreamIds.addAll(jobs.keys)
                jobs.values.toList().forEach { it.cancel() }
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (jobs.isNotEmpty()) {
            updateNotification(force = true)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        jobs.values.toList().forEach { it.cancel() }
        stopForegroundAndSelf()
    }

    override fun onDestroy() {
        jobs.values.toList().forEach { it.cancel() }
        releaseWakeLock()
        _activeRecordings.value = emptyMap()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun launchRecording(
        streamId: Long,
        streamName: String,
        streamUrl: String,
        protocol: StreamProtocol,
        userAgent: String
    ) {
        val app = application as LiveStreamApp
        val storage = app.container.recordingStorageManager
        val recorder = app.container.streamRecorderEngine
        val recordingRepo = app.container.recordingRepository
        val streamRepo = app.container.streamRepository
        val prefsRepo = app.container.preferencesRepository

        val startedAtMs = System.currentTimeMillis()

        val job = serviceScope.launch {
            val preferredFormat = try {
                prefsRepo.settings.first().preferredRtmpFormat
            } catch (_: Exception) {
                "flv"
            }
            val ext = recorder.pickOutputExtension(protocol, streamUrl, preferredFormat)
            val outputFile = storage.createRecordingFile(streamName, ext)
            val recordingId = recordingRepo.insert(
                RecordingEntity(
                    streamId = streamId,
                    streamName = streamName,
                    streamUrl = streamUrl,
                    protocol = protocol.name,
                    filePath = outputFile.absolutePath,
                    status = RecordingStatus.RECORDING.name,
                    endReason = "正在连接…",
                    autoResume = true,
                    userAgent = userAgent
                )
            )

            _activeRecordings.update { map ->
                map + (streamId to ActiveRecordingProgress(
                    recordingId = recordingId,
                    streamId = streamId,
                    streamName = streamName,
                    protocol = protocol,
                    filePath = outputFile.absolutePath,
                    bytesWritten = 0L,
                    elapsedMs = 0L,
                    speedBytesPerSec = 0L,
                    segmentCount = 0,
                    statusText = "正在连接…",
                    startedAtMs = startedAtMs
                ))
            }
            updateNotification(force = true)

            var lastDbProgressMs = 0L
            val outcome = recorder.recordStream(
                streamId = streamId,
                streamName = streamName,
                url = streamUrl,
                protocol = protocol,
                userAgent = userAgent,
                outputFile = outputFile
            ) { bytesWritten, elapsedMs, speedBps, segments, statusText ->
                _activeRecordings.update { map ->
                    map + (streamId to ActiveRecordingProgress(
                        recordingId = recordingId,
                        streamId = streamId,
                        streamName = streamName,
                        protocol = protocol,
                        filePath = outputFile.absolutePath,
                        bytesWritten = bytesWritten,
                        elapsedMs = elapsedMs,
                        speedBytesPerSec = speedBps,
                        segmentCount = segments,
                        statusText = statusText,
                        startedAtMs = startedAtMs
                    ))
                }
                val now = System.currentTimeMillis()
                if (now - lastDbProgressMs >= 4000L) {
                    lastDbProgressMs = now
                    serviceScope.launch {
                        recordingRepo.updateProgress(recordingId, bytesWritten, elapsedMs, statusText)
                    }
                }
                updateNotification(force = false)
            }

            val wasManualStop = manuallyStoppedStreamIds.remove(streamId)
            val isNaturalEnd = outcome.finalStatus == RecordingStatus.COMPLETED ||
                outcome.finalStatus == RecordingStatus.FAILED
            val keepResume = !wasManualStop && !isNaturalEnd

            recordingRepo.finishRecording(
                id = recordingId,
                sizeBytes = outcome.bytesWritten,
                durationMs = outcome.durationMs,
                status = if (keepResume) RecordingStatus.RECORDING else outcome.finalStatus,
                reason = if (keepResume) "等待后台/重启自动恢复" else outcome.endReason,
                keepAutoResume = keepResume
            )

            // Sync stream offline state immediately so an ended broadcast never stays stuck as ONLINE
            if (!wasManualStop && outcome.streamWentOffline) {
                streamRepo.updateLiveStatus(
                    id = streamId,
                    status = StreamStatus.OFFLINE,
                    detail = outcome.endReason
                )
            }

            if (outcome.bytesWritten <= 0L && !keepResume) {
                storage.deleteFile(outputFile.absolutePath)
            }

            _activeRecordings.update { it - streamId }
            jobs.remove(streamId)
            if (!keepResume) {
                notifyFinished(
                    streamId = streamId,
                    streamName = streamName,
                    streamUrl = streamUrl,
                    protocol = protocol,
                    userAgent = userAgent,
                    reason = outcome.endReason,
                    bytes = outcome.bytesWritten,
                    durationMs = outcome.durationMs,
                    isFailure = outcome.finalStatus == RecordingStatus.FAILED
                )
            }

            if (jobs.isEmpty()) {
                stopForegroundAndSelf()
            } else {
                updateNotification(force = true)
            }
        }
        jobs[streamId] = job
    }

    private fun enterForegroundCompat(title: String) {
        val notification = buildActiveNotification(
            contentTitle = "正在录制：$title",
            contentText = "后台持续录制，直到直播间下播或手动停止",
            expandedText = null,
            earliestStartMs = System.currentTimeMillis(),
            singleStreamId = null
        )
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID_ACTIVE, notification, fgsType)
    }

    private fun updateNotification(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotificationUpdateMs < 1000L) return
        lastNotificationUpdateMs = now

        val active = _activeRecordings.value.values.toList()
        if (active.isEmpty()) return

        val app = application as LiveStreamApp
        val storage = app.container.recordingStorageManager
        val first = active.first()
        val totalBytes = active.sumOf { it.bytesWritten }
        val totalSpeed = active.sumOf { it.speedBytesPerSec }
        val earliestStart = active.minOf { it.startedAtMs }

        val title = if (active.size == 1) {
            "[${first.protocol.displayName}] ${first.streamName}"
        } else {
            "后台录制中 · ${active.size} 个直播间"
        }

        val summary = if (active.size == 1) {
            "${storage.formatDuration(first.elapsedMs)} · ${storage.formatBytes(first.bytesWritten)} · ${storage.formatSpeed(first.speedBytesPerSec)}"
        } else {
            "合计 ${storage.formatBytes(totalBytes)} · 总速率 ${storage.formatSpeed(totalSpeed)}"
        }

        val expandedLines = buildString {
            active.take(5).forEachIndexed { idx, item ->
                if (idx > 0) append('\n')
                append("● [${item.protocol.displayName}] ${item.streamName}")
                append("\n   ")
                append(storage.formatDuration(item.elapsedMs))
                append(" · ")
                append(storage.formatBytes(item.bytesWritten))
                append(" · ")
                append(storage.formatSpeed(item.speedBytesPerSec))
                if (item.statusText.isNotBlank()) {
                    append(" · ")
                    append(item.statusText)
                }
            }
            if (active.size > 5) {
                append("\n还有 ${active.size - 5} 个任务正在后台录制…")
            }
        }

        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(
            NOTIFICATION_ID_ACTIVE,
            buildActiveNotification(
                contentTitle = title,
                contentText = summary,
                expandedText = expandedLines,
                earliestStartMs = earliestStart,
                singleStreamId = if (active.size == 1) first.streamId else null
            )
        )
    }

    private fun buildActiveNotification(
        contentTitle: String,
        contentText: String,
        expandedText: String?,
        earliestStartMs: Long,
        singleStreamId: Long?
    ) = NotificationCompat.Builder(this, CHANNEL_ACTIVE)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setContentTitle(contentTitle)
        .setContentText(contentText)
        .setSubText(getString(R.string.recordings_notification_subtext))
        .setStyle(
            NotificationCompat.BigTextStyle()
                .setBigContentTitle(contentTitle)
                .bigText(expandedText ?: contentText)
        )
        .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setShowWhen(true)
        .setUsesChronometer(true)
        .setWhen(earliestStartMs)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setContentIntent(buildOpenRecordingsPendingIntent(102))
        .addAction(
            android.R.drawable.ic_menu_view,
            getString(R.string.recordings_notification_view),
            buildOpenRecordingsPendingIntent(202)
        )
        .addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            if (singleStreamId != null) {
                getString(R.string.action_record_stop)
            } else {
                getString(R.string.recordings_notification_stop_all)
            },
            PendingIntent.getService(
                this,
                if (singleStreamId != null) (210 + (singleStreamId and 0xFF).toInt()) else 201,
                Intent(this, StreamRecordService::class.java).apply {
                    if (singleStreamId != null) {
                        action = ACTION_STOP_STREAM
                        putExtra(EXTRA_STREAM_ID, singleStreamId)
                    } else {
                        action = ACTION_STOP_ALL
                    }
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        .build()

    private fun notifyFinished(
        streamId: Long,
        streamName: String,
        streamUrl: String,
        protocol: StreamProtocol,
        userAgent: String,
        reason: String,
        bytes: Long,
        durationMs: Long,
        isFailure: Boolean
    ) {
        val app = application as LiveStreamApp
        val storage = app.container.recordingStorageManager
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val title = if (isFailure) {
            getString(R.string.recordings_notification_failed_title, streamName)
        } else {
            getString(R.string.recordings_notification_done_title, streamName)
        }
        val body = if (bytes > 0L) {
            "$reason · ${storage.formatDuration(durationMs)} · ${storage.formatBytes(bytes)}"
        } else {
            reason
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(buildOpenRecordingsPendingIntent(301))
            .addAction(
                android.R.drawable.ic_menu_view,
                getString(R.string.recordings_notification_open_list),
                buildOpenRecordingsPendingIntent(302)
            )
        if (isFailure) {
            val retryIntent = Intent(this, StreamRecordService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_STREAM_ID, streamId)
                putExtra(EXTRA_STREAM_NAME, streamName)
                putExtra(EXTRA_STREAM_URL, streamUrl)
                putExtra(EXTRA_PROTOCOL, protocol.name)
                putExtra(EXTRA_USER_AGENT, userAgent)
            }
            val retryPending = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(
                    this,
                    400 + (streamId and 0xFF).toInt(),
                    retryIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                PendingIntent.getService(
                    this,
                    400 + (streamId and 0xFF).toInt(),
                    retryIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            builder.addAction(
                android.R.drawable.ic_menu_rotate,
                getString(R.string.recordings_notification_retry),
                retryPending
            )
        }
        // Deterministic ID per stream replaces old alerts instead of stacking duplicates
        nm.notify(NOTIFICATION_ID_DONE_BASE + (streamId and 0x7FF).toInt(), builder.build())
    }

    private fun buildOpenRecordingsPendingIntent(requestCode: Int): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_RECORDINGS, true)
        }
        return PendingIntent.getActivity(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val activeChannel = NotificationChannel(
                CHANNEL_ACTIVE,
                getString(R.string.recordings_notification_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "显示正在后台录制与下载的直播间实时进度、时长与速率"
            }
            val doneChannel = NotificationChannel(
                CHANNEL_DONE,
                getString(R.string.recordings_notification_done_channel),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "直播下播或录制结束/失败时推送提醒"
            }
            nm.createNotificationChannel(activeChannel)
            nm.createNotificationChannel(doneChannel)
        }
    }

    private fun acquireWakeLockIfNeeded() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "LiveStreamCatcher:RecordingWakeLock"
        ).apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
            Unit
        } finally {
            wakeLock = null
        }
    }

    private fun stopForegroundAndSelf() {
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val CHANNEL_ACTIVE = "stream_recording_active"
        const val CHANNEL_DONE = "stream_recording_done"
        private const val NOTIFICATION_ID_ACTIVE = 4100
        private const val NOTIFICATION_ID_DONE_BASE = 5000

        const val ACTION_START = "com.example.action.RECORD_START"
        const val ACTION_RESUME_PENDING = "com.example.action.RECORD_RESUME_PENDING"
        const val ACTION_STOP_STREAM = "com.example.action.RECORD_STOP_STREAM"
        const val ACTION_STOP_ALL = "com.example.action.RECORD_STOP_ALL"

        private const val EXTRA_STREAM_ID = "extra_stream_id"
        private const val EXTRA_STREAM_NAME = "extra_stream_name"
        private const val EXTRA_STREAM_URL = "extra_stream_url"
        private const val EXTRA_PROTOCOL = "extra_protocol"
        private const val EXTRA_USER_AGENT = "extra_user_agent"

        private val _activeRecordings = MutableStateFlow<Map<Long, ActiveRecordingProgress>>(emptyMap())
        val activeRecordings: StateFlow<Map<Long, ActiveRecordingProgress>> = _activeRecordings.asStateFlow()

        fun startRecording(context: Context, stream: StreamEntity) {
            val intent = Intent(context, StreamRecordService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_STREAM_ID, stream.id)
                putExtra(EXTRA_STREAM_NAME, stream.name)
                putExtra(EXTRA_STREAM_URL, stream.url)
                putExtra(EXTRA_PROTOCOL, stream.protocol)
                putExtra(EXTRA_USER_AGENT, stream.userAgent)
            }
            startForegroundCompat(context, intent)
        }

        fun resumePending(context: Context) {
            val intent = Intent(context, StreamRecordService::class.java).apply {
                action = ACTION_RESUME_PENDING
            }
            startForegroundCompat(context, intent)
        }

        private fun startForegroundCompat(context: Context, intent: Intent) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopRecording(context: Context, streamId: Long) {
            val intent = Intent(context, StreamRecordService::class.java).apply {
                action = ACTION_STOP_STREAM
                putExtra(EXTRA_STREAM_ID, streamId)
            }
            context.startService(intent)
        }

        fun stopAll(context: Context) {
            val intent = Intent(context, StreamRecordService::class.java).apply {
                action = ACTION_STOP_ALL
            }
            context.startService(intent)
        }
    }
}
