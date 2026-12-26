package com.example.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.RecordingEntity
import com.example.data.local.RecordingStatus
import com.example.data.recording.ActiveRecordingProgress
import com.example.ui.components.ProtocolBadge
import com.example.ui.theme.LiveCoral
import com.example.ui.theme.LiveCoralContainer
import com.example.ui.theme.SignalTeal
import com.example.ui.theme.StatusOfflineRed
import com.example.ui.theme.StatusOnlineBg
import com.example.ui.theme.StatusOnlineGreen
import com.example.ui.theme.StatusUnknownBg
import com.example.ui.theme.StatusUnknownSlate
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RecordingsScreen(
    activeRecordings: Map<Long, ActiveRecordingProgress>,
    recordings: List<RecordingEntity>,
    storageSizeText: String,
    onStopStreamRecording: (Long) -> Unit,
    onStopAllClick: () -> Unit,
    onRetryRecording: (RecordingEntity) -> Unit = {},
    onClearFailedClick: () -> Unit = {},
    onPlayRecording: (RecordingEntity) -> Unit,
    onExportRecording: (RecordingEntity) -> Unit,
    onShareRecording: (RecordingEntity) -> Unit,
    onDeleteRecording: (RecordingEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<RecordingEntity?>(null) }
    var selectedStatusFilter by remember { mutableStateOf<RecordingStatus?>(null) }
    val activeList = remember(activeRecordings) { activeRecordings.values.toList() }
    val rawHistoryList = remember(recordings, activeRecordings) {
        val activeIds = activeRecordings.values.map { it.recordingId }.toSet()
        recordings.filter { it.id !in activeIds }
    }
    val failedCount = remember(rawHistoryList) {
        rawHistoryList.count { it.statusEnum == RecordingStatus.FAILED || it.fileSizeBytes <= 0L }
    }
    val historyList = remember(rawHistoryList, selectedStatusFilter) {
        if (selectedStatusFilter == null) rawHistoryList
        else rawHistoryList.filter { it.statusEnum == selectedStatusFilter }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("recordings_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VideoLibrary,
                            contentDescription = null,
                            tint = SignalTeal,
                            modifier = Modifier.size(26.dp)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.nav_recordings),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = stringResource(R.string.recordings_storage_summary, storageSizeText),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (activeList.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onStopAllClick,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, LiveCoral),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LiveCoral),
                            modifier = Modifier.testTag("recordings_stop_all_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Stop,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.recordings_notification_stop_all))
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = stringResource(R.string.recordings_note_protocol),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        }

        // Active recordings section
        if (activeList.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.recordings_section_active),
                    style = MaterialTheme.typography.titleMedium,
                    color = LiveCoral,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(activeList, key = { "active_${it.recordingId}" }) { progress ->
                ActiveRecordingCard(
                    progress = progress,
                    onStopClick = { onStopStreamRecording(progress.streamId) }
                )
            }
        }

        // History section
        if (rawHistoryList.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.recordings_section_history),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (failedCount > 0) {
                        TextButton(
                            onClick = onClearFailedClick,
                            modifier = Modifier.testTag("recordings_clear_failed_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CleaningServices,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${stringResource(R.string.recordings_clear_failed)} ($failedCount)",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val chips = listOf(
                        null to stringResource(R.string.recordings_filter_all),
                        RecordingStatus.COMPLETED to stringResource(R.string.recordings_status_completed),
                        RecordingStatus.STOPPED to stringResource(R.string.recordings_status_stopped),
                        RecordingStatus.FAILED to stringResource(R.string.recordings_status_failed)
                    )
                    chips.forEach { (status, label) ->
                        FilterChip(
                            selected = selectedStatusFilter == status,
                            onClick = { selectedStatusFilter = status },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.testTag("rec_filter_${status?.name?.lowercase() ?: "all"}")
                        )
                    }
                }
            }
            items(historyList, key = { it.id }) { recording ->
                RecordingHistoryCard(
                    recording = recording,
                    onRetryClick = { onRetryRecording(recording) },
                    onPlayClick = { onPlayRecording(recording) },
                    onExportClick = { onExportRecording(recording) },
                    onShareClick = { onShareRecording(recording) },
                    onDeleteClick = { pendingDelete = recording }
                )
            }
        }

        if (activeList.isEmpty() && rawHistoryList.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 36.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FiberManualRecord,
                            contentDescription = null,
                            tint = LiveCoral.copy(alpha = 0.55f),
                            modifier = Modifier.size(54.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.empty_recordings_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.empty_recordings_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { rec ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.confirm_delete_recording_title)) },
            text = { Text(stringResource(R.string.confirm_delete_recording_desc, rec.streamName)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteRecording(rec)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    )
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun ActiveRecordingCard(
    progress: ActiveRecordingProgress,
    onStopClick: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "rec_blink")
    val alpha by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "rec_dot_alpha"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_recording_card_${progress.streamId}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.2.dp, LiveCoral.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = LiveCoralContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .alpha(alpha)
                                    .clip(CircleShape)
                                    .background(LiveCoral)
                            )
                            Text(
                                text = "REC",
                                style = MaterialTheme.typography.labelSmall,
                                color = LiveCoral
                            )
                        }
                    }
                    Text(
                        text = progress.streamName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(
                    onClick = onStopClick,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = LiveCoralContainer,
                        contentColor = LiveCoral
                    ),
                    modifier = Modifier.testTag("stop_recording_button_${progress.streamId}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.player_rec_stop))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricChip(label = "时长", value = formatDurationMs(progress.elapsedMs), modifier = Modifier.weight(1f))
                MetricChip(label = "已写入", value = formatSizeBytes(progress.bytesWritten), modifier = Modifier.weight(1f))
                MetricChip(label = "速率", value = formatSpeedBps(progress.speedBytesPerSec), modifier = Modifier.weight(1f))
            }

            Text(
                text = if (progress.segmentCount > 0) {
                    "${progress.statusText} · 已抓取 ${progress.segmentCount} 个分片"
                } else {
                    progress.statusText
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RecordingHistoryCard(
    recording: RecordingEntity,
    onRetryClick: () -> Unit,
    onPlayClick: () -> Unit,
    onExportClick: () -> Unit,
    onShareClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val fileExists = remember(recording.filePath) {
        File(recording.filePath).let { it.exists() && it.length() > 0L }
    }
    val (statusLabel, statusColor, statusBg) = when (recording.statusEnum) {
        RecordingStatus.COMPLETED -> Triple(
            stringResource(R.string.recordings_status_completed),
            StatusOnlineGreen,
            StatusOnlineBg
        )
        RecordingStatus.STOPPED -> Triple(
            stringResource(R.string.recordings_status_stopped),
            StatusUnknownSlate,
            StatusUnknownBg
        )
        RecordingStatus.FAILED -> Triple(
            stringResource(R.string.recordings_status_failed),
            StatusOfflineRed,
            LiveCoralContainer
        )
        RecordingStatus.RECORDING -> Triple(
            "录制中",
            LiveCoral,
            LiveCoralContainer
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("recording_card_${recording.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    ProtocolBadge(protocol = recording.protocolEnum)
                    Text(
                        text = recording.streamName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = statusBg
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = "${formatTimestamp(recording.startedAt)} · ${formatDurationMs(recording.durationMs)} · ${formatSizeBytes(recording.fileSizeBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (recording.endReason.isNotBlank()) {
                Text(
                    text = recording.endReason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (fileExists) {
                    FilledTonalButton(
                        onClick = onPlayClick,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("recording_play_button_${recording.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_play_internal))
                    }
                } else {
                    FilledTonalButton(
                        onClick = onRetryClick,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = LiveCoralContainer,
                            contentColor = LiveCoral
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("recording_retry_button_${recording.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.recordings_retry_record))
                    }
                }

                if (fileExists) {
                    IconButton(
                        onClick = onRetryClick,
                        modifier = Modifier.testTag("recording_retry_icon_${recording.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.recordings_retry_record),
                            tint = LiveCoral
                        )
                    }
                }

                IconButton(
                    onClick = onExportClick,
                    enabled = fileExists,
                    modifier = Modifier.testTag("recording_export_button_${recording.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Download,
                        contentDescription = stringResource(R.string.action_export_downloads),
                        tint = if (fileExists) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onShareClick,
                    enabled = fileExists,
                    modifier = Modifier.testTag("recording_share_button_${recording.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = stringResource(R.string.action_share_file),
                        tint = if (fileExists) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outline
                    )
                }

                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier.testTag("recording_delete_button_${recording.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier.padding(vertical = 7.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

fun formatDurationMs(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val h = totalSeconds / 3600L
    val m = (totalSeconds % 3600L) / 60L
    val s = totalSeconds % 60L
    return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

fun formatSizeBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

fun formatSpeedBps(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return "0 KB/s"
    val kb = bytesPerSec / 1024.0
    return if (kb < 1024.0) String.format(Locale.US, "%.0f KB/s", kb)
    else String.format(Locale.US, "%.2f MB/s", kb / 1024.0)
}

private fun formatTimestamp(ms: Long): String {
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ms))
}
