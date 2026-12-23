package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.SortOrder
import com.example.data.StreamFilter
import com.example.data.local.StreamEntity
import com.example.ui.components.StreamCard
import com.example.ui.state.StreamsDashboardState
import com.example.ui.theme.LiveCoral
import com.example.ui.theme.SignalTeal
import com.example.ui.theme.StarGold
import com.example.ui.theme.StatusOfflineRed
import com.example.ui.theme.StatusOnlineGreen

@Composable
fun StreamsScreen(
    uiState: StreamsDashboardState,
    onSearchQueryChange: (String) -> Unit,
    onFilterSelect: (StreamFilter) -> Unit,
    onSortSelect: (SortOrder) -> Unit,
    onCheckAllClick: () -> Unit,
    onPasteClick: () -> Unit,
    onImportM3uClick: () -> Unit,
    onAddClick: () -> Unit,
    onStreamPlayClick: (StreamEntity) -> Unit,
    onStreamExternalClick: (StreamEntity) -> Unit,
    onStreamFavoriteClick: (StreamEntity) -> Unit,
    onStreamCheckClick: (StreamEntity) -> Unit,
    onStreamMoreClick: (StreamEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 310.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("streams_grid"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Studio Hero Header Card
        item(span = { GridItemSpan(maxLineSpan) }) {
            StudioHeroCard(
                uiState = uiState,
                onCheckAllClick = onCheckAllClick,
                onPasteClick = onPasteClick,
                onImportM3uClick = onImportM3uClick
            )
        }

        // Search & Sort row
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_placeholder),
                            maxLines = 1
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null
                        )
                    },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchQueryChange("") },
                                modifier = Modifier.testTag("search_clear_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.action_clear)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("search_input")
                )

                Box {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        IconButton(
                            onClick = { sortMenuExpanded = true },
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("sort_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = stringResource(R.string.sort_label),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false }
                    ) {
                        SortOptionItem(
                            label = stringResource(R.string.sort_recent_added),
                            selected = uiState.sortOrder == SortOrder.RECENT_ADDED,
                            onClick = {
                                sortMenuExpanded = false
                                onSortSelect(SortOrder.RECENT_ADDED)
                            }
                        )
                        SortOptionItem(
                            label = stringResource(R.string.sort_recent_played),
                            selected = uiState.sortOrder == SortOrder.RECENT_PLAYED,
                            onClick = {
                                sortMenuExpanded = false
                                onSortSelect(SortOrder.RECENT_PLAYED)
                            }
                        )
                        SortOptionItem(
                            label = stringResource(R.string.sort_name),
                            selected = uiState.sortOrder == SortOrder.NAME,
                            onClick = {
                                sortMenuExpanded = false
                                onSortSelect(SortOrder.NAME)
                            }
                        )
                        SortOptionItem(
                            label = stringResource(R.string.sort_status),
                            selected = uiState.sortOrder == SortOrder.STATUS,
                            onClick = {
                                sortMenuExpanded = false
                                onSortSelect(SortOrder.STATUS)
                            }
                        )
                    }
                }
            }
        }

        // Filter Chips row
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val chips = listOf(
                    StreamFilter.ALL to stringResource(R.string.filter_all),
                    StreamFilter.ONLINE to stringResource(R.string.filter_online),
                    StreamFilter.FAVORITE to stringResource(R.string.filter_favorite),
                    StreamFilter.HLS to "HLS",
                    StreamFilter.FLV to "FLV",
                    StreamFilter.RTMP to "RTMP",
                    StreamFilter.RTMPS to "RTMPS"
                )
                chips.forEach { (filter, label) ->
                    val selected = uiState.selectedFilter == filter
                    FilterChip(
                        selected = selected,
                        onClick = { onFilterSelect(filter) },
                        label = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                    )
                }
            }
        }

        // Stream Cards or Empty State
        if (uiState.filteredStreams.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyStreamsState(
                    hasAnyStreams = uiState.totalCount > 0,
                    onAddClick = onAddClick,
                    onImportM3uClick = onImportM3uClick,
                    onClearFilterClick = {
                        onSearchQueryChange("")
                        onFilterSelect(StreamFilter.ALL)
                    }
                )
            }
        } else {
            items(
                items = uiState.filteredStreams,
                key = { it.id }
            ) { stream ->
                StreamCard(
                    stream = stream,
                    onPlayClick = { onStreamPlayClick(stream) },
                    onExternalPlayClick = { onStreamExternalClick(stream) },
                    onFavoriteClick = { onStreamFavoriteClick(stream) },
                    onCheckClick = { onStreamCheckClick(stream) },
                    onMoreClick = { onStreamMoreClick(stream) }
                )
            }
        }
    }
}

