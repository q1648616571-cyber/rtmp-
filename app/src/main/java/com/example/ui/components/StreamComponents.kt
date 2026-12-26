package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.graphics.BitmapFactory
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.data.StreamMetadataExtractor
import com.example.data.StreamProtocol
import com.example.data.StreamStatus
import com.example.data.StreamUrlUtils
import com.example.data.local.StreamEntity
import com.example.ui.theme.ProtocolFlvColor
import com.example.ui.theme.ProtocolHlsColor
import com.example.ui.theme.ProtocolRtmpColor
import com.example.ui.theme.ProtocolRtmpsColor
import com.example.ui.theme.StarGold
import com.example.ui.theme.StatusCheckingAmber
import com.example.ui.theme.StatusCheckingBg
import com.example.ui.theme.StatusOfflineBg
import com.example.ui.theme.StatusOfflineRed
import com.example.ui.theme.StatusOnlineBg
import com.example.ui.theme.StatusOnlineGreen
import com.example.ui.theme.StatusUnknownBg
import com.example.ui.theme.StatusUnknownSlate
import java.io.File

const val PUBLIC_TEST_HLS_URL =
    "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8"

@Composable
fun protocolColor(protocol: StreamProtocol): Color = when (protocol) {
    StreamProtocol.HLS -> ProtocolHlsColor
    StreamProtocol.FLV -> ProtocolFlvColor
    StreamProtocol.RTMP -> ProtocolRtmpColor
    StreamProtocol.RTMPS -> ProtocolRtmpsColor
    StreamProtocol.OTHER -> StatusUnknownSlate
}

