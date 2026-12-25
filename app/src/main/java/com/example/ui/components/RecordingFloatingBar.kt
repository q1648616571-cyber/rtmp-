package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.recording.ActiveRecordingProgress
import com.example.ui.screens.formatDurationMs
import com.example.ui.screens.formatSizeBytes
import com.example.ui.screens.formatSpeedBps
import com.example.ui.theme.LiveCoral
import com.example.ui.theme.SignalTeal

/**
 * Policy-compliant in-app floating recording & download status monitor window
 * (no SYSTEM_ALERT_WINDOW required). Expandable to show live per-stream progress,
 * speed, size, and quick Stop / Manage actions.
 */
@Composable
fun RecordingStatusFloatingWindow(
    activeRecordings: Map<Long, ActiveRecordingProgress>,
    onStopStream: (Long) -> Unit,
    onStopAll: () -> Unit,
    onOpenRecordings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeList = remember(activeRecordings) { activeRecordings.values.toList() }
    if (activeList.isEmpty()) return

    var expanded by remember { mutableStateOf(false) }
    val totalBytes = remember(activeList) { activeList.sumOf { it.bytesWritten } }
    val totalSpeed = remember(activeList) { activeList.sumOf { it.speedBytesPerSec } }
    val first = activeList.first()

    val pulse = rememberInfiniteTransition(label = "float_rec_pulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "float_rec_alpha"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("recording_floating_window"),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xF0171D28),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, LiveCoral.copy(alpha = 0.65f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Compact summary header (tap to expand/collapse)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .alpha(dotAlpha)
                        .clip(CircleShape)
                        .background(LiveCoral)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (activeList.size == 1) {
                            "[${first.protocol.displayName}] ${first.streamName}"
                        } else {
                            "正在录制 ${activeList.size} 个直播间"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color(0xFFF3F6FC),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${formatDurationMs(first.elapsedMs)} · ${formatSizeBytes(totalBytes)} · ${formatSpeedBps(totalSpeed)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFB4C0D3),
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = onOpenRecordings,
                    modifier = Modifier.testTag("floating_open_recordings_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.OpenInFull,
                        contentDescription = stringResource(R.string.recordings_notification_view),
                        tint = SignalTeal,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.testTag("floating_expand_toggle")
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                        contentDescription = null,
                        tint = Color(0xFFD0D9E8)
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    activeList.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ProtocolBadge(protocol = item.protocol)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.streamName,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatDurationMs(item.elapsedMs)} · ${formatSizeBytes(item.bytesWritten)} · ${formatSpeedBps(item.speedBytesPerSec)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF9EABC0),
                                    maxLines = 1
                                )
                            }
                            IconButton(
                                onClick = { onStopStream(item.streamId) },
                                modifier = Modifier.testTag("floating_stop_stream_${item.streamId}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Stop,
                                    contentDescription = stringResource(R.string.action_record_stop),
                                    tint = LiveCoral
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onStopAll) {
                            Text(
                                text = stringResource(R.string.recordings_notification_stop_all),
                                color = LiveCoral
                            )
                        }
                        TextButton(onClick = onOpenRecordings) {
                            Text(
                                text = stringResource(R.string.recordings_floating_manage),
                                color = SignalTeal
                            )
                        }
                    }
                }
            }
        }
    }
}
