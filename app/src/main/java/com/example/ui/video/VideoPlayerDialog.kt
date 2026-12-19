package com.example.ui.video

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import android.widget.VideoView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Brightness5
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.data.model.DEFAULT_EQUALIZER_PRESETS
import com.example.data.model.EqualizerPreset
import com.example.data.model.MediaItem
import com.example.ui.theme.LocalAuraPalette
import com.example.ui.theme.AmberNeon
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanNeon
import com.example.ui.theme.EmeraldNeon
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RoseNeon
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletNeon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.max

enum class VideoScaleMode(val label: String) {
    FIT("Fit"),
    CROP("Crop"),
    FULLSCREEN("Fullscreen")
}

object VideoPlaybackMath {
    val SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

    fun formatSpeedChip(speed: Float): String {
        return when (speed) {
            1.0f -> "1X"
            2.0f -> "2X"
            else -> "${speed}X"
        }
    }

    fun formatDurationMs(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatRemainingMs(positionMs: Long, durationMs: Long): String {
        val remaining = (durationMs - positionMs).coerceAtLeast(0L)
        return "-${formatDurationMs(remaining)}"
    }

    fun previousVideo(queue: List<MediaItem>, currentId: String): MediaItem? {
        if (queue.size <= 1) return null
        val idx = queue.indexOfFirst { it.id == currentId }
        if (idx <= 0) return null
        return queue[idx - 1]
    }

    fun nextVideo(queue: List<MediaItem>, currentId: String): MediaItem? {
        if (queue.size <= 1) return null
        val idx = queue.indexOfFirst { it.id == currentId }
        if (idx < 0 || idx >= queue.lastIndex) return null
        return queue[idx + 1]
    }

    fun computeCropScale(
        containerWidth: Float,
        containerHeight: Float,
        videoWidth: Int,
        videoHeight: Int
    ): Float {
        if (containerWidth <= 0f || containerHeight <= 0f || videoWidth <= 0 || videoHeight <= 0) {
            return 1f
        }
        val containerAspect = containerWidth / containerHeight
        val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
        return max(containerAspect / videoAspect, videoAspect / containerAspect).coerceIn(1f, 3.0f)
    }
}

private fun applyPresetToAudioFxEqualizer(eq: Equalizer?, preset: EqualizerPreset) {
    if (eq == null) return
    runCatching {
        eq.enabled = true
        val numBands = eq.numberOfBands.toInt().coerceAtLeast(0)
        val levelRange = eq.bandLevelRange
        val minLevel = levelRange[0].toInt()
        val maxLevel = levelRange[1].toInt()
        for (band in 0 until numBands) {
            val gainDb = preset.gains.getOrElse(band) { preset.gains.lastOrNull() ?: 0 }
            val millibels = (gainDb * 100).coerceIn(minLevel, maxLevel).toShort()
            eq.setBandLevel(band.toShort(), millibels)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoPlayerDialog(
    video: MediaItem,
    videoQueue: List<MediaItem> = listOf(video),
    onSelectVideo: (MediaItem) -> Unit = {},
    onClose: () -> Unit,
    onSaveProgress: (String, Long) -> Unit = { _, _ -> },
    onPlayAsAudio: ((MediaItem, List<MediaItem>, Float) -> Unit)? = null
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val scope = rememberCoroutineScope()
    val palette = LocalAuraPalette.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val activity = context as? Activity

    val effectiveQueue = remember(videoQueue, video.id) {
        if (videoQueue.any { it.id == video.id }) videoQueue else listOf(video)
    }
    val currentQueueIndex = remember(effectiveQueue, video.id) {
        effectiveQueue.indexOfFirst { it.id == video.id }.coerceAtLeast(0)
    }
    val prevVideoItem = remember(effectiveQueue, video.id) {
        VideoPlaybackMath.previousVideo(effectiveQueue, video.id)
    }
    val nextVideoItem = remember(effectiveQueue, video.id) {
        VideoPlaybackMath.nextVideo(effectiveQueue, video.id)
    }

    var videoViewInstance by remember(video.id) { mutableStateOf<VideoView?>(null) }
    var activeMediaPlayer by remember(video.id) { mutableStateOf<MediaPlayer?>(null) }
    var videoEqualizer by remember(video.id) { mutableStateOf<Equalizer?>(null) }

    var isPlaying by remember(video.id) { mutableStateOf(true) }
    var currentPositionMs by remember(video.id) {
        mutableLongStateOf((video.lastPlayedPosition.coerceAtLeast(0L)) * 1000L)
    }
    var durationMs by remember(video.id) {
        mutableLongStateOf(video.duration.coerceAtLeast(1L) * 1000L)
    }
    var isDraggingSeekBar by remember(video.id) { mutableStateOf(false) }
    var dragSeekMs by remember(video.id) { mutableLongStateOf(0L) }
    var showRemainingTime by remember { mutableStateOf(true) }

    var videoWidth by remember(video.id) { mutableIntStateOf(16) }
    var videoHeight by remember(video.id) { mutableIntStateOf(9) }

    var isControlsVisible by remember { mutableStateOf(true) }
    var isScreenLocked by remember { mutableStateOf(false) }
    var showUnlockOverlay by remember { mutableStateOf(false) }

    // Playback Speed, Scale Mode, Audio / Equalizer
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var scaleMode by remember { mutableStateOf(VideoScaleMode.FIT) }
    var selectedEqPreset by remember { mutableStateOf(DEFAULT_EQUALIZER_PRESETS[0]) }
    var isMuted by remember { mutableStateOf(false) }

    // Modal sheets
    var showSpeedModal by remember { mutableStateOf(false) }
    var showEqualizerModal by remember { mutableStateOf(false) }

    // Gesture & status feedback badge
    var gestureOverlayType by remember { mutableStateOf<String?>(null) }
    var gestureOverlayValue by remember { mutableStateOf("") }

    fun showFeedbackBadge(type: String, label: String) {
        gestureOverlayType = type
        gestureOverlayValue = label
        scope.launch {
            delay(950)
            if (gestureOverlayType == type && gestureOverlayValue == label) {
                gestureOverlayType = null
            }
        }
    }

    // Brightness state (0.1 to 1.0)
    var brightness by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it in 0.1f..1.0f } ?: 0.65f
        )
    }

    // Volume state (0.0 to 1.0)
    val maxVolume = remember {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1).toFloat()
    }
    var volume by remember {
        mutableFloatStateOf(
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) / maxVolume
        )
    }

    fun applySpeedToMediaPlayer(mp: MediaPlayer?, speed: Float) {
        if (mp == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val wasPlaying = mp.isPlaying
                mp.playbackParams = mp.playbackParams.setSpeed(speed)
                if (!wasPlaying && mp.isPlaying) {
                    mp.pause()
                }
            }
        }
    }

    fun applyMuteToMediaPlayer(mp: MediaPlayer?, muted: Boolean) {
        if (mp == null) return
        runCatching {
            val vol = if (muted) 0f else 1f
            mp.setVolume(vol, vol)
        }
    }

    fun seekToMs(targetMs: Long) {
        val clamped = targetMs.coerceIn(0L, durationMs.coerceAtLeast(1L))
        currentPositionMs = clamped
        val mp = activeMediaPlayer
        val vv = videoViewInstance
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && mp != null) {
                mp.seekTo(clamped, MediaPlayer.SEEK_CLOSEST)
            } else {
                vv?.seekTo(clamped.toInt())
            }
        }
    }

    fun switchToVideo(target: MediaItem) {
        onSaveProgress(video.id, currentPositionMs / 1000L)
        onSelectVideo(target)
    }

    fun toggleOrientation() {
        val act = activity ?: return
        val currentlyLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        act.requestedOrientation = if (currentlyLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        showFeedbackBadge("rotate", if (currentlyLandscape) "Portrait" else "Landscape")
    }

    // Immersive fullscreen bars & orientation/brightness cleanup when dialog closes
    DisposableEffect(activity) {
        val window = activity?.window
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        insetsController?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController?.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            window?.let { win ->
                val lp = win.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                win.attributes = lp
            }
        }
    }

    // Per-video cleanup & progress save
    DisposableEffect(video.id) {
        onDispose {
            onSaveProgress(video.id, currentPositionMs / 1000L)
            runCatching { videoEqualizer?.release() }
            videoEqualizer = null
            runCatching { videoViewInstance?.stopPlayback() }
            activeMediaPlayer = null
        }
    }

    // Auto-hide controls timer (paused while dragging, locked, or modal open)
    LaunchedEffect(
        isControlsVisible,
        isPlaying,
        isScreenLocked,
        isDraggingSeekBar,
        showSpeedModal,
        showEqualizerModal,
        video.id
    ) {
        if (isControlsVisible && isPlaying && !isScreenLocked && !isDraggingSeekBar && !showSpeedModal && !showEqualizerModal) {
            delay(4000)
            isControlsVisible = false
        }
    }

    // Auto-hide temporary unlock button when locked
    LaunchedEffect(showUnlockOverlay, isScreenLocked) {
        if (showUnlockOverlay && isScreenLocked) {
            delay(3000)
            showUnlockOverlay = false
        }
    }

    // Smooth 250ms playback progress ticker
    LaunchedEffect(isPlaying, video.id) {
        while (isPlaying) {
            val vv = videoViewInstance
            if (vv != null && !isDraggingSeekBar) {
                runCatching {
                    val dur = vv.duration.toLong()
                    if (dur > 0L) durationMs = dur
                    if (vv.isPlaying) {
                        currentPositionMs = vv.currentPosition.toLong().coerceIn(0L, durationMs)
                    }
                }
            }
            delay(250)
        }
    }

    val skipSeconds = { seconds: Int ->
        val newPosMs = (currentPositionMs + seconds * 1000L).coerceIn(0L, durationMs)
        seekToMs(newPosMs)
        showFeedbackBadge(
            if (seconds > 0) "forward" else "rewind",
            "${if (seconds > 0) "+" else ""}${seconds}s"
        )
    }

    val togglePlayPause = {
        val nextPlay = !isPlaying
        isPlaying = nextPlay
        runCatching {
            videoViewInstance?.let { vv ->
                if (nextPlay) {
                    vv.start()
                    applySpeedToMediaPlayer(activeMediaPlayer, playbackSpeed)
                } else {
                    vv.pause()
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(isScreenLocked) {
                detectTapGestures(
                    onTap = {
                        if (isScreenLocked) {
                            showUnlockOverlay = !showUnlockOverlay
                        } else {
                            isControlsVisible = !isControlsVisible
                        }
                    },
                    onDoubleTap = { offset ->
                        if (!isScreenLocked) {
                            if (offset.x < size.width / 2f) {
                                skipSeconds(-10)
                            } else {
                                skipSeconds(10)
                            }
                        }
                    }
                )
            }
            .pointerInput(isScreenLocked) {
                if (!isScreenLocked) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val isLeft = change.position.x < size.width / 2f
                            val delta = -dragAmount / 380f
                            if (isLeft) {
                                brightness = (brightness + delta).coerceIn(0.1f, 1.0f)
                                activity?.window?.let { win ->
                                    val lp = win.attributes
                                    lp.screenBrightness = brightness
                                    win.attributes = lp
                                }
                                gestureOverlayType = "brightness"
                                gestureOverlayValue = "${(brightness * 100).toInt()}%"
                            } else {
                                volume = (volume + delta).coerceIn(0.0f, 1.0f)
                                val index = (volume * maxVolume).toInt().coerceIn(0, maxVolume.toInt())
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
                                if (isMuted && volume > 0f) {
                                    isMuted = false
                                    applyMuteToMediaPlayer(activeMediaPlayer, false)
                                }
                                gestureOverlayType = "volume"
                                gestureOverlayValue = "${(volume * 100).toInt()}%"
                            }
                        },
                        onDragEnd = {
                            scope.launch {
                                delay(650)
                                gestureOverlayType = null
                            }
                        }
                    )
                }
            }
    ) {
        // Native VideoView rendered with true Fit / Crop / Fullscreen scaling
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
            val naturalAspect = (videoWidth.toFloat() / videoHeight.toFloat().coerceAtLeast(1f))
                .coerceIn(0.35f, 3.5f)
            val cropScale = VideoPlaybackMath.computeCropScale(containerW, containerH, videoWidth, videoHeight)

            val videoModifier = when (scaleMode) {
                VideoScaleMode.FIT -> Modifier
                    .fillMaxSize()
                    .aspectRatio(naturalAspect, matchHeightConstraintsFirst = containerW / containerH > naturalAspect)
                VideoScaleMode.CROP -> Modifier
                    .fillMaxSize()
                    .aspectRatio(naturalAspect, matchHeightConstraintsFirst = containerW / containerH > naturalAspect)
                    .graphicsLayer(scaleX = cropScale, scaleY = cropScale)
                VideoScaleMode.FULLSCREEN -> Modifier.fillMaxSize()
            }

            key(video.id) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            videoViewInstance = this
                            val file = File(video.uri)
                            if (file.exists()) {
                                setVideoPath(file.absolutePath)
                            } else if (video.uri.startsWith("content://") || video.uri.startsWith("android.resource://")) {
                                setVideoURI(Uri.parse(video.uri))
                            }
                            setOnPreparedListener { mp ->
                                activeMediaPlayer = mp
                                if (mp.videoWidth > 0 && mp.videoHeight > 0) {
                                    videoWidth = mp.videoWidth
                                    videoHeight = mp.videoHeight
                                }
                                val realDurMs = mp.duration.toLong().coerceAtLeast(1000L)
                                durationMs = realDurMs

                                // Attach real Android AudioFx Equalizer to video audio session
                                runCatching {
                                    videoEqualizer?.release()
                                    val eq = Equalizer(0, mp.audioSessionId)
                                    videoEqualizer = eq
                                    applyPresetToAudioFxEqualizer(eq, selectedEqPreset)
                                }

                                applyMuteToMediaPlayer(mp, isMuted)
                                applySpeedToMediaPlayer(mp, playbackSpeed)

                                val resumeMs = video.lastPlayedPosition * 1000L
                                if (resumeMs in 2000L until (realDurMs - 4000L)) {
                                    seekTo(resumeMs.toInt())
                                    currentPositionMs = resumeMs
                                } else {
                                    currentPositionMs = 0L
                                }

                                isPlaying = true
                                start()
                            }
                            setOnErrorListener { _, what, extra ->
                                android.util.Log.w("VideoPlayerDialog", "Video playback error: what=$what, extra=$extra")
                                isPlaying = false
                                true
                            }
                            setOnCompletionListener {
                                onSaveProgress(video.id, 0L)
                                val next = VideoPlaybackMath.nextVideo(effectiveQueue, video.id)
                                if (next != null) {
                                    onSelectVideo(next)
                                } else {
                                    isPlaying = false
                                    isControlsVisible = true
                                }
                            }
                        }
                    },
                    modifier = videoModifier
                )
            }
        }

        // Center Gesture / Status Feedback Badge
        AnimatedVisibility(
            visible = gestureOverlayType != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Box(
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.82f), RoundedCornerShape(16.dp))
                    .border(1.dp, CyanNeon.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    when (gestureOverlayType) {
                        "brightness" -> Icon(Icons.Default.Brightness5, null, tint = AmberNeon, modifier = Modifier.size(30.dp))
                        "volume" -> Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = CyanNeon, modifier = Modifier.size(30.dp))
                        "forward" -> Icon(Icons.Default.Forward10, null, tint = EmeraldNeon, modifier = Modifier.size(30.dp))
                        "rewind" -> Icon(Icons.Default.Replay10, null, tint = EmeraldNeon, modifier = Modifier.size(30.dp))
                        "speed" -> Icon(Icons.Default.Speed, null, tint = AmberNeon, modifier = Modifier.size(30.dp))
                        "scale" -> Icon(Icons.Default.FitScreen, null, tint = CyanNeon, modifier = Modifier.size(30.dp))
                        "rotate" -> Icon(Icons.Default.ScreenRotation, null, tint = VioletNeon, modifier = Modifier.size(30.dp))
                        "eq" -> Icon(Icons.Default.Equalizer, null, tint = CyanNeon, modifier = Modifier.size(30.dp))
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = gestureOverlayValue,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // Locked State Unlock Pill (visible when locked & tapped)
        AnimatedVisibility(
            visible = isScreenLocked && showUnlockOverlay,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 20.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = RoseNeon.copy(alpha = 0.92f),
                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.7f)),
                modifier = Modifier
                    .clickable {
                        isScreenLocked = false
                        showUnlockOverlay = false
                        isControlsVisible = true
                        showFeedbackBadge("lock", "Unlocked")
                    }
                    .testTag("video_unlock_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = "Unlock screen", tint = Color.White, modifier = Modifier.size(20.dp))
                    Text("Tap to Unlock", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Overlaid On-Screen Playback Controls
        AnimatedVisibility(
            visible = isControlsVisible && !isScreenLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Compact Top Header Bar (Slim single-line title — never obscures top of video)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("video_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (effectiveQueue.size > 1) {
                                "${video.name.substringBeforeLast('.')}  (${currentQueueIndex + 1}/${effectiveQueue.size})"
                            } else {
                                video.name.substringBeforeLast('.')
                            },
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                                .testTag("video_title_compact")
                        )
                    }

                    // Top-Right Essential Controls: Play as Audio + Speed (1X) + Audio/Equalizer
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (onPlayAsAudio != null) {
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = palette.primaryAccent.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, palette.primaryAccent.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable {
                                        val posSec = (currentPositionMs / 1000f).coerceAtLeast(0f)
                                        onSaveProgress(video.id, posSec.toLong())
                                        runCatching { videoEqualizer?.release() }
                                        videoEqualizer = null
                                        runCatching { videoViewInstance?.stopPlayback() }
                                        activeMediaPlayer = null
                                        onPlayAsAudio(video, effectiveQueue, posSec)
                                    }
                                    .testTag("video_play_as_audio_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Headphones,
                                        contentDescription = "Play as Audio",
                                        tint = palette.primaryAccent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Audio",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // Speed Pill Button (1X / selectable speeds)
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (playbackSpeed != 1.0f) AmberNeon.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.14f),
                            border = BorderStroke(
                                1.dp,
                                if (playbackSpeed != 1.0f) AmberNeon else Color.White.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .clickable { showSpeedModal = true }
                                .testTag("video_speed_button")
                        ) {
                            Text(
                                text = VideoPlaybackMath.formatSpeedChip(playbackSpeed),
                                color = if (playbackSpeed != 1.0f) AmberNeon else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }

                        // Equalizer & Audio Settings Button
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selectedEqPreset.id != "flat" || isMuted) CyanNeon.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.14f),
                            border = BorderStroke(
                                1.dp,
                                if (selectedEqPreset.id != "flat" || isMuted) CyanNeon else Color.White.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showEqualizerModal = true }
                                .testTag("video_eq_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.Default.Equalizer,
                                    contentDescription = "Audio and Equalizer Settings",
                                    tint = if (isMuted) RoseNeon else CyanNeon,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // Center Quick-Skip & Play/Pause Controls
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    IconButton(
                        onClick = { skipSeconds(-10) },
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay10,
                            contentDescription = "Rewind 10 seconds",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(70.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.65f))
                            .border(1.5.dp, CyanNeon.copy(alpha = 0.75f), CircleShape)
                            .clickable { togglePlayPause() }
                            .testTag("video_center_play_pause"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    IconButton(
                        onClick = { skipSeconds(10) },
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Forward10,
                            contentDescription = "Forward 10 seconds",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // Bottom Control Dock: Draggable Seek Bar + Lock / Rotate / Prev / Play-Pause / Next / Fit-Crop-Full
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.92f))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    val displayedPositionMs = if (isDraggingSeekBar) dragSeekMs else currentPositionMs

                    // Draggable Seek Bar Row with Current Time & Remaining / Total Duration
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = VideoPlaybackMath.formatDurationMs(displayedPositionMs),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace
                        )
                        Slider(
                            value = displayedPositionMs.toFloat().coerceIn(0f, durationMs.toFloat().coerceAtLeast(1f)),
                            onValueChange = { newVal ->
                                isDraggingSeekBar = true
                                dragSeekMs = newVal.toLong()
                            },
                            onValueChangeFinished = {
                                seekToMs(dragSeekMs)
                                isDraggingSeekBar = false
                            },
                            valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = CyanNeon,
                                activeTrackColor = CyanNeon,
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp)
                                .testTag("video_seek_slider")
                        )
                        Text(
                            text = if (showRemainingTime) {
                                "${VideoPlaybackMath.formatRemainingMs(displayedPositionMs, durationMs)} / ${VideoPlaybackMath.formatDurationMs(durationMs)}"
                            } else {
                                VideoPlaybackMath.formatDurationMs(durationMs)
                            },
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showRemainingTime = !showRemainingTime }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Bottom Transport & Utility Controls Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left Controls: Screen Lock + Screen Rotation
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    isScreenLocked = true
                                    isControlsVisible = false
                                    showUnlockOverlay = true
                                },
                                modifier = Modifier
                                    .size(42.dp)
                                    .testTag("video_lock_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LockOpen,
                                    contentDescription = "Lock screen",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            IconButton(
                                onClick = { toggleOrientation() },
                                modifier = Modifier
                                    .size(42.dp)
                                    .testTag("video_rotate_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ScreenRotation,
                                    contentDescription = "Rotate screen",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        // Center Controls: Previous Video | Play/Pause | Next Video
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IconButton(
                                onClick = { prevVideoItem?.let { switchToVideo(it) } },
                                enabled = prevVideoItem != null,
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("video_prev_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SkipPrevious,
                                    contentDescription = "Previous video",
                                    tint = if (prevVideoItem != null) Color.White else Color.White.copy(alpha = 0.3f),
                                    modifier = Modifier.size(30.dp)
                                )
                            }

                            IconButton(
                                onClick = { togglePlayPause() },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(CyanNeon.copy(alpha = 0.2f))
                                    .border(1.dp, CyanNeon.copy(alpha = 0.7f), CircleShape)
                                    .testTag("video_bottom_play_pause")
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = CyanNeon,
                                    modifier = Modifier.size(28.dp)
                                )
                            }

                            IconButton(
                                onClick = { nextVideoItem?.let { switchToVideo(it) } },
                                enabled = nextVideoItem != null,
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("video_next_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SkipNext,
                                    contentDescription = "Next video",
                                    tint = if (nextVideoItem != null) Color.White else Color.White.copy(alpha = 0.3f),
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }

                        // Right Control: Video Fit / Crop / Fullscreen Mode Cycle
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, CyanNeon.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    scaleMode = when (scaleMode) {
                                        VideoScaleMode.FIT -> VideoScaleMode.CROP
                                        VideoScaleMode.CROP -> VideoScaleMode.FULLSCREEN
                                        VideoScaleMode.FULLSCREEN -> VideoScaleMode.FIT
                                    }
                                    showFeedbackBadge("scale", scaleMode.label)
                                }
                                .testTag("video_scale_mode_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = when (scaleMode) {
                                        VideoScaleMode.FIT -> Icons.Default.FitScreen
                                        VideoScaleMode.CROP -> Icons.Default.Crop
                                        VideoScaleMode.FULLSCREEN -> Icons.Default.Fullscreen
                                    },
                                    contentDescription = "Video scale mode",
                                    tint = CyanNeon,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = scaleMode.label,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Playback Speed Selector Dialog
        if (showSpeedModal) {
            AlertDialog(
                onDismissRequest = { showSpeedModal = false },
                containerColor = palette.surfaceElevated,
                title = { Text("Playback Speed", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        VideoPlaybackMath.SPEED_OPTIONS.forEach { spd ->
                            val selected = playbackSpeed == spd
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) AmberNeon else palette.surface,
                                border = BorderStroke(1.dp, if (selected) AmberNeon else palette.borderSubtle),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        playbackSpeed = spd
                                        applySpeedToMediaPlayer(activeMediaPlayer, spd)
                                        showSpeedModal = false
                                        showFeedbackBadge("speed", "${VideoPlaybackMath.formatSpeedChip(spd)} Speed")
                                    }
                            ) {
                                Text(
                                    text = VideoPlaybackMath.formatSpeedChip(spd),
                                    color = if (selected) Color(0xFF0A0F1A) else palette.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSpeedModal = false }) {
                        Text("Close", color = palette.primaryAccent)
                    }
                }
            )
        }

        // Video Audio & Equalizer Settings Dialog
        if (showEqualizerModal) {
            AlertDialog(
                onDismissRequest = { showEqualizerModal = false },
                containerColor = palette.surfaceElevated,
                title = { Text("Audio & Equalizer", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Volume & Mute control
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        isMuted = !isMuted
                                        applyMuteToMediaPlayer(activeMediaPlayer, isMuted)
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = "Mute audio",
                                        tint = if (isMuted) RoseNeon else CyanNeon
                                    )
                                }
                                Text(
                                    text = if (isMuted) "Muted" else "Volume ${(volume * 100).toInt()}%",
                                    color = palette.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Slider(
                            value = if (isMuted) 0f else volume,
                            onValueChange = { v ->
                                isMuted = v <= 0.001f
                                volume = v.coerceIn(0f, 1f)
                                val idx = (volume * maxVolume).toInt().coerceIn(0, maxVolume.toInt())
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0)
                                applyMuteToMediaPlayer(activeMediaPlayer, isMuted)
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = palette.primaryAccent,
                                activeTrackColor = palette.primaryAccent,
                                inactiveTrackColor = palette.borderSubtle
                            )
                        )

                        Text(
                            text = "Equalizer Presets",
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            DEFAULT_EQUALIZER_PRESETS.forEach { preset ->
                                val selected = selectedEqPreset.id == preset.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) palette.primaryAccent.copy(alpha = 0.2f) else palette.surface)
                                        .border(
                                            1.dp,
                                            if (selected) palette.primaryAccent else palette.borderSubtle,
                                            RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            selectedEqPreset = preset
                                            applyPresetToAudioFxEqualizer(videoEqualizer, preset)
                                            showFeedbackBadge("eq", "EQ: ${preset.name}")
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = preset.name,
                                        color = if (selected) palette.primaryAccent else palette.textPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = palette.primaryAccent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showEqualizerModal = false }) {
                        Text("Done", color = palette.primaryAccent)
                    }
                }
            )
        }
    }
}