@Composable
fun ProtocolBadge(
    protocol: StreamProtocol,
    modifier: Modifier = Modifier
) {
    val accent = protocolColor(protocol)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = Color(0xCC0D1017),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.75f))
    ) {
        Text(
            text = protocol.displayName,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun StatusPill(
    status: StreamStatus,
    latencyMs: Long?,
    modifier: Modifier = Modifier
) {
    val (dotColor, bgColor, label) = when (status) {
        StreamStatus.ONLINE -> Triple(
            StatusOnlineGreen,
            StatusOnlineBg.copy(alpha = 0.9f),
            if (latencyMs != null) "${stringResource(R.string.status_online)} · ${latencyMs}ms"
            else stringResource(R.string.status_online)
        )
        StreamStatus.OFFLINE -> Triple(
            StatusOfflineRed,
            StatusOfflineBg.copy(alpha = 0.9f),
            stringResource(R.string.status_offline)
        )
        StreamStatus.CHECKING -> Triple(
            StatusCheckingAmber,
            StatusCheckingBg.copy(alpha = 0.9f),
            stringResource(R.string.status_checking)
        )
        StreamStatus.UNKNOWN -> Triple(
            StatusUnknownSlate,
            StatusUnknownBg.copy(alpha = 0.9f),
            stringResource(R.string.status_unknown)
        )
    }

    val pulseAlpha = if (status == StreamStatus.CHECKING) {
        val transition = rememberInfiniteTransition(label = "checking_pulse")
        transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
            label = "pulse_alpha"
        ).value
    } else {
        1f
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(100.dp),
        color = bgColor,
        border = BorderStroke(0.75.dp, dotColor.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .alpha(pulseAlpha)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = dotColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun StreamCoverImage(
    coverPath: String?,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val coverBitmap by produceState<ImageBitmap?>(initialValue = null, coverPath) {
        val path = coverPath?.takeIf { it.isNotBlank() }
        value = if (path == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                decodeSampledBitmap(path, reqWidth = 480, reqHeight = 270)?.asImageBitmap()
            }
        }
    }
    if (coverBitmap != null) {
        Image(
            bitmap = coverBitmap!!,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Image(
            painter = painterResource(id = R.drawable.img_default_cover_1798045630832),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    }
}

private fun decodeSampledBitmap(path: String, reqWidth: Int, reqHeight: Int): android.graphics.Bitmap? {
    return try {
        val file = File(path)
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var inSampleSize = 1
        if (bounds.outHeight > reqHeight || bounds.outWidth > reqWidth) {
            val halfHeight = bounds.outHeight / 2
            val halfWidth = bounds.outWidth / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
        }.let { opts -> BitmapFactory.decodeFile(path, opts) }
    } catch (_: Throwable) {
        null
    }
}

@Composable
fun StreamCard(
    stream: StreamEntity,
    isRecording: Boolean = false,
    recordingElapsedText: String? = null,
    onPlayClick: () -> Unit,
    onExternalPlayClick: () -> Unit,
    onRecordClick: () -> Unit = {},
    onFavoriteClick: () -> Unit,
    onCheckClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("stream_card_${stream.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        onClick = onPlayClick
    ) {
        Column {
            // Cover artwork area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            ) {
                StreamCoverImage(
                    coverPath = stream.coverPath,
                    contentDescription = stream.name,
                    modifier = Modifier.fillMaxSize()
                )

                // Scrim gradients for crisp badge readability
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0x66000000),
                                    Color.Transparent,
                                    Color(0xB30D1017)
                                )
                            )
                        )
                )

                // Top-left protocol pill + optional live REC badge
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProtocolBadge(protocol = stream.protocolEnum)
                    if (isRecording) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xDD3E161C),
                            border = BorderStroke(1.dp, com.example.ui.theme.LiveCoral)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(com.example.ui.theme.LiveCoral)
                                )
                                Text(
                                    text = if (!recordingElapsedText.isNullOrBlank()) "REC $recordingElapsedText" else "REC",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = com.example.ui.theme.LiveCoral
                                )
                            }
                        }
                    }
                }

                // Top-right favorite star button (48.dp touch target)
                IconButton(
                    onClick = onFavoriteClick,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .testTag("stream_favorite_button_${stream.id}")
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0x990D1017)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (stream.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = if (stream.isFavorite) {
                                stringResource(R.string.action_unfavorite)
                            } else {
                                stringResource(R.string.action_favorite)
                            },
                            tint = if (stream.isFavorite) StarGold else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Bottom-left status pill
                StatusPill(
                    status = stream.statusEnum,
                    latencyMs = stream.latencyMs,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                )

                // Center play cue
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0x880D1017)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.action_play_internal),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // Metadata & quick action row
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text(
                    text = stream.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val identityLine = remember(stream.streamCode, stream.streamerName, stream.videoInfo) {
                    listOfNotNull(
                        stream.streamCode.takeIf { it.isNotBlank() }?.let { "ID: $it" },
                        stream.streamerName.takeIf { it.isNotBlank() },
                        stream.videoInfo.takeIf { it.isNotBlank() }
                    ).joinToString(" · ")
                }
                if (identityLine.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = identityLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = stream.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!stream.statusDetail.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stream.statusDetail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalButton(
                        onClick = onPlayClick,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("stream_play_button_${stream.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_play_internal),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }

                    IconButton(
                        onClick = onRecordClick,
                        modifier = Modifier.testTag("stream_record_button_${stream.id}")
                    ) {
                        Icon(
                            imageVector = if (isRecording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                            contentDescription = if (isRecording) {
                                stringResource(R.string.action_record_stop)
                            } else {
                                stringResource(R.string.action_record_start)
                            },
                            tint = if (isRecording) com.example.ui.theme.LiveCoral else com.example.ui.theme.LiveCoral.copy(alpha = 0.8f)
                        )
                    }

                    IconButton(
                        onClick = onExternalPlayClick,
                        modifier = Modifier.testTag("stream_external_button_${stream.id}")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = stringResource(R.string.action_play_external),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    IconButton(
                        onClick = onCheckClick,
                        modifier = Modifier.testTag("stream_check_button_${stream.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NetworkCheck,
                            contentDescription = stringResource(R.string.action_check_status),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = onMoreClick,
                        modifier = Modifier.testTag("stream_more_button_${stream.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.action_rename),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StreamGrid2Card(
    stream: StreamEntity,
    isRecording: Boolean = false,
    recordingElapsedText: String? = null,
    onPlayClick: () -> Unit,
    onRecordClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("stream_grid2_card_${stream.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (isRecording) 1.25.dp else 1.dp,
            color = if (isRecording) com.example.ui.theme.LiveCoral.copy(alpha = 0.75f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        onClick = onPlayClick
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            ) {
                StreamCoverImage(
                    coverPath = stream.coverPath,
                    contentDescription = stream.name,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x55000000), Color.Transparent, Color(0xBB0D1017))
                            )
                        )
                )

                // Top-left protocol / REC pill
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ProtocolBadge(protocol = stream.protocolEnum)
                    if (isRecording) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xDD3E161C),
                            border = BorderStroke(0.75.dp, com.example.ui.theme.LiveCoral)
                        ) {
                            Text(
                                text = if (!recordingElapsedText.isNullOrBlank()) "REC $recordingElapsedText" else "REC",
                                style = MaterialTheme.typography.labelSmall,
                                color = com.example.ui.theme.LiveCoral,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // Top-right favorite star (48.dp touch target)
                IconButton(
                    onClick = onFavoriteClick,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .testTag("grid2_fav_${stream.id}")
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0x990D1017)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (stream.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = stringResource(R.string.action_favorite),
                            tint = if (stream.isFavorite) StarGold else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Bottom-left status dot pill
                StatusPill(
                    status = stream.statusEnum,
                    latencyMs = stream.latencyMs,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)
            ) {
                Text(
                    text = stream.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 6.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stream.streamCode.takeIf { it.isNotBlank() }?.let { "ID: $it" }
                            ?: stream.url.removePrefix("https://").removePrefix("http://"),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal),
                        color = if (stream.streamCode.isNotBlank()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onRecordClick,
                        modifier = Modifier.testTag("grid2_rec_${stream.id}")
                    ) {
                        Icon(
                            imageVector = if (isRecording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                            contentDescription = if (isRecording) {
                                stringResource(R.string.action_record_stop)
                            } else {
                                stringResource(R.string.action_record_start)
                            },
                            tint = com.example.ui.theme.LiveCoral,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onMoreClick,
                        modifier = Modifier.testTag("grid2_more_${stream.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.action_rename),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StreamGrid3Tile(
    stream: StreamEntity,
    isRecording: Boolean = false,
    onPlayClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dotColor = when (stream.statusEnum) {
        StreamStatus.ONLINE -> StatusOnlineGreen
        StreamStatus.OFFLINE -> StatusOfflineRed
        StreamStatus.CHECKING -> StatusCheckingAmber
        StreamStatus.UNKNOWN -> StatusUnknownSlate
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .testTag("stream_grid3_tile_${stream.id}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (isRecording) 1.5.dp else 0.75.dp,
            color = if (isRecording) com.example.ui.theme.LiveCoral
            else MaterialTheme.colorScheme.outlineVariant
        ),
        onClick = onPlayClick
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            StreamCoverImage(
                coverPath = stream.coverPath,
                contentDescription = stream.name,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x66000000), Color.Transparent, Color(0xDD0D1017))
                        )
                    )
            )

            // Top-left status dot + protocol tiny label
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isRecording) com.example.ui.theme.LiveCoral else dotColor)
                )
                Text(
                    text = if (isRecording) "REC" else stream.protocolEnum.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isRecording) com.example.ui.theme.LiveCoral else protocolColor(stream.protocolEnum)
                )
            }

            // Top-right more trigger (48.dp hit area)
            IconButton(
                onClick = onMoreClick,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .testTag("grid3_more_${stream.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.action_rename),
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(16.dp)
                )
            }

            // Bottom title overlay
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 7.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (stream.isFavorite) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = StarGold,
                        modifier = Modifier.size(12.dp)
                    )
                }
                Text(
                    text = stream.name,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun AddEditStreamDialog(
    initialStream: StreamEntity? = null,
    prefilledUrl: String = "",
    prefilledName: String = "",
    onPasteClipboard: () -> String?,
    onDismiss: () -> Unit,
    onConfirm: (name: String, url: String, notes: String, userAgent: String) -> Unit
) {
    var name by remember(initialStream, prefilledName) {
        mutableStateOf(initialStream?.name ?: prefilledName)
    }
    var url by remember(initialStream, prefilledUrl) {
        mutableStateOf(initialStream?.url ?: prefilledUrl)
    }
    var notes by remember(initialStream) { mutableStateOf(initialStream?.notes.orEmpty()) }
    var userAgent by remember(initialStream) { mutableStateOf(initialStream?.userAgent.orEmpty()) }
    var showError by remember { mutableStateOf(false) }

    val detectedProtocol = remember(url) {
        if (url.isNotBlank() && StreamUrlUtils.isValidStreamUrl(url)) {
            StreamUrlUtils.detectProtocol(url)
        } else {
            null
        }
    }
    val detectedMeta = remember(url) {
        if (url.isNotBlank() && StreamUrlUtils.isValidStreamUrl(url)) {
            StreamMetadataExtractor.extractFromUrl(url)
        } else {
            null
        }
    }
    val detectedDisplayName = remember(detectedMeta) { detectedMeta?.buildDisplayName() }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (initialStream == null) {
                        stringResource(R.string.dialog_add_title)
                    } else {
                        stringResource(R.string.dialog_edit_title)
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                if (detectedProtocol != null) {
                    ProtocolBadge(protocol = detectedProtocol)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        showError = false
                    },
                    label = { Text(stringResource(R.string.field_stream_url)) },
                    placeholder = { Text(stringResource(R.string.field_stream_url_hint)) },
                    isError = showError,
                    supportingText = if (showError) {
                        { Text(stringResource(R.string.error_invalid_url)) }
                    } else null,
                    singleLine = false,
                    maxLines = 3,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stream_url_input")
                )

                // Helpful quick-fill chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val pasted = onPasteClipboard()
                            val extracted = StreamUrlUtils.extractFirstStreamUrl(pasted)
                            if (extracted != null) {
                                url = extracted
                                if (name.isBlank()) {
                                    name = StreamUrlUtils.suggestNameFromUrl(extracted)
                                }
                                showError = false
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dialog_paste_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_paste_clipboard),
                            maxLines = 1,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    if (initialStream == null) {
                        OutlinedButton(
                            onClick = {
                                url = PUBLIC_TEST_HLS_URL
                                if (name.isBlank()) name = "Apple HLS 示例测试流"
                                showError = false
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dialog_test_hls_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WifiTethering,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "HLS 测试源",
                                maxLines = 1,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }

                if (!detectedDisplayName.isNullOrBlank() && detectedDisplayName != name.trim()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.dialog_detected_meta, detectedDisplayName),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { name = detectedDisplayName },
                                modifier = Modifier.testTag("dialog_apply_meta_button")
                            ) {
                                Text(stringResource(R.string.dialog_apply_detected))
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.field_stream_name)) },
                    placeholder = { Text(stringResource(R.string.field_stream_name_hint)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stream_name_input")
                )

                OutlinedTextField(
                    value = userAgent,
                    onValueChange = { userAgent = it },
                    label = { Text(stringResource(R.string.field_user_agent)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stream_ua_input")
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.field_stream_notes)) },
                    singleLine = false,
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stream_notes_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedUrl = url.trim()
                    if (!StreamUrlUtils.isValidStreamUrl(trimmedUrl)) {
                        showError = true
                    } else {
                        onConfirm(name, trimmedUrl, notes, userAgent)
                    }
                },
                modifier = Modifier.testTag("dialog_save_stream_button")
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun DeleteConfirmDialog(
    stream: StreamEntity,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.confirm_delete_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Text(
                text = stringResource(R.string.confirm_delete_desc, stream.name),
                style = MaterialTheme.typography.bodyLarge
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("confirm_delete_button")
            ) {
                Text(stringResource(R.string.action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamMoreSheet(
    stream: StreamEntity,
    isRecording: Boolean = false,
    onDismiss: () -> Unit,
    onRecordToggle: () -> Unit = {},
    onRenameEdit: () -> Unit,
    onCustomCover: () -> Unit,
    onResetCover: () -> Unit,
    onExternalPlayer: () -> Unit,
    onCopyUrl: () -> Unit,
    onShareUrl: () -> Unit,
    onCheckStatus: () -> Unit,
    onDelete: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StreamCoverImage(
                    coverPath = stream.coverPath,
                    contentDescription = stream.name,
                    modifier = Modifier
                        .size(width = 64.dp, height = 38.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stream.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(stream.protocolEnum.displayName)
                            if (stream.streamCode.isNotBlank()) append(" · ID: ${stream.streamCode}")
                            if (stream.videoInfo.isNotBlank()) append(" · ${stream.videoInfo}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = protocolColor(stream.protocolEnum),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            SheetActionItem(
                icon = if (isRecording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                label = if (isRecording) {
                    stringResource(R.string.action_record_stop)
                } else {
                    stringResource(R.string.action_record_start)
                },
                tint = com.example.ui.theme.LiveCoral,
                onClick = { onDismiss(); onRecordToggle() },
                testTag = "sheet_record_toggle"
            )
            SheetActionItem(
                icon = Icons.AutoMirrored.Filled.OpenInNew,
                label = stringResource(R.string.action_play_external),
                onClick = { onDismiss(); onExternalPlayer() },
                testTag = "sheet_external_player"
            )
            SheetActionItem(
                icon = Icons.Filled.Edit,
                label = stringResource(R.string.action_rename),
                onClick = { onDismiss(); onRenameEdit() },
                testTag = "sheet_rename"
            )
            SheetActionItem(
                icon = Icons.Filled.Image,
                label = stringResource(R.string.action_custom_cover),
                onClick = { onDismiss(); onCustomCover() },
                testTag = "sheet_custom_cover"
            )
            if (!stream.coverPath.isNullOrBlank()) {
                SheetActionItem(
                    icon = Icons.Filled.Restore,
                    label = stringResource(R.string.action_reset_cover),
                    onClick = { onDismiss(); onResetCover() },
                    testTag = "sheet_reset_cover"
                )
            }
            SheetActionItem(
                icon = Icons.Filled.NetworkCheck,
                label = stringResource(R.string.action_check_status),
                onClick = { onDismiss(); onCheckStatus() },
                testTag = "sheet_check_status"
            )
            SheetActionItem(
                icon = Icons.Filled.ContentCopy,
                label = stringResource(R.string.action_copy_url),
                onClick = { onDismiss(); onCopyUrl() },
                testTag = "sheet_copy_url"
            )
            SheetActionItem(
                icon = Icons.Filled.Share,
                label = stringResource(R.string.action_share_url),
                onClick = { onDismiss(); onShareUrl() },
                testTag = "sheet_share_url"
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )
            SheetActionItem(
                icon = Icons.Filled.DeleteOutline,
                label = stringResource(R.string.action_delete),
                tint = MaterialTheme.colorScheme.error,
                onClick = { onDismiss(); onDelete() },
                testTag = "sheet_delete"
            )
        }
    }
}

@Composable
private fun SheetActionItem(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            color = tint
        )
    }
}
