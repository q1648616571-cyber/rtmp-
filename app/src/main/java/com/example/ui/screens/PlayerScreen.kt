package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioManager
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.datasource.rtmp.RtmpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.example.R
import com.example.data.StreamMetadataInfo
import com.example.data.StreamProtocol
import com.example.data.StreamStatus
import com.example.data.local.StreamEntity
import com.example.data.recording.ActiveRecordingProgress
import com.example.ui.components.ProtocolBadge
import com.example.ui.theme.LiveCoral
import com.example.ui.theme.LiveCoralContainer
import com.example.ui.theme.SignalTeal
import com.example.ui.theme.StarGold
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

private val SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
private val SLEEP_TIMER_OPTIONS = listOf(0, 15, 30, 60, 90)

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    stream: StreamEntity,
    isLocalRecording: Boolean = false,
    isInPipMode: Boolean = false,
    initialSpeed: Float = 1.0f,
    activeRecording: ActiveRecordingProgress? = null,
    onPlayingStateChanged: (Boolean) -> Unit = {},
    onSpeedChanged: (Float) -> Unit = {},
    onEnterPipClick: () -> Unit = {},
    onRecordToggleClick: () -> Unit = {},
    onSleepTimerMessage: (String) -> Unit = {},
    onBack: () -> Unit,
    onFavoriteToggle: () -> Unit = {},
    onCaptureCover: (Bitmap) -> Unit = {},
    onCaptureFailed: () -> Unit = {},
    onPickCustomCover: () -> Unit = {},
    onExternalPlayer: () -> Unit = {},
    onCopyUrl: () -> Unit = {},
    onStreamStatusChanged: (StreamStatus, String) -> Unit = { _, _ -> },
    onMetadataExtracted: (StreamMetadataInfo) -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = view.context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    var isPlaying by remember { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var fillScreen by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(initialSpeed.coerceIn(0.5f, 2.0f)) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showSleepMenu by remember { mutableStateOf(false) }
    var sleepRemainingSec by remember { mutableIntStateOf(0) }
    var lastInteractionTick by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Seek bar state for local recorded files
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isUserSeeking by remember { mutableStateOf(false) }

    // Brightness / Volume drag HUD state
    var gestureHudLabel by remember { mutableStateOf<String?>(null) }
    var gestureHudProgress by remember { mutableFloatStateOf(0f) }
    var gestureHudIsVolume by remember { mutableStateOf(false) }
    var currentBrightness by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it in 0.01f..1f } ?: 0.5f
        )
    }

    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var playerSurfaceRef by remember { mutableStateOf<Surface?>(null) }

    val loadControl = remember {
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                10_000, // minBufferMs
                25_000, // maxBufferMs
                2_000,  // bufferForPlaybackMs
                4_000   // bufferForPlaybackAfterRebufferMs
            )
            .build()
    }

    val okHttpClient = remember {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    val exoPlayer = remember(stream.id, stream.url) {
        ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .build()
            .apply {
                playWhenReady = true
                playbackParameters = PlaybackParameters(playbackSpeed)
            }
    }

    fun pokeControls() {
        lastInteractionTick = System.currentTimeMillis()
    }

    fun buildMediaSource(): MediaSource {
        if (isLocalRecording) {
            val fileUri = Uri.fromFile(File(stream.url))
            return ProgressiveMediaSource.Factory(DefaultDataSource.Factory(context))
                .createMediaSource(MediaItem.fromUri(fileUri))
        }
        val mediaItem = MediaItem.fromUri(stream.url)
        val httpDataSourceFactory = OkHttpDataSource.Factory(okHttpClient).apply {
            val ua = stream.userAgent.ifBlank { "LiveStreamCatcher/1.3 (Android)" }
            setUserAgent(ua)
        }
        return when (stream.protocolEnum) {
            StreamProtocol.RTMP, StreamProtocol.RTMPS -> {
                ProgressiveMediaSource.Factory(RtmpDataSource.Factory())
                    .createMediaSource(mediaItem)
            }
            StreamProtocol.HLS -> {
                HlsMediaSource.Factory(httpDataSourceFactory)
                    .setAllowChunklessPreparation(true)
                    .createMediaSource(mediaItem)
            }
            StreamProtocol.FLV, StreamProtocol.OTHER -> {
                ProgressiveMediaSource.Factory(httpDataSourceFactory)
                    .createMediaSource(mediaItem)
            }
        }
    }

    fun startOrRetry() {
        errorMessage = null
        isBuffering = true
        try {
            exoPlayer.stop()
            exoPlayer.setMediaSource(buildMediaSource())
            exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
            isPlaying = true
            onPlayingStateChanged(true)
        } catch (e: Exception) {
            isBuffering = false
            errorMessage = e.localizedMessage ?: "无法初始化播放引擎"
        }
    }

    LaunchedEffect(exoPlayer, stream.url) {
        startOrRetry()
    }

    // Auto-hide controls after 4s while playing and unlocked
    LaunchedEffect(controlsVisible, lastInteractionTick, isPlaying, isLocked, showSpeedMenu, showSleepMenu) {
        if (controlsVisible && isPlaying && !isLocked && !showSpeedMenu && !showSleepMenu && errorMessage == null) {
            delay(4200L)
            controlsVisible = false
        }
    }

    // Auto-hide gesture HUD shortly after drag ends
    LaunchedEffect(gestureHudLabel) {
        if (gestureHudLabel != null) {
            delay(1000L)
            gestureHudLabel = null
        }
    }

    // Local recording seekbar ticker
    LaunchedEffect(exoPlayer, isLocalRecording, isUserSeeking) {
        if (!isLocalRecording) return@LaunchedEffect
        while (true) {
            if (!isUserSeeking) {
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                durationMs = exoPlayer.duration.takeIf { it > 0L } ?: 0L
            }
            delay(400L)
        }
    }

    // Sleep timer countdown
    LaunchedEffect(sleepRemainingSec) {
        if (sleepRemainingSec <= 0) return@LaunchedEffect
        delay(1000L)
        val next = sleepRemainingSec - 1
        sleepRemainingSec = next
        if (next == 0) {
            exoPlayer.pause()
            isPlaying = false
            onPlayingStateChanged(false)
            onSleepTimerMessage(context.getString(R.string.player_sleep_done))
        }
    }

    // Keep screen on & restore orientation on exit
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            onPlayingStateChanged(false)
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { window ->
                val controller = WindowCompat.getInsetsController(window, view)
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Handle fullscreen orientation and immersive bars
    LaunchedEffect(isFullscreen, isInPipMode) {
        if (isInPipMode) return@LaunchedEffect
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        if (isFullscreen) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    BackHandler {
        when {
            isLocked -> {
                controlsVisible = true
                pokeControls()
            }
            isFullscreen -> isFullscreen = false
            else -> onBack()
        }
    }

    // Player listener & lifecycle observer (keep playing when entering PiP!)
    DisposableEffect(exoPlayer, lifecycleOwner, isInPipMode) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    errorMessage = null
                    durationMs = exoPlayer.duration.takeIf { it > 0L } ?: 0L
                    if (!isLocalRecording) {
                        val resDetail = if (videoWidth > 0 && videoHeight > 0) {
                            "${stream.protocolEnum.displayName} 正在直播 · ${videoWidth}×${videoHeight}"
                        } else {
                            "${stream.protocolEnum.displayName} 正在直播"
                        }
                        onStreamStatusChanged(StreamStatus.ONLINE, resDetail)
                    }
                } else if (playbackState == Player.STATE_ENDED && !isLocalRecording) {
                    onStreamStatusChanged(StreamStatus.OFFLINE, "直播已结束")
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                onPlayingStateChanged(playing)
            }

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                if (isLocalRecording) return
                val nick = sequenceOf(
                    mediaMetadata.displayTitle,
                    mediaMetadata.title,
                    mediaMetadata.artist,
                    mediaMetadata.station
                ).mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    .firstOrNull()
                if (nick != null) {
                    onMetadataExtracted(StreamMetadataInfo(nickname = nick))
                }
            }

            override fun onMetadata(metadata: Metadata) {
                if (isLocalRecording) return
                for (i in 0 until metadata.length()) {
                    val text = metadata.get(i).toString()
                    val titleMatch = Regex("""(?:title|streamTitle)=["']?([^"',\]]+)["']?""", RegexOption.IGNORE_CASE)
                        .find(text)
                        ?.groupValues
                        ?.getOrNull(1)
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                    if (titleMatch != null) {
                        onMetadataExtracted(StreamMetadataInfo(nickname = titleMatch))
                        break
                    }
                }
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) {
                    videoWidth = size.width
                    videoHeight = size.height
                    textureViewRef?.let { tv ->
                        applyAspectTransform(tv, size.width, size.height, fillScreen)
                    }
                    if (!isLocalRecording) {
                        onMetadataExtracted(StreamMetadataInfo(videoInfo = "${size.width}×${size.height}"))
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                val msg = error.localizedMessage ?: error.errorCodeName
                errorMessage = msg
                onPlayingStateChanged(false)
                if (!isLocalRecording) {
                    onStreamStatusChanged(StreamStatus.OFFLINE, "播放失败（可能已下播）：${msg.take(36)}")
                }
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    val inPip = activity?.isInPictureInPictureMode == true
                    if (!inPip) {
                        exoPlayer.pause()
                    }
                }
                Lifecycle.Event.ON_RESUME -> if (isPlaying) exoPlayer.play()
                else -> Unit
            }
        }
        exoPlayer.addListener(listener)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            exoPlayer.removeListener(listener)
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            playerSurfaceRef?.release()
            playerSurfaceRef = null
            exoPlayer.release()
        }
    }

    LaunchedEffect(fillScreen, videoWidth, videoHeight, isInPipMode) {
        textureViewRef?.let { tv ->
            applyAspectTransform(tv, videoWidth, videoHeight, fillScreen)
        }
    }

    // Static REC indicator avoids continuous 60/120 Hz infinite animation drain during playback
    val recPulseAlpha = 1f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(isLocked, isInPipMode) {
                if (isInPipMode) return@pointerInput
                detectTapGestures(
                    onTap = {
                        controlsVisible = !controlsVisible
                        if (controlsVisible) pokeControls()
                    },
                    onDoubleTap = {
                        if (!isLocked) {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            controlsVisible = true
                            pokeControls()
                        }
                    }
                )
            }
            .pointerInput(isLocked, isInPipMode) {
                if (isLocked || isInPipMode) return@pointerInput
                detectVerticalDragGestures { change, dragAmount ->
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    val height = size.height.toFloat().coerceAtLeast(1f)
                    val delta = -dragAmount / (height * 0.7f)
                    if (change.position.x < width / 2f) {
                        // Left side: brightness
                        val next = (currentBrightness + delta).coerceIn(0.05f, 1f)
                        currentBrightness = next
                        activity?.window?.let { window ->
                            val lp = window.attributes
                            lp.screenBrightness = next
                            window.attributes = lp
                        }
                        gestureHudIsVolume = false
                        gestureHudProgress = next
                        gestureHudLabel = "${context.getString(R.string.player_brightness)} ${(next * 100).roundToInt()}%"
                    } else {
                        // Right side: volume
                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        val currentFrac = currentVol.toFloat() / maxVol.toFloat()
                        val nextFrac = (currentFrac + delta).coerceIn(0f, 1f)
                        val nextVol = (nextFrac * maxVol).roundToInt().coerceIn(0, maxVol)
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                        gestureHudIsVolume = true
                        gestureHudProgress = nextVol.toFloat() / maxVol.toFloat()
                        gestureHudLabel = "${context.getString(R.string.player_volume)} ${((nextVol.toFloat() / maxVol) * 100).roundToInt()}%"
                    }
                }
            }
            .testTag("player_root")
    ) {
        // Real TextureView for smooth live video + crisp frame capture
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    textureViewRef = this
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            surface: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) {
                            playerSurfaceRef?.release()
                            val newSurface = Surface(surface)
                            playerSurfaceRef = newSurface
                            exoPlayer.setVideoSurface(newSurface)
                            applyAspectTransform(this@apply, videoWidth, videoHeight, fillScreen)
                        }

                        override fun onSurfaceTextureSizeChanged(
                            surface: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) {
                            applyAspectTransform(this@apply, videoWidth, videoHeight, fillScreen)
                        }

                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                            exoPlayer.clearVideoSurface()
                            playerSurfaceRef?.release()
                            playerSurfaceRef = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                    }
                }
            },
            update = { tv ->
                textureViewRef = tv
                applyAspectTransform(tv, videoWidth, videoHeight, fillScreen)
            }
        )

        // Hide all overlays cleanly when inside Android Picture-in-Picture window
        if (isInPipMode) return@Box

        // Buffering spinner
        if (isBuffering && errorMessage == null) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(color = SignalTeal)
                Text(
                    text = stringResource(R.string.player_connecting),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }

        // Brightness / Volume gesture HUD
        AnimatedVisibility(
            visible = gestureHudLabel != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xCC0D1017),
                border = BorderStroke(1.dp, SignalTeal.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (gestureHudIsVolume) {
                            Icons.AutoMirrored.Filled.VolumeUp
                        } else {
                            Icons.Filled.BrightnessHigh
                        },
                        contentDescription = null,
                        tint = SignalTeal,
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        text = gestureHudLabel.orEmpty(),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                    LinearProgressIndicator(
                        progress = { gestureHudProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .width(120.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = SignalTeal,
                        trackColor = Color.White.copy(alpha = 0.2f)
                    )
                }
            }
        }

        // Error overlay with Retry & External Player fallback
        if (errorMessage != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                shape = RoundedCornerShape(20.dp),
                color = Color(0xEE141923),
                border = BorderStroke(1.dp, LiveCoral.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = LiveCoral,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = stringResource(R.string.player_error_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                    Text(
                        text = stringResource(R.string.player_error_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFB4C0D3),
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = LiveCoral,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { startOrRetry() },
                            modifier = Modifier.testTag("player_retry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_retry))
                        }
                        if (!isLocalRecording) {
                            OutlinedButton(
                                onClick = onExternalPlayer,
                                border = BorderStroke(1.dp, SignalTeal),
                                modifier = Modifier.testTag("player_error_external_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                    tint = SignalTeal,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.action_play_external),
                                    color = SignalTeal
                                )
                            }
                        }
                    }
                }
            }
        }

        // Screen-locked minimal unlock pill
        if (isLocked && controlsVisible) {
            Surface(
                onClick = {
                    isLocked = false
                    pokeControls()
                },
                shape = RoundedCornerShape(100.dp),
                color = Color(0xCC0D1017),
                border = BorderStroke(1.dp, SignalTeal),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .safeDrawingPadding()
                    .padding(start = 16.dp)
                    .testTag("player_unlock_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.LockOpen,
                        contentDescription = stringResource(R.string.player_unlock),
                        tint = SignalTeal,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.player_unlock),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                }
            }
        }

        // Full translucent control overlays
        AnimatedVisibility(
            visible = controlsVisible && !isLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xD90D1017), Color.Transparent)
                            )
                        )
                        .safeDrawingPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (isFullscreen) isFullscreen = false else onBack()
                        },
                        modifier = Modifier.testTag("player_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.player_back),
                            tint = Color.White
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stream.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ProtocolBadge(protocol = stream.protocolEnum)
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (isLocalRecording) SignalTeal.copy(alpha = 0.2f) else LiveCoral.copy(alpha = 0.22f),
                                border = BorderStroke(0.75.dp, if (isLocalRecording) SignalTeal else LiveCoral)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(if (isLocalRecording) SignalTeal else LiveCoral)
                                    )
                                    Text(
                                        text = if (isLocalRecording) {
                                            stringResource(R.string.player_local_badge)
                                        } else {
                                            stringResource(R.string.player_live_badge)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isLocalRecording) SignalTeal else LiveCoral
                                    )
                                }
                            }
                            if (sleepRemainingSec > 0) {
                                Text(
                                    text = formatDurationMs(sleepRemainingSec * 1000L),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SignalTeal
                                )
                            } else if (videoWidth > 0 && videoHeight > 0) {
                                Text(
                                    text = "${videoWidth}×${videoHeight}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB4C0D3)
                                )
                            }
                        }
                    }

                    // Sleep timer button
                    Box {
                        IconButton(
                            onClick = { showSleepMenu = true; pokeControls() },
                            modifier = Modifier.testTag("player_sleep_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Timer,
                                contentDescription = stringResource(R.string.player_sleep_timer),
                                tint = if (sleepRemainingSec > 0) SignalTeal else Color.White
                            )
                        }
                        DropdownMenu(
                            expanded = showSleepMenu,
                            onDismissRequest = { showSleepMenu = false }
                        ) {
                            SLEEP_TIMER_OPTIONS.forEach { minutes ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (minutes == 0) {
                                                stringResource(R.string.player_sleep_off)
                                            } else {
                                                "$minutes 分钟"
                                            },
                                            fontWeight = if (minutes == 0 && sleepRemainingSec == 0) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        showSleepMenu = false
                                        sleepRemainingSec = minutes * 60
                                        pokeControls()
                                        if (minutes > 0) {
                                            onSleepTimerMessage(
                                                context.getString(R.string.player_sleep_set, minutes)
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // Lock screen button
                    IconButton(
                        onClick = { isLocked = true; pokeControls() },
                        modifier = Modifier.testTag("player_lock_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = stringResource(R.string.player_lock),
                            tint = Color.White
                        )
                    }

                    if (!isLocalRecording) {
                        IconButton(
                            onClick = { onFavoriteToggle(); pokeControls() },
                            modifier = Modifier.testTag("player_favorite_button")
                        ) {
                            Icon(
                                imageVector = if (stream.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = stringResource(R.string.action_favorite),
                                tint = if (stream.isFavorite) StarGold else Color.White
                            )
                        }
                    }

                    IconButton(
                        onClick = { isFullscreen = !isFullscreen; pokeControls() },
                        modifier = Modifier.testTag("player_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                            contentDescription = stringResource(R.string.player_fullscreen),
                            tint = Color.White
                        )
                    }
                }

                // Bottom controls bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xE60D1017))
                            )
                        )
                        .safeDrawingPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Local recording seekbar
                    if (isLocalRecording && durationMs > 0L) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = formatDurationMs(positionMs),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White
                            )
                            Slider(
                                value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                                onValueChange = {
                                    isUserSeeking = true
                                    positionMs = it.toLong()
                                    pokeControls()
                                },
                                onValueChangeFinished = {
                                    exoPlayer.seekTo(positionMs)
                                    isUserSeeking = false
                                    pokeControls()
                                },
                                valueRange = 0f..durationMs.toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = SignalTeal,
                                    activeTrackColor = SignalTeal
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("player_seek_slider")
                            )
                            Text(
                                text = formatDurationMs(durationMs),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFB4C0D3)
                            )
                        }
                    }

                    // Quick feature row: Record (live only), Capture Cover, Custom Cover
                    if (!isLocalRecording) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isRecording = activeRecording != null
                            FilledTonalButton(
                                onClick = {
                                    pokeControls()
                                    onRecordToggleClick()
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (isRecording) LiveCoralContainer else Color(0xCC242D3F),
                                    contentColor = if (isRecording) LiveCoral else Color.White
                                ),
                                modifier = Modifier
                                    .weight(1.1f)
                                    .testTag("player_record_button")
                            ) {
                                Icon(
                                    imageVector = if (isRecording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                                    contentDescription = null,
                                    tint = LiveCoral,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .alpha(recPulseAlpha)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isRecording) {
                                        "停止 ${formatDurationMs(activeRecording.elapsedMs)}"
                                    } else {
                                        stringResource(R.string.player_rec_short)
                                    },
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

                            FilledTonalButton(
                                onClick = {
                                    pokeControls()
                                    val bmp = textureViewRef?.bitmap
                                    if (bmp != null && bmp.width > 0 && bmp.height > 0) {
                                        onCaptureCover(bmp)
                                    } else {
                                        onCaptureFailed()
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("player_capture_cover_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.action_capture_cover),
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    pokeControls()
                                    onPickCustomCover()
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("player_custom_cover_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Image,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "封面",
                                    color = Color.White,
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }

                    // Playback transport + speed + PiP controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    pokeControls()
                                    if (isPlaying) exoPlayer.pause() else exoPlayer.play()
                                },
                                modifier = Modifier.testTag("player_play_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (isPlaying) {
                                        stringResource(R.string.player_pause)
                                    } else {
                                        stringResource(R.string.player_play)
                                    },
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    pokeControls()
                                    isMuted = !isMuted
                                    exoPlayer.volume = if (isMuted) 0f else 1f
                                },
                                modifier = Modifier.testTag("player_mute_button")
                            ) {
                                Icon(
                                    imageVector = if (isMuted) {
                                        Icons.AutoMirrored.Filled.VolumeOff
                                    } else {
                                        Icons.AutoMirrored.Filled.VolumeUp
                                    },
                                    contentDescription = if (isMuted) {
                                        stringResource(R.string.player_unmute)
                                    } else {
                                        stringResource(R.string.player_mute)
                                    },
                                    tint = Color.White
                                )
                            }

                            if (!isLocalRecording) {
                                IconButton(
                                    onClick = {
                                        pokeControls()
                                        startOrRetry()
                                    },
                                    modifier = Modifier.testTag("player_reload_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = stringResource(R.string.action_retry),
                                        tint = Color.White
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Playback speed selector
                            Box {
                                Surface(
                                    onClick = {
                                        showSpeedMenu = true
                                        pokeControls()
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (playbackSpeed != 1.0f) SignalTeal.copy(alpha = 0.2f) else Color(0x66242D3F),
                                    border = BorderStroke(
                                        0.75.dp,
                                        if (playbackSpeed != 1.0f) SignalTeal else Color.White.copy(alpha = 0.2f)
                                    ),
                                    modifier = Modifier
                                        .padding(horizontal = 4.dp)
                                        .testTag("player_speed_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Speed,
                                            contentDescription = stringResource(R.string.player_speed),
                                            tint = if (playbackSpeed != 1.0f) SignalTeal else Color.White,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "${playbackSpeed}x",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (playbackSpeed != 1.0f) SignalTeal else Color.White
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showSpeedMenu,
                                    onDismissRequest = { showSpeedMenu = false }
                                ) {
                                    SPEED_OPTIONS.forEach { speed ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "${speed}x",
                                                    fontWeight = if (speed == playbackSpeed) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (speed == playbackSpeed) SignalTeal else MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            onClick = {
                                                showSpeedMenu = false
                                                playbackSpeed = speed
                                                exoPlayer.playbackParameters = PlaybackParameters(speed)
                                                onSpeedChanged(speed)
                                                pokeControls()
                                            }
                                        )
                                    }
                                }
                            }

                            // Native PiP button
                            IconButton(
                                onClick = {
                                    pokeControls()
                                    onEnterPipClick()
                                },
                                modifier = Modifier.testTag("player_pip_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PictureInPictureAlt,
                                    contentDescription = stringResource(R.string.player_pip),
                                    tint = SignalTeal
                                )
                            }

                            IconButton(
                                onClick = {
                                    pokeControls()
                                    fillScreen = !fillScreen
                                },
                                modifier = Modifier.testTag("player_aspect_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AspectRatio,
                                    contentDescription = if (fillScreen) {
                                        stringResource(R.string.player_aspect_fit)
                                    } else {
                                        stringResource(R.string.player_aspect_zoom)
                                    },
                                    tint = if (fillScreen) SignalTeal else Color.White
                                )
                            }

                            if (!isLocalRecording) {
                                IconButton(
                                    onClick = {
                                        pokeControls()
                                        onCopyUrl()
                                    },
                                    modifier = Modifier.testTag("player_copy_url_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = stringResource(R.string.action_copy_url),
                                        tint = Color.White
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        pokeControls()
                                        onExternalPlayer()
                                    },
                                    modifier = Modifier.testTag("player_external_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = stringResource(R.string.action_play_external),
                                        tint = SignalTeal
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun applyAspectTransform(
    textureView: TextureView,
    videoWidth: Int,
    videoHeight: Int,
    fillScreen: Boolean
) {
    val viewWidth = textureView.width.toFloat()
    val viewHeight = textureView.height.toFloat()
    if (viewWidth <= 0f || viewHeight <= 0f || videoWidth <= 0 || videoHeight <= 0) {
        textureView.setTransform(Matrix())
        return
    }
    val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
    val viewRatio = viewWidth / viewHeight

    val scaleX: Float
    val scaleY: Float
    if (fillScreen) {
        if (videoRatio > viewRatio) {
            scaleX = videoRatio / viewRatio
            scaleY = 1f
        } else {
            scaleX = 1f
            scaleY = viewRatio / videoRatio
        }
    } else {
        if (videoRatio > viewRatio) {
            scaleX = 1f
            scaleY = viewRatio / videoRatio
        } else {
            scaleX = videoRatio / viewRatio
            scaleY = 1f
        }
    }

    val matrix = Matrix()
    matrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
    textureView.setTransform(matrix)
}
