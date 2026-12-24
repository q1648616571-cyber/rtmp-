package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.GridLayoutMode
import com.example.data.local.StreamEntity
import com.example.data.recording.ActiveRecordingProgress
import com.example.ui.components.StreamCard
import com.example.ui.components.StreamGrid2Card
import com.example.ui.components.StreamGrid3Tile
import com.example.ui.theme.StarGold

@Composable
fun FavoritesScreen(
    favoriteStreams: List<StreamEntity>,
    layoutMode: GridLayoutMode = GridLayoutMode.GRID_2,
    activeRecordings: Map<Long, ActiveRecordingProgress> = emptyMap(),
    onStreamPlayClick: (StreamEntity) -> Unit,
    onStreamExternalClick: (StreamEntity) -> Unit,
    onStreamRecordClick: (StreamEntity) -> Unit = {},
    onStreamFavoriteClick: (StreamEntity) -> Unit,
    onStreamCheckClick: (StreamEntity) -> Unit,
    onStreamMoreClick: (StreamEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val columns = when (layoutMode) {
        GridLayoutMode.LIST -> GridCells.Fixed(1)
        GridLayoutMode.GRID_2 -> GridCells.Fixed(2)
        GridLayoutMode.GRID_3 -> GridCells.Fixed(3)
    }
    val spacing = when (layoutMode) {
        GridLayoutMode.LIST -> 14.dp
        GridLayoutMode.GRID_2 -> 10.dp
        GridLayoutMode.GRID_3 -> 8.dp
    }

    LazyVerticalGrid(
        columns = columns,
        modifier = modifier
            .fillMaxSize()
            .testTag("favorites_grid"),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = StarGold,
                    modifier = Modifier.size(26.dp)
                )
                Column {
                    Text(
                        text = stringResource(R.string.nav_favorites),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "共收藏 ${favoriteStreams.size} 个直播源",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (favoriteStreams.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 48.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = StarGold.copy(alpha = 0.5f),
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.empty_favorites_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.empty_favorites_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(
                items = favoriteStreams,
                key = { it.id }
            ) { stream ->
                val activeRec = activeRecordings[stream.id]
                when (layoutMode) {
                    GridLayoutMode.GRID_2 -> StreamGrid2Card(
                        stream = stream,
                        isRecording = activeRec != null,
                        recordingElapsedText = activeRec?.let { formatDurationMs(it.elapsedMs) },
                        onPlayClick = { onStreamPlayClick(stream) },
                        onRecordClick = { onStreamRecordClick(stream) },
                        onFavoriteClick = { onStreamFavoriteClick(stream) },
                        onMoreClick = { onStreamMoreClick(stream) }
                    )
                    GridLayoutMode.GRID_3 -> StreamGrid3Tile(
                        stream = stream,
                        isRecording = activeRec != null,
                        onPlayClick = { onStreamPlayClick(stream) },
                        onMoreClick = { onStreamMoreClick(stream) }
                    )
                    GridLayoutMode.LIST -> StreamCard(
                        stream = stream,
                        isRecording = activeRec != null,
                        recordingElapsedText = activeRec?.let { formatDurationMs(it.elapsedMs) },
                        onPlayClick = { onStreamPlayClick(stream) },
                        onExternalPlayClick = { onStreamExternalClick(stream) },
                        onRecordClick = { onStreamRecordClick(stream) },
                        onFavoriteClick = { onStreamFavoriteClick(stream) },
                        onCheckClick = { onStreamCheckClick(stream) },
                        onMoreClick = { onStreamMoreClick(stream) }
                    )
                }
            }
        }
    }
}
