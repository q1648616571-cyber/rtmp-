package com.example

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.DefaultPlayerMode
import com.example.data.StreamUrlUtils
import com.example.data.local.StreamEntity
import com.example.ui.components.AddEditStreamDialog
import com.example.ui.components.DeleteConfirmDialog
import com.example.ui.components.RecordingStatusFloatingWindow
import com.example.ui.components.StreamMoreSheet
import com.example.ui.screens.FavoritesScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.RecordingsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StreamsScreen
import com.example.ui.state.MainViewModel
import com.example.ui.state.UiEvent
import com.example.ui.theme.LiveCoral
import com.example.ui.theme.LiveStreamCatcherTheme
import com.example.util.ExternalPlayerLauncher
import kotlinx.coroutines.flow.MutableStateFlow

private const val ROUTE_STREAMS = "streams"
private const val ROUTE_FAVORITES = "favorites"
private const val ROUTE_RECORDINGS = "recordings"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_PLAYER = "player/{streamId}"
private const val ROUTE_PLAYER_LOCAL = "player_local/{recordingId}"

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {

    private var mainViewModel: MainViewModel? = null
    private val pipModeState = MutableStateFlow(false)
    private val openRecordingsTabTrigger = MutableStateFlow(false)

    @Volatile
    var isPlayerActive: Boolean = false

    @Volatile
    var isPlayerPlaying: Boolean = false

    @Volatile
    var autoEnterPipEnabled: Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as LiveStreamApp
        val factory = MainViewModel.Factory(
            streamRepository = app.container.streamRepository,
            recordingRepository = app.container.recordingRepository,
            preferencesRepository = app.container.preferencesRepository,
            probeService = app.container.streamProbeService,
            appContext = applicationContext
        )

        setContent {
            val vm: MainViewModel = viewModel(factory = factory)
            mainViewModel = vm
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            val isInPipMode by pipModeState.collectAsStateWithLifecycle()

            LaunchedEffect(uiState.settings.autoEnterPip) {
                autoEnterPipEnabled = uiState.settings.autoEnterPip
            }

            val shouldOpenRecordings by openRecordingsTabTrigger.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) {
                extractIntentText(intent)?.let { vm.handleIncomingText(it) }
                if (intent?.getBooleanExtra(EXTRA_AUTO_RESUME_RECORDINGS, false) == true) {
                    vm.resumePendingRecordings()
                }
                if (intent?.getBooleanExtra(EXTRA_OPEN_RECORDINGS, false) == true) {
                    openRecordingsTabTrigger.value = true
                }
            }

            LiveStreamCatcherTheme(themeMode = uiState.settings.themeMode) {
                LiveStreamCatcherRoot(
                    viewModel = vm,
                    isInPipMode = isInPipMode,
                    shouldOpenRecordings = shouldOpenRecordings,
                    onOpenRecordingsConsumed = { openRecordingsTabTrigger.value = false },
                    onRequestEnterPip = { enterPipWindow() },
                    onPlayerActiveChange = { isPlayerActive = it },
                    onPlayerPlayingChange = { isPlayerPlaying = it }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        mainViewModel?.refreshStaleStreamsOnResume()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIntentText(intent)?.let { mainViewModel?.handleIncomingText(it) }
        if (intent.getBooleanExtra(EXTRA_AUTO_RESUME_RECORDINGS, false)) {
            mainViewModel?.resumePendingRecordings()
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_RECORDINGS, false)) {
            openRecordingsTabTrigger.value = true
        }
    }

    companion object {
        const val EXTRA_AUTO_RESUME_RECORDINGS = "extra_auto_resume_recordings"
        const val EXTRA_OPEN_RECORDINGS = "extra_open_recordings"
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isPlayerActive && isPlayerPlaying && autoEnterPipEnabled) {
            enterPipWindow()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipModeState.value = isInPictureInPictureMode
    }

    fun enterPipWindow(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            return try {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            } catch (_: Exception) {
                false
            }
        }
        return false
    }

    private fun extractIntentText(intent: Intent?): String? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
    }
}