@Composable
private fun StudioHeroCard(
    uiState: StreamsDashboardState,
    onCheckAllClick: () -> Unit,
    onPasteClick: () -> Unit,
    onImportM3uClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFF0D1017),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_studio_hero_1798045630120),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(22.dp))
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xA60D1017),
                                Color(0xCC0D1017),
                                Color(0xEE0D1017)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(LiveCoral)
                            )
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color(0xFFF0F4FA)
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.hero_subtitle),
                            style = MaterialTheme.typography.labelMedium,
                            color = SignalTeal
                        )
                    }
                }

                // Live stats row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatBadge(
                        label = stringResource(R.string.stat_total),
                        value = uiState.totalCount.toString(),
                        accent = Color(0xFFF0F4FA),
                        modifier = Modifier.weight(1f)
                    )
                    StatBadge(
                        label = stringResource(R.string.stat_online),
                        value = uiState.onlineCount.toString(),
                        accent = StatusOnlineGreen,
                        modifier = Modifier.weight(1f)
                    )
                    StatBadge(
                        label = stringResource(R.string.stat_favorites),
                        value = uiState.favoriteCount.toString(),
                        accent = StarGold,
                        modifier = Modifier.weight(1f)
                    )
                    StatBadge(
                        label = stringResource(R.string.stat_offline),
                        value = uiState.offlineCount.toString(),
                        accent = StatusOfflineRed,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Quick actions strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onCheckAllClick,
                        enabled = uiState.totalCount > 0 && !uiState.isBatchChecking,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1.1f)
                            .testTag("hero_check_all_button")
                    ) {
                        if (uiState.isBatchChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.NetworkCheck,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (uiState.isBatchChecking) {
                                stringResource(R.string.action_checking)
                            } else {
                                stringResource(R.string.action_check_all)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = onPasteClick,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("hero_paste_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentPaste,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_paste_clipboard),
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = onImportM3uClick,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("hero_import_m3u_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FileOpen,
                            contentDescription = null,
                            tint = SignalTeal,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_import_m3u),
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBadge(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = Color(0x99141923),
        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = accent,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFB4C0D3),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun EmptyStreamsState(
    hasAnyStreams: Boolean,
    onAddClick: () -> Unit,
    onImportM3uClick: () -> Unit,
    onClearFilterClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_streams_1798045631755),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .height(180.dp)
                .clip(RoundedCornerShape(20.dp))
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = if (hasAnyStreams) {
                stringResource(R.string.empty_filter_title)
            } else {
                stringResource(R.string.empty_streams_title)
            },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (hasAnyStreams) {
                stringResource(R.string.empty_filter_desc)
            } else {
                stringResource(R.string.empty_streams_desc)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        AnimatedVisibility(visible = !hasAnyStreams) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onAddClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("empty_add_stream_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_add_stream))
                }
                OutlinedButton(
                    onClick = onImportM3uClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("empty_import_m3u_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.FileOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_import_m3u))
                }
            }
        }
        AnimatedVisibility(visible = hasAnyStreams) {
            OutlinedButton(
                onClick = onClearFilterClick,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("empty_clear_filter_button")
            ) {
                Text("清空筛选条件")
            }
        }
    }
}

@Composable
private fun SortOptionItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        },
        onClick = onClick
    )
}
