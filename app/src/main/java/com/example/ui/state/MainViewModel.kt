package com.example.ui.state

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.DefaultPlayerMode
import com.example.data.GridLayoutMode
import com.example.data.SortOrder
import com.example.data.StreamFilter
import com.example.data.StreamMetadataInfo
import com.example.data.StreamProtocol
import com.example.data.StreamStatus
import com.example.data.StreamUrlUtils
import com.example.data.ThemeMode
import com.example.data.local.RecordingEntity
import com.example.data.local.StreamEntity
import com.example.data.network.StreamProbeService
import com.example.data.recording.ActiveRecordingProgress
import com.example.data.repository.AppSettings
import com.example.data.repository.PreferencesRepository
import com.example.data.repository.RecordingRepository
import com.example.data.repository.StreamRepository
import com.example.data.storage.StreamBackupManager
import com.example.service.StreamRecordService
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

sealed interface UiEvent {
    data class ShowMessage(val message: String, val undoStream: StreamEntity? = null) : UiEvent
    data class OpenAddDialogWithUrl(val url: String, val suggestedName: String = "") : UiEvent
}

data class StreamsDashboardState(
    val allStreams: List<StreamEntity> = emptyList(),
    val filteredStreams: List<StreamEntity> = emptyList(),
    val favoriteStreams: List<StreamEntity> = emptyList(),
    val searchQuery: String = "",
    val selectedFilter: StreamFilter = StreamFilter.ALL,
    val sortOrder: SortOrder = SortOrder.RECENT_ADDED,
    val isBatchChecking: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val coverCacheSizeText: String = "0 KB",
    val recordingStorageSizeText: String = "0 KB",
    val recordingFileCount: Int = 0,
    val totalCount: Int = 0,
    val onlineCount: Int = 0,
    val offlineCount: Int = 0,
    val favoriteCount: Int = 0
)

private data class FilterCriteria(
    val query: String,
    val filter: StreamFilter,
    val sortOrder: SortOrder,
    val isBatchChecking: Boolean
)