@Composable
private fun LiveStreamCatcherRoot(
    viewModel: MainViewModel,
    isInPipMode: Boolean,
    shouldOpenRecordings: Boolean,
    onOpenRecordingsConsumed: () -> Unit,
    onRequestEnterPip: () -> Boolean,
    onPlayerActiveChange: (Boolean) -> Unit,
    onPlayerPlayingChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val activeRecordings by viewModel.activeRecordings.collectAsStateWithLifecycle()
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_STREAMS
    val isPlayerRoute = currentRoute.startsWith("player/") || currentRoute.startsWith("player_local/")

    LaunchedEffect(isPlayerRoute) {
        onPlayerActiveChange(isPlayerRoute)
        if (!isPlayerRoute) onPlayerPlayingChange(false)
    }

    // Dialog / sheet state
    var showAddEditDialog by remember { mutableStateOf(false) }
    var editingStream by remember { mutableStateOf<StreamEntity?>(null) }
    var prefilledUrl by remember { mutableStateOf("") }
    var prefilledName by remember { mutableStateOf("") }
    var moreSheetStream by remember { mutableStateOf<StreamEntity?>(null) }
    var deleteDialogStream by remember { mutableStateOf<StreamEntity?>(null) }
    var pendingCoverStreamId by remember { mutableLongStateOf(-1L) }
    var pendingRecordStream by remember { mutableStateOf<StreamEntity?>(null) }

    // Runtime notification permission flow (Android 13+) for background recording notifications
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        pendingRecordStream?.let { target ->
            viewModel.toggleBackgroundRecording(target)
        }
        pendingRecordStream = null
    }

    val requestRecordToggle: (StreamEntity) -> Unit = { stream ->
        if (activeRecordings.containsKey(stream.id)) {
            viewModel.toggleBackgroundRecording(stream)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingRecordStream = stream
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.toggleBackgroundRecording(stream)
        }
    }

    // Zero-permission Photo Picker for custom cover images
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val targetId = pendingCoverStreamId
        pendingCoverStreamId = -1L
        if (uri != null && targetId > 0L) {
            viewModel.saveCustomCover(targetId, uri)
        }
    }

    // Zero-permission Storage Access Framework picker for M3U/M3U8 playlist import
    val m3uPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importM3uFromUri(uri)
        }
    }

    // Zero-permission SAF launchers for JSON stream list backup & restore
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportStreamsBackupToUri(uri)
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importStreamsBackupFromUri(uri)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> {
                    val result = snackbarHostState.showSnackbar(
                        message = event.message,
                        actionLabel = if (event.undoStream != null) {
                            context.getString(R.string.action_undo)
                        } else null,
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed && event.undoStream != null) {
                        viewModel.undoDelete(event.undoStream)
                    }
                }
                is UiEvent.OpenAddDialogWithUrl -> {
                    editingStream = null
                    prefilledUrl = event.url
                    prefilledName = event.suggestedName
                    showAddEditDialog = true
                }
            }
        }
    }

    val destinations = remember {
        listOf(
            NavDestination(
                route = ROUTE_STREAMS,
                labelRes = R.string.nav_streams,
                selectedIcon = Icons.Filled.LiveTv,
                unselectedIcon = Icons.Outlined.LiveTv,
                testTag = "nav_streams"
            ),
            NavDestination(
                route = ROUTE_FAVORITES,
                labelRes = R.string.nav_favorites,
                selectedIcon = Icons.Filled.Star,
                unselectedIcon = Icons.Outlined.StarOutline,
                testTag = "nav_favorites"
            ),
            NavDestination(
                route = ROUTE_RECORDINGS,
                labelRes = R.string.nav_recordings,
                selectedIcon = Icons.Filled.VideoLibrary,
                unselectedIcon = Icons.Outlined.VideoLibrary,
                testTag = "nav_recordings"
            ),
            NavDestination(
                route = ROUTE_SETTINGS,
                labelRes = R.string.nav_settings,
                selectedIcon = Icons.Filled.Settings,
                unselectedIcon = Icons.Outlined.Settings,
                testTag = "nav_settings"
            )
        )
    }

    val openInternalPlayer: (StreamEntity) -> Unit = { stream ->
        viewModel.markPlayed(stream.id)
        navController.navigate("player/${stream.id}")
    }

    val openExternalPlayer: (StreamEntity) -> Unit = { stream ->
        viewModel.markPlayed(stream.id)
        val ok = ExternalPlayerLauncher.launchExternalPlayer(context, stream)
        if (!ok) {
            viewModel.emitMessage(context.getString(R.string.msg_no_external_player))
        }
    }

    val handlePrimaryPlay: (StreamEntity) -> Unit = { stream ->
        if (uiState.settings.defaultPlayerMode == DefaultPlayerMode.EXTERNAL) {
            openExternalPlayer(stream)
        } else {
            openInternalPlayer(stream)
        }
    }

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(ROUTE_STREAMS) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(shouldOpenRecordings) {
        if (shouldOpenRecordings) {
            navigateToTab(ROUTE_RECORDINGS)
            onOpenRecordingsConsumed()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp && !isPlayerRoute && !isInPipMode

        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail) {
                NavigationRail(
                    modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    destinations.forEach { dest ->
                        val selected = currentRoute == dest.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateToTab(dest.route) },
                            icon = {
                                NavIconWithBadge(
                                    dest = dest,
                                    selected = selected,
                                    activeRecCount = activeRecordings.size
                                )
                            },
                            label = { Text(stringResource(dest.labelRes), maxLines = 1) },
                            modifier = Modifier.testTag(dest.testTag)
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = if (isPlayerRoute || isInPipMode) {
                    WindowInsets(0, 0, 0, 0)
                } else {
                    WindowInsets.safeDrawing
                },
                snackbarHost = {
                    if (!isInPipMode) SnackbarHost(hostState = snackbarHostState)
                },
                floatingActionButton = {
                    if (!isPlayerRoute && !isInPipMode &&
                        (currentRoute == ROUTE_STREAMS || currentRoute == ROUTE_FAVORITES)
                    ) {
                        FloatingActionButton(
                            onClick = {
                                editingStream = null
                                prefilledUrl = ""
                                prefilledName = ""
                                showAddEditDialog = true
                            },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.testTag("add_stream_fab")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = stringResource(R.string.action_add_stream)
                            )
                        }
                    }
                },
                bottomBar = {
                    if (!isPlayerRoute && !isInPipMode) {
                        Column {
                            if (currentRoute != ROUTE_RECORDINGS && activeRecordings.isNotEmpty()) {
                                RecordingStatusFloatingWindow(
                                    activeRecordings = activeRecordings,
                                    onStopStream = viewModel::stopBackgroundRecording,
                                    onStopAll = viewModel::stopAllRecordings,
                                    onOpenRecordings = { navigateToTab(ROUTE_RECORDINGS) }
                                )
                            }
                            if (!useRail) {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    windowInsets = WindowInsets.navigationBars
                                ) {
                                    destinations.forEach { dest ->
                                        val selected = currentRoute == dest.route
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { navigateToTab(dest.route) },
                                            icon = {
                                                NavIconWithBadge(
                                                    dest = dest,
                                                    selected = selected,
                                                    activeRecCount = activeRecordings.size
                                                )
                                            },
                                            label = { Text(stringResource(dest.labelRes), maxLines = 1) },
                                            modifier = Modifier.testTag(dest.testTag)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = ROUTE_STREAMS,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    composable(ROUTE_STREAMS) {
                        StreamsScreen(
                            uiState = uiState,
                            activeRecordings = activeRecordings,
                            onOpenRecordingsTab = { navigateToTab(ROUTE_RECORDINGS) },
                            onSearchQueryChange = viewModel::onSearchQueryChanged,
                            onFilterSelect = viewModel::onFilterSelected,
                            onSortSelect = viewModel::onSortOrderSelected,
                            onLayoutModeSelect = viewModel::setGridLayoutMode,
                            onCheckAllClick = viewModel::probeAllStreams,
                            onPasteClick = {
                                val text = ExternalPlayerLauncher.readClipboardText(context)
                                val url = StreamUrlUtils.extractFirstStreamUrl(text)
                                if (url != null) {
                                    editingStream = null
                                    prefilledUrl = url
                                    prefilledName = StreamUrlUtils.suggestNameFromUrl(url)
                                    showAddEditDialog = true
                                } else {
                                    viewModel.emitMessage(
                                        context.getString(R.string.msg_clipboard_empty)
                                    )
                                }
                            },
                            onImportM3uClick = {
                                m3uPickerLauncher.launch(
                                    arrayOf(
                                        "audio/x-mpegurl",
                                        "application/x-mpegurl",
                                        "application/vnd.apple.mpegurl",
                                        "text/plain",
                                        "*/*"
                                    )
                                )
                            },
                            onAddClick = {
                                editingStream = null
                                prefilledUrl = ""
                                prefilledName = ""
                                showAddEditDialog = true
                            },
                            onStreamPlayClick = handlePrimaryPlay,
                            onStreamExternalClick = openExternalPlayer,
                            onStreamRecordClick = requestRecordToggle,
                            onStreamFavoriteClick = viewModel::toggleFavorite,
                            onStreamCheckClick = viewModel::probeSingleStream,
                            onStreamMoreClick = { moreSheetStream = it }
                        )
                    }

                    composable(ROUTE_FAVORITES) {
                        FavoritesScreen(
                            favoriteStreams = uiState.favoriteStreams,
                            layoutMode = uiState.settings.gridLayoutMode,
                            activeRecordings = activeRecordings,
                            onStreamPlayClick = handlePrimaryPlay,
                            onStreamExternalClick = openExternalPlayer,
                            onStreamRecordClick = requestRecordToggle,
                            onStreamFavoriteClick = viewModel::toggleFavorite,
                            onStreamCheckClick = viewModel::probeSingleStream,
                            onStreamMoreClick = { moreSheetStream = it }
                        )
                    }

                    composable(ROUTE_RECORDINGS) {
                        LaunchedEffect(Unit) {
                            viewModel.refreshRecordingStorageSize()
                        }
                        RecordingsScreen(
                            activeRecordings = activeRecordings,
                            recordings = recordings,
                            storageSizeText = uiState.recordingStorageSizeText,
                            onStopStreamRecording = viewModel::stopBackgroundRecording,
                            onStopAllClick = viewModel::stopAllRecordings,
                            onRetryRecording = viewModel::retryRecordingFromHistory,
                            onClearFailedClick = viewModel::clearFailedRecordings,
                            onPlayRecording = { rec ->
                                navController.navigate("player_local/${rec.id}")
                            },
                            onExportRecording = viewModel::exportRecording,
                            onShareRecording = viewModel::shareRecording,
                            onDeleteRecording = viewModel::deleteRecording
                        )
                    }

                    composable(ROUTE_SETTINGS) {
                        LaunchedEffect(Unit) {
                            viewModel.refreshRecordingStorageSize()
                        }
                        SettingsScreen(
                            settings = uiState.settings,
                            coverCacheSizeText = uiState.coverCacheSizeText,
                            recordingStorageSizeText = uiState.recordingStorageSizeText,
                            recordingFileCount = uiState.recordingFileCount,
                            onDefaultPlayerModeChange = viewModel::setDefaultPlayerMode,
                            onLayoutModeChange = viewModel::setGridLayoutMode,
                            onOpenAppInfoClick = {
                                val appInfoIntent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                context.startActivity(appInfoIntent)
                            },
                            onAutoPipChange = viewModel::setAutoEnterPip,
                            onAutoProbeChange = viewModel::setAutoProbeOnAdd,
                            onProbeTimeoutChange = viewModel::setProbeTimeoutSeconds,
                            onPreferredRtmpFormatChange = viewModel::setPreferredRtmpFormat,
                            onExportBackupClick = {
                                exportBackupLauncher.launch("livestream_catcher_backup.json")
                            },
                            onImportBackupClick = {
                                importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            onThemeModeChange = viewModel::setThemeMode,
                            onClearCoversClick = viewModel::clearAllCovers
                        )
                    }

                    composable(
                        route = ROUTE_PLAYER,
                        arguments = listOf(navArgument("streamId") { type = NavType.LongType })
                    ) { entry ->
                        val streamId = entry.arguments?.getLong("streamId") ?: -1L
                        val streamFlow = remember(streamId) { viewModel.observeStream(streamId) }
                        val stream by streamFlow.collectAsStateWithLifecycle(initialValue = null)
                        stream?.let { current ->
                            PlayerScreen(
                                stream = current,
                                isLocalRecording = false,
                                isInPipMode = isInPipMode,
                                initialSpeed = uiState.settings.defaultPlaybackSpeed,
                                activeRecording = activeRecordings[current.id],
                                onPlayingStateChanged = onPlayerPlayingChange,
                                onSpeedChanged = viewModel::setDefaultPlaybackSpeed,
                                onEnterPipClick = {
                                    if (!onRequestEnterPip()) {
                                        viewModel.emitMessage(
                                            context.getString(R.string.msg_pip_unsupported)
                                        )
                                    }
                                },
                                onRecordToggleClick = { requestRecordToggle(current) },
                                onSleepTimerMessage = viewModel::emitMessage,
                                onBack = { navController.popBackStack() },
                                onFavoriteToggle = { viewModel.toggleFavorite(current) },
                                onCaptureCover = { bitmap ->
                                    viewModel.saveScreenshotCover(current.id, bitmap)
                                },
                                onCaptureFailed = {
                                    viewModel.emitMessage(
                                        context.getString(R.string.msg_cover_capture_failed)
                                    )
                                },
                                onPickCustomCover = {
                                    pendingCoverStreamId = current.id
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                },
                                onExternalPlayer = { openExternalPlayer(current) },
                                onCopyUrl = {
                                    ExternalPlayerLauncher.copyToClipboard(
                                        context,
                                        current.name,
                                        current.url
                                    )
                                    viewModel.emitMessage(
                                        context.getString(R.string.msg_url_copied)
                                    )
                                },
                                onStreamStatusChanged = { status, detail ->
                                    viewModel.updateStreamLiveStatus(current.id, status, detail)
                                },
                                onMetadataExtracted = { meta ->
                                    viewModel.applyPlayerMetadata(current.id, meta)
                                }
                            )
                        }
                    }

                    composable(
                        route = ROUTE_PLAYER_LOCAL,
                        arguments = listOf(navArgument("recordingId") { type = NavType.LongType })
                    ) { entry ->
                        val recordingId = entry.arguments?.getLong("recordingId") ?: -1L
                        val recFlow = remember(recordingId) { viewModel.observeRecording(recordingId) }
                        val rec by recFlow.collectAsStateWithLifecycle(initialValue = null)
                        rec?.let { current ->
                            val pseudoStream = remember(current.id, current.filePath) {
                                StreamEntity(
                                    id = current.id,
                                    name = current.streamName,
                                    url = current.filePath,
                                    protocol = current.protocol
                                )
                            }
                            PlayerScreen(
                                stream = pseudoStream,
                                isLocalRecording = true,
                                isInPipMode = isInPipMode,
                                initialSpeed = uiState.settings.defaultPlaybackSpeed,
                                onPlayingStateChanged = onPlayerPlayingChange,
                                onSpeedChanged = viewModel::setDefaultPlaybackSpeed,
                                onEnterPipClick = {
                                    if (!onRequestEnterPip()) {
                                        viewModel.emitMessage(
                                            context.getString(R.string.msg_pip_unsupported)
                                        )
                                    }
                                },
                                onSleepTimerMessage = viewModel::emitMessage,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddEditDialog) {
        AddEditStreamDialog(
            initialStream = editingStream,
            prefilledUrl = prefilledUrl,
            prefilledName = prefilledName,
            onPasteClipboard = {
                val raw = ExternalPlayerLauncher.readClipboardText(context)
                if (StreamUrlUtils.extractFirstStreamUrl(raw) == null) {
                    viewModel.emitMessage(context.getString(R.string.msg_clipboard_empty))
                }
                raw
            },
            onDismiss = {
                showAddEditDialog = false
                editingStream = null
            },
            onConfirm = { name, url, notes, userAgent ->
                val target = editingStream
                if (target == null) {
                    viewModel.addStream(name, url, notes, userAgent)
                } else {
                    viewModel.updateStream(target, name, url, notes, userAgent)
                }
                showAddEditDialog = false
                editingStream = null
            }
        )
    }

    moreSheetStream?.let { stream ->
        StreamMoreSheet(
            stream = stream,
            isRecording = activeRecordings.containsKey(stream.id),
            onDismiss = { moreSheetStream = null },
            onRecordToggle = { requestRecordToggle(stream) },
            onRenameEdit = {
                editingStream = stream
                prefilledUrl = ""
                prefilledName = ""
                showAddEditDialog = true
            },
            onCustomCover = {
                pendingCoverStreamId = stream.id
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onResetCover = { viewModel.resetCover(stream.id) },
            onExternalPlayer = { openExternalPlayer(stream) },
            onCopyUrl = {
                ExternalPlayerLauncher.copyToClipboard(context, stream.name, stream.url)
                viewModel.emitMessage(context.getString(R.string.msg_url_copied))
            },
            onShareUrl = { ExternalPlayerLauncher.shareStream(context, stream) },
            onCheckStatus = { viewModel.probeSingleStream(stream) },
            onDelete = { deleteDialogStream = stream }
        )
    }

    deleteDialogStream?.let { stream ->
        DeleteConfirmDialog(
            stream = stream,
            onDismiss = { deleteDialogStream = null },
            onConfirm = {
                viewModel.deleteStream(stream)
                deleteDialogStream = null
            }
        )
    }
}

@Composable
private fun NavIconWithBadge(
    dest: NavDestination,
    selected: Boolean,
    activeRecCount: Int
) {
    if (dest.route == ROUTE_RECORDINGS && activeRecCount > 0) {
        BadgedBox(
            badge = {
                Badge(containerColor = LiveCoral) {
                    Text(activeRecCount.toString())
                }
            }
        ) {
            Icon(
                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                contentDescription = stringResource(dest.labelRes)
            )
        }
    } else {
        Icon(
            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
            contentDescription = stringResource(dest.labelRes)
        )
    }
}