class MainViewModel(
    private val streamRepository: StreamRepository,
    private val recordingRepository: RecordingRepository,
    private val preferencesRepository: PreferencesRepository,
    private val probeService: StreamProbeService,
    private val appContext: Context
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val selectedFilter = MutableStateFlow(StreamFilter.ALL)
    private val sortOrder = MutableStateFlow(SortOrder.RECENT_ADDED)
    private val isBatchChecking = MutableStateFlow(false)
    private val coverCacheSizeText = MutableStateFlow("0 KB")
    private val recordingStorageSizeText = MutableStateFlow("0 KB")

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 10)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    val settings: StateFlow<AppSettings> = preferencesRepository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings()
    )

    val activeRecordings: StateFlow<Map<Long, ActiveRecordingProgress>> =
        StreamRecordService.activeRecordings

    val recordings: StateFlow<List<RecordingEntity>> = recordingRepository.allRecordings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val filterCriteria = combine(
        searchQuery,
        selectedFilter,
        sortOrder,
        isBatchChecking
    ) { query, filter, sort, checking ->
        FilterCriteria(query, filter, sort, checking)
    }

    val uiState: StateFlow<StreamsDashboardState> = combine(
        streamRepository.allStreams,
        filterCriteria,
        preferencesRepository.settings,
        coverCacheSizeText,
        recordings
    ) { all, criteria, appSettings, cacheText, allRecordings ->
        val query = criteria.query
        val filter = criteria.filter
        val sort = criteria.sortOrder

        val filtered = all.filter { stream ->
            val matchesQuery = query.isBlank() ||
                stream.name.contains(query, ignoreCase = true) ||
                stream.url.contains(query, ignoreCase = true) ||
                stream.notes.contains(query, ignoreCase = true) ||
                stream.streamCode.contains(query, ignoreCase = true) ||
                stream.streamerName.contains(query, ignoreCase = true)
            val matchesFilter = when (filter) {
                StreamFilter.ALL -> true
                StreamFilter.ONLINE -> stream.statusEnum == StreamStatus.ONLINE
                StreamFilter.FAVORITE -> stream.isFavorite
                StreamFilter.HLS -> stream.protocolEnum == StreamProtocol.HLS
                StreamFilter.FLV -> stream.protocolEnum == StreamProtocol.FLV
                StreamFilter.RTMP -> stream.protocolEnum == StreamProtocol.RTMP
                StreamFilter.RTMPS -> stream.protocolEnum == StreamProtocol.RTMPS
            }
            matchesQuery && matchesFilter
        }.let { list ->
            when (sort) {
                SortOrder.RECENT_ADDED -> list.sortedByDescending { it.createdAt }
                SortOrder.RECENT_PLAYED -> list.sortedByDescending { it.lastPlayedAt ?: 0L }
                SortOrder.NAME -> list.sortedBy { it.name.lowercase() }
                SortOrder.STATUS -> list.sortedWith(
                    compareBy<StreamEntity> {
                        when (it.statusEnum) {
                            StreamStatus.ONLINE -> 0
                            StreamStatus.CHECKING -> 1
                            StreamStatus.UNKNOWN -> 2
                            StreamStatus.OFFLINE -> 3
                        }
                    }.thenBy { it.latencyMs ?: Long.MAX_VALUE }
                )
            }
        }

        StreamsDashboardState(
            allStreams = all,
            filteredStreams = filtered,
            favoriteStreams = all.filter { it.isFavorite },
            searchQuery = query,
            selectedFilter = filter,
            sortOrder = sort,
            isBatchChecking = criteria.isBatchChecking,
            settings = appSettings,
            coverCacheSizeText = cacheText,
            recordingStorageSizeText = recordingStorageSizeText.value,
            recordingFileCount = allRecordings.size,
            totalCount = all.size,
            onlineCount = all.count { it.statusEnum == StreamStatus.ONLINE },
            offlineCount = all.count { it.statusEnum == StreamStatus.OFFLINE },
            favoriteCount = all.count { it.isFavorite }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StreamsDashboardState()
    )

    init {
        refreshCacheSize()
        refreshRecordingStorageSize()
    }

    fun observeStream(streamId: Long) = streamRepository.observeStream(streamId)
    fun observeRecording(recordingId: Long) = recordingRepository.observeById(recordingId)

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
    }

    fun onFilterSelected(filter: StreamFilter) {
        selectedFilter.value = filter
    }

    fun onSortOrderSelected(order: SortOrder) {
        sortOrder.value = order
    }

    fun addStream(name: String, url: String, notes: String, userAgent: String) {
        viewModelScope.launch {
            val result = streamRepository.addStream(name, url, notes, userAgent)
            val msg = if (result.mergedExisting) {
                appContext.getString(R.string.msg_stream_merged_duplicate)
            } else {
                appContext.getString(R.string.msg_stream_saved)
            }
            _events.emit(UiEvent.ShowMessage(msg))
            if (settings.value.autoProbeOnAdd) {
                streamRepository.getStreamById(result.streamId)?.let { probeSingleStream(it) }
            }
        }
    }

    fun updateStream(
        stream: StreamEntity,
        name: String,
        url: String,
        notes: String,
        userAgent: String
    ) {
        viewModelScope.launch {
            val urlChanged = stream.url != url.trim()
            val result = streamRepository.updateStream(stream, name, url, notes, userAgent)
            if (result.duplicateConflict) {
                _events.emit(UiEvent.ShowMessage(appContext.getString(R.string.msg_stream_duplicate_edit)))
                return@launch
            }
            _events.emit(UiEvent.ShowMessage(appContext.getString(R.string.msg_stream_saved)))
            if (urlChanged && settings.value.autoProbeOnAdd) {
                streamRepository.getStreamById(stream.id)?.let { probeSingleStream(it) }
            }
        }
    }

    fun toggleFavorite(stream: StreamEntity) {
        viewModelScope.launch {
            streamRepository.setFavorite(stream.id, !stream.isFavorite)
        }
    }

    fun deleteStream(stream: StreamEntity) {
        viewModelScope.launch {
            if (activeRecordings.value.containsKey(stream.id)) {
                StreamRecordService.stopRecording(appContext, stream.id)
            }
            streamRepository.deleteStream(stream, deleteCover = false)
            _events.emit(
                UiEvent.ShowMessage(
                    message = appContext.getString(R.string.msg_stream_deleted, stream.name),
                    undoStream = stream
                )
            )
            refreshCacheSize()
        }
    }

    fun undoDelete(stream: StreamEntity) {
        viewModelScope.launch {
            streamRepository.restoreStream(stream)
            refreshCacheSize()
        }
    }

    fun markPlayed(streamId: Long) {
        viewModelScope.launch {
            streamRepository.markPlayed(streamId)
        }
    }

    fun toggleBackgroundRecording(stream: StreamEntity) {
        if (activeRecordings.value.containsKey(stream.id)) {
            StreamRecordService.stopRecording(appContext, stream.id)
            emitMessage(appContext.getString(R.string.msg_record_stopped))
            viewModelScope.launch { refreshRecordingStorageSize() }
            return
        }
        try {
            StreamRecordService.startRecording(appContext, stream)
            val proto = stream.protocolEnum
            val msg = if (proto == StreamProtocol.RTMP || proto == StreamProtocol.RTMPS) {
                appContext.getString(R.string.msg_record_rtmp_started)
            } else {
                appContext.getString(R.string.msg_record_started)
            }
            emitMessage(msg)
        } catch (_: Exception) {
            emitMessage("无法启动后台录制服务，请稍后重试")
        }
    }

    fun stopBackgroundRecording(streamId: Long) {
        StreamRecordService.stopRecording(appContext, streamId)
        emitMessage(appContext.getString(R.string.msg_record_stopped))
        refreshRecordingStorageSize()
    }

    fun stopAllRecordings() {
        StreamRecordService.stopAll(appContext)
        emitMessage(appContext.getString(R.string.msg_record_stopped))
        refreshRecordingStorageSize()
    }

    fun deleteRecording(recording: RecordingEntity) {
        viewModelScope.launch {
            recordingRepository.deleteRecording(recording)
            refreshRecordingStorageSize()
            _events.emit(UiEvent.ShowMessage(appContext.getString(R.string.msg_record_deleted)))
        }
    }

    fun clearFailedRecordings() {
        viewModelScope.launch {
            val count = recordingRepository.clearFailedOrEmpty()
            refreshRecordingStorageSize()
            _events.emit(
                UiEvent.ShowMessage(
                    if (count > 0) appContext.getString(R.string.msg_cleared_failed_recordings, count)
                    else appContext.getString(R.string.msg_no_failed_recordings)
                )
            )
        }
    }

    fun retryRecordingFromHistory(recording: RecordingEntity) {
        if (activeRecordings.value.containsKey(recording.streamId)) {
            emitMessage("该直播间正在录制中")
            return
        }
        val targetStream = StreamEntity(
            id = recording.streamId,
            name = recording.streamName,
            url = recording.streamUrl,
            protocol = recording.protocol,
            userAgent = recording.userAgent
        )
        try {
            StreamRecordService.startRecording(appContext, targetStream)
            val proto = targetStream.protocolEnum
            val msg = if (proto == StreamProtocol.RTMP || proto == StreamProtocol.RTMPS) {
                appContext.getString(R.string.msg_record_rtmp_started)
            } else {
                appContext.getString(R.string.msg_record_started)
            }
            emitMessage(msg)
        } catch (_: Exception) {
            emitMessage("无法启动后台录制服务，请稍后重试")
        }
    }

    fun exportRecording(recording: RecordingEntity) {
        viewModelScope.launch {
            val ok = recordingRepository.exportToDownloads(recording)
            _events.emit(
                UiEvent.ShowMessage(
                    if (ok) appContext.getString(R.string.msg_record_exported)
                    else appContext.getString(R.string.msg_record_export_failed)
                )
            )
        }
    }

    fun shareRecording(recording: RecordingEntity) {
        val ok = recordingRepository.shareRecording(recording)
        if (!ok) {
            emitMessage("无法分享该文件，可能已被移除")
        }
    }

    fun updateStreamLiveStatus(streamId: Long, status: StreamStatus, detail: String) {
        viewModelScope.launch {
            streamRepository.updateLiveStatus(streamId, status, detail)
        }
    }

    fun applyPlayerMetadata(streamId: Long, metadata: StreamMetadataInfo) {
        viewModelScope.launch {
            streamRepository.applyExtractedMetadata(streamId, metadata)
        }
    }

    fun refreshStaleStreamsOnResume() {
        if (isBatchChecking.value || !settings.value.autoProbeOnAdd) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val stale = streamRepository.getAllOnce().filter { stream ->
                val lastChecked = stream.lastCheckedAt ?: 0L
                val isStale = now - lastChecked > 300_000L
                isStale && (stream.statusEnum == StreamStatus.ONLINE || stream.statusEnum == StreamStatus.UNKNOWN)
            }
            if (stale.isEmpty()) return@launch
            val semaphore = Semaphore(2)
            val timeout = settings.value.probeTimeoutSeconds
            coroutineScope {
                stale.map { stream ->
                    async {
                        semaphore.withPermit {
                            val result = probeService.probe(
                                url = stream.url,
                                protocolHint = stream.protocolEnum,
                                userAgent = stream.userAgent,
                                timeoutSeconds = timeout
                            )
                            streamRepository.saveProbeResult(stream.id, result)
                        }
                    }
                }.awaitAll()
            }
        }
    }

    fun probeSingleStream(stream: StreamEntity) {
        viewModelScope.launch {
            streamRepository.markChecking(stream.id)
            val result = probeService.probe(
                url = stream.url,
                protocolHint = stream.protocolEnum,
                userAgent = stream.userAgent,
                timeoutSeconds = settings.value.probeTimeoutSeconds
            )
            streamRepository.saveProbeResult(stream.id, result)
        }
    }

    fun probeAllStreams() {
        if (isBatchChecking.value) return
        viewModelScope.launch {
            val list = streamRepository.getAllOnce()
            if (list.isEmpty()) return@launch
            isBatchChecking.value = true
            try {
                val semaphore = Semaphore(3)
                val timeout = settings.value.probeTimeoutSeconds
                var onlineCount = 0
                var offlineCount = 0
                coroutineScope {
                    list.map { stream ->
                        async {
                            semaphore.withPermit {
                                streamRepository.markChecking(stream.id)
                                val result = probeService.probe(
                                    url = stream.url,
                                    protocolHint = stream.protocolEnum,
                                    userAgent = stream.userAgent,
                                    timeoutSeconds = timeout
                                )
                                streamRepository.saveProbeResult(stream.id, result)
                                result.status
                            }
                        }
                    }.awaitAll().forEach { status ->
                        if (status == StreamStatus.ONLINE) onlineCount++ else offlineCount++
                    }
                }
                _events.emit(
                    UiEvent.ShowMessage(
                        appContext.getString(R.string.msg_check_complete, onlineCount, offlineCount)
                    )
                )
            } finally {
                isBatchChecking.value = false
            }
        }
    }

    fun saveCustomCover(streamId: Long, uri: Uri) {
        viewModelScope.launch {
            val path = streamRepository.saveCustomCover(streamId, uri)
            if (path != null) {
                _events.emit(UiEvent.ShowMessage(appContext.getString(R.string.msg_cover_saved)))
                refreshCacheSize()
            } else {
                _events.emit(UiEvent.ShowMessage(appContext.getString(R.string.msg_cover_capture_failed)))
            }
        }
    }

    fun saveScreenshotCover(streamId: Long, bitmap: Bitmap) {
        viewModelScope.launch {
            val path = streamRepository.saveScreenshotCover(streamId, bitmap)
            bitmap.recycle()
            if (path != null) {
                _events.emit(UiEvent.ShowMessage(appContext.getString(R.string.player_cover_captured)))
                refreshCacheSize()
            } else {
                _events.emit(UiEvent.ShowMessage(appContext.getString(R.string.msg_cover_capture_failed)))
            }
        }
    }

    fun resetCover(streamId: Long) {
        viewModelScope.launch {
            streamRepository.resetCover(streamId)
            refreshCacheSize()
        }
    }

    fun importM3uFromUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val text = appContext.contentResolver.openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    .orEmpty()
                val entries = StreamUrlUtils.parseM3uPlaylist(text)
                if (entries.isEmpty()) {
                    _events.emit(UiEvent.ShowMessage(appContext.getString(R.string.msg_import_empty)))
                } else {
                    val count = streamRepository.importM3uEntries(entries)
                    _events.emit(
                        UiEvent.ShowMessage(appContext.getString(R.string.msg_import_result, count))
                    )
                }
            } catch (_: Exception) {
                _events.emit(UiEvent.ShowMessage(appContext.getString(R.string.msg_import_empty)))
            }
        }
    }

    fun handleIncomingText(rawText: String?) {
        val url = StreamUrlUtils.extractFirstStreamUrl(rawText) ?: return
        val name = StreamUrlUtils.suggestNameFromUrl(url)
        viewModelScope.launch {
            _events.emit(UiEvent.OpenAddDialogWithUrl(url = url, suggestedName = name))
            _events.emit(UiEvent.ShowMessage(appContext.getString(R.string.msg_share_received)))
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
    }

    fun setDefaultPlayerMode(mode: DefaultPlayerMode) {
        viewModelScope.launch { preferencesRepository.setDefaultPlayerMode(mode) }
    }

    fun setGridLayoutMode(mode: GridLayoutMode) {
        viewModelScope.launch { preferencesRepository.setGridLayoutMode(mode) }
    }

    fun resumePendingRecordings() {
        viewModelScope.launch {
            val pending = recordingRepository.getPendingAutoResume()
            if (pending.isNotEmpty()) {
                try {
                    StreamRecordService.resumePending(appContext)
                    _events.emit(UiEvent.ShowMessage("已恢复 ${pending.size} 个未完成的后台录制"))
                } catch (_: Exception) {
                    Unit
                }
            }
        }
    }

    fun setAutoProbeOnAdd(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoProbeOnAdd(enabled) }
    }

    fun setProbeTimeoutSeconds(seconds: Int) {
        viewModelScope.launch { preferencesRepository.setProbeTimeoutSeconds(seconds) }
    }

    fun setAutoEnterPip(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoEnterPip(enabled) }
    }

    fun setDefaultPlaybackSpeed(speed: Float) {
        viewModelScope.launch { preferencesRepository.setDefaultPlaybackSpeed(speed) }
    }

    fun setPreferredRtmpFormat(format: String) {
        viewModelScope.launch { preferencesRepository.setPreferredRtmpFormat(format) }
    }

    fun exportStreamsBackupToUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val streams = streamRepository.getAllOnce()
                val json = StreamBackupManager.encodeStreamsToJson(streams)
                appContext.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(json)
                } ?: error("无法打开目标文件")
                _events.emit(
                    UiEvent.ShowMessage(
                        appContext.getString(R.string.msg_backup_export_ok, streams.size)
                    )
                )
            } catch (_: Exception) {
                _events.emit(UiEvent.ShowMessage(appContext.getString(R.string.msg_backup_export_failed)))
            }
        }
    }

    fun importStreamsBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val raw = appContext.contentResolver.openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    .orEmpty()
                val decoded = StreamBackupManager.decodeStreamsFromJson(raw)
                if (decoded.isEmpty()) {
                    _events.emit(UiEvent.ShowMessage(appContext.getString(R.string.msg_backup_import_empty)))
                } else {
                    val added = streamRepository.importBackupStreams(decoded)
                    _events.emit(
                        UiEvent.ShowMessage(
                            appContext.getString(R.string.msg_backup_import_ok, added, decoded.size - added)
                        )
                    )
                }
            } catch (_: Exception) {
                _events.emit(UiEvent.ShowMessage(appContext.getString(R.string.msg_backup_import_empty)))
            }
        }
    }

    fun clearAllCovers() {
        viewModelScope.launch {
            streamRepository.clearAllCovers()
            refreshCacheSize()
            _events.emit(UiEvent.ShowMessage(appContext.getString(R.string.settings_covers_cleared)))
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            coverCacheSizeText.update { streamRepository.getCoverCacheSizeFormatted() }
        }
    }

    fun refreshRecordingStorageSize() {
        viewModelScope.launch {
            recordingStorageSizeText.update { recordingRepository.getTotalStorageFormatted() }
        }
    }

    fun emitMessage(message: String) {
        viewModelScope.launch { _events.emit(UiEvent.ShowMessage(message)) }
    }

    class Factory(
        private val streamRepository: StreamRepository,
        private val recordingRepository: RecordingRepository,
        private val preferencesRepository: PreferencesRepository,
        private val probeService: StreamProbeService,
        private val appContext: Context
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(
                streamRepository = streamRepository,
                recordingRepository = recordingRepository,
                preferencesRepository = preferencesRepository,
                probeService = probeService,
                appContext = appContext
            ) as T
        }
    }
}
