package com.example.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.util.Log
import com.example.data.model.DEFAULT_EQUALIZER_PRESETS
import com.example.data.model.EqualizerPreset
import com.example.data.model.MediaItem
import com.example.data.model.PlayerTemplate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RepeatMode { OFF, ALL, ONE }

/**
 * Pure deterministic queue navigation helper shared across Full Player, Mini Player,
 * and Android MediaSession notification controls.
 */
object PlaybackQueueNavigator {
    fun nextIndex(
        queueSize: Int,
        currentIndex: Int,
        repeatMode: RepeatMode,
        isShuffle: Boolean,
        randomIndexProvider: (Int) -> Int = { size -> (0 until size).random() }
    ): Int? {
        if (queueSize <= 0) return null
        if (isShuffle && queueSize > 1) {
            var candidate = randomIndexProvider(queueSize).coerceIn(0, queueSize - 1)
            if (candidate == currentIndex) {
                candidate = (candidate + 1) % queueSize
            }
            return candidate
        }
        return when {
            currentIndex in 0 until (queueSize - 1) -> currentIndex + 1
            repeatMode == RepeatMode.ALL -> 0
            currentIndex < 0 -> 0
            else -> null
        }
    }

    fun previousIndex(
        queueSize: Int,
        currentIndex: Int,
        repeatMode: RepeatMode,
        isShuffle: Boolean,
        randomIndexProvider: (Int) -> Int = { size -> (0 until size).random() }
    ): Int? {
        if (queueSize <= 0) return null
        if (queueSize == 1) return 0
        if (isShuffle) {
            var candidate = randomIndexProvider(queueSize).coerceIn(0, queueSize - 1)
            if (candidate == currentIndex) {
                candidate = (candidate - 1 + queueSize) % queueSize
            }
            return candidate
        }
        return when {
            currentIndex > 0 -> currentIndex - 1
            repeatMode == RepeatMode.ALL -> queueSize - 1
            else -> 0
        }
    }
}

data class AudioPlayerState(
    val currentTrack: MediaItem? = null,
    val isPlaying: Boolean = false,
    val isPreparing: Boolean = false,
    val currentTime: Float = 0f,
    val duration: Float = 0f,
    val seekRevision: Long = 0L,
    val queue: List<MediaItem> = emptyList(),
    val volume: Float = 0.85f,
    val volumeBoostPercent: Int = 100,
    val playbackSpeed: Float = 1.0f,
    val repeatMode: RepeatMode = RepeatMode.ALL,
    val isShuffle: Boolean = false,
    val activePreset: EqualizerPreset = DEFAULT_EQUALIZER_PRESETS[0],
    val sleepTimerMinutes: Int? = null,
    val sleepTimerRemainingSeconds: Int? = null,
    val isFullPlayerOpen: Boolean = false,
    val currentTemplate: PlayerTemplate = PlayerTemplate.CYBER_NEON,
    val playbackError: String? = null
)

class AuraAudioPlayer(private val context: Context) {
    private val _state = MutableStateFlow(AudioPlayerState())
    val state: StateFlow<AudioPlayerState> = _state.asStateFlow()

    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    var onPersistLastTrack: ((String?, Float) -> Unit)? = null
    var isSmartIntroSkipEnabled: (() -> Boolean)? = null
    var isManualIntroActiveWhenGlobalOff: (() -> Boolean)? = null
    var getIntroConfidence: ((MediaItem) -> Float)? = null
    var getIntroFingerprintFresh: ((MediaItem) -> Boolean)? = null
    var onAnalyzeIntroRequested: ((MediaItem) -> Unit)? = null
    var onTrackStartedPlaying: ((MediaItem) -> Unit)? = null
    var onTrackPlayCountThresholdReached: ((MediaItem) -> Unit)? = null

    companion object {
        /**
         * Meaningful playback duration threshold before incrementing a song's play count.
         * Prevents brief accidental taps from inflating Most Played sorting.
         */
        fun computePlayCountThresholdMs(totalDurationMs: Long): Long {
            val safeTotal = totalDurationMs.coerceAtLeast(1_000L)
            return if (safeTotal < 15_000L) {
                (safeTotal / 2L).coerceAtLeast(3_000L)
            } else {
                (safeTotal / 3L).coerceIn(10_000L, 30_000L)
            }
        }
    }

    private var mediaPlayer: MediaPlayer? = null
    private var audioEqualizer: Equalizer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var progressJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var pausedByTransientFocusLoss: Boolean = false
    private var isDucked: Boolean = false
    private var playGeneration: Long = 0L
    private var isPlayerPrepared: Boolean = false
    private var pendingSeekMs: Long = -1L
    private var lastPersistedAtMs: Long = 0L
    private var lastPersistedTrackId: String? = null
    private var sessionPlayedMs: Long = 0L
    private var playCountRecordedForSession: Boolean = false
    private var lastTickAtMs: Long = 0L

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedByTransientFocusLoss = false
                isDucked = false
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (_state.value.isPlaying) {
                    pausedByTransientFocusLoss = true
                    pause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                isDucked = true
                applyVolume()
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                isDucked = false
                applyVolume()
                if (pausedByTransientFocusLoss) {
                    pausedByTransientFocusLoss = false
                    resume()
                }
            }
        }
    }

    init {
        startProgressTracking()
    }

    private fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return true
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener(focusChangeListener)
                    .build()
                audioFocusRequest = request
                am.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    focusChangeListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
        } catch (e: Exception) {
            Log.w("AuraAudioPlayer", "Audio focus request warning: ${e.message}")
            true
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(focusChangeListener)
            }
        } catch (_: Exception) {}
    }

    private fun persistLastTrack(force: Boolean = false) {
        val track = _state.value.currentTrack
        val posSec = _state.value.currentTime.coerceAtLeast(0f)
        val now = System.currentTimeMillis()
        if (!force && track?.id == lastPersistedTrackId && now - lastPersistedAtMs < 5_000L) {
            return
        }
        lastPersistedTrackId = track?.id
        lastPersistedAtMs = now
        onPersistLastTrack?.invoke(track?.id, posSec)
    }

    /**
     * Restores the previously played track metadata paused on cold launch without auto-playing
     * or disturbing an already active track.
     */
    fun restoreLastTrack(track: MediaItem, positionSec: Float, queue: List<MediaItem>) {
        if (_state.value.currentTrack != null) return
        val maxDur = track.duration.coerceAtLeast(1L).toFloat()
        val clampedPos = positionSec.coerceIn(0f, maxDur)
        val resolvedQueue = if (queue.any { it.id == track.id }) queue else listOf(track) + queue
        _state.update {
            it.copy(
                currentTrack = track,
                queue = resolvedQueue,
                isPlaying = false,
                isPreparing = false,
                currentTime = clampedPos,
                duration = maxDur,
                playbackError = null
            )
        }
        lastPersistedTrackId = track.id
    }

    private fun startProgressTracking() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val snapshot = _state.value
                if (snapshot.isPlaying && isPlayerPrepared) {
                    val mp = mediaPlayer
                    if (mp != null) {
                        try {
                            if (mp.isPlaying) {
                                val currentSec = mp.currentPosition / 1000f
                                val totalSec = (mp.duration / 1000f).coerceAtLeast(1f)
                                _state.update {
                                    it.copy(currentTime = currentSec, duration = totalSec)
                                }
                                val nowTick = System.currentTimeMillis()
                                if (lastTickAtMs > 0L) {
                                    val delta = (nowTick - lastTickAtMs).coerceIn(0L, 1_000L)
                                    sessionPlayedMs += delta
                                    val activeTrack = snapshot.currentTrack
                                    if (activeTrack != null && !playCountRecordedForSession && activeTrack.type == "audio") {
                                        val totalMs = (totalSec * 1000f).toLong().coerceAtLeast(1_000L)
                                        val thresholdMs = computePlayCountThresholdMs(totalMs)
                                        if (sessionPlayedMs >= thresholdMs) {
                                            playCountRecordedForSession = true
                                            onTrackPlayCountThresholdReached?.invoke(activeTrack)
                                        }
                                    }
                                }
                                lastTickAtMs = nowTick
                                persistLastTrack(force = false)
                            } else {
                                lastTickAtMs = 0L
                            }
                        } catch (_: IllegalStateException) {
                            lastTickAtMs = 0L
                        }
                    }
                } else {
                    lastTickAtMs = 0L
                }
                delay(250)
            }
        }
    }

    fun playTrack(track: MediaItem, newQueue: List<MediaItem>? = null, startPosSec: Float = 0f) {
        if (newQueue != null) {
            _state.update { it.copy(queue = newQueue) }
        } else if (!_state.value.queue.any { it.id == track.id }) {
            _state.update { it.copy(queue = it.queue + track) }
        }

        val generation = ++playGeneration
        isPlayerPrepared = false
        sessionPlayedMs = 0L
        playCountRecordedForSession = false
        lastTickAtMs = 0L

        val smartIntroOn = isSmartIntroSkipEnabled?.invoke() ?: true
        val manualWhenGlobalOff = isManualIntroActiveWhenGlobalOff?.invoke() ?: true
        val effectiveStartSec = if (startPosSec <= 0.05f && track.type == "audio") {
            val durMs = track.duration.coerceAtLeast(0L) * 1000L
            val isFresh = getIntroFingerprintFresh?.invoke(track) ?: (track.introDetectedStartMs >= 0L)
            val confidence = getIntroConfidence?.invoke(track) ?: if (track.introDetectedStartMs >= 0L) 0.8f else 0f
            val resolvedMs = SmartIntroSkipEngine.resolvePlaybackStartMs(
                detectedVocalStartMs = track.introDetectedStartMs,
                manualStartMs = track.introManualStartMs,
                disabledForSong = track.introSkipDisabled,
                durationMs = durMs,
                globalAutoEnabled = smartIntroOn,
                manualActiveWhenGlobalOff = manualWhenGlobalOff,
                confidence = confidence,
                isFresh = isFresh
            )
            if (smartIntroOn &&
                (!isFresh || track.introDetectedStartMs < 0L) &&
                track.introManualStartMs < 0L &&
                !track.introSkipDisabled
            ) {
                // Analyze asynchronously on background thread so playback starts with zero delay
                onAnalyzeIntroRequested?.invoke(track)
            }
            resolvedMs / 1000f
        } else {
            startPosSec.coerceAtLeast(0f)
        }

        val clampedStartSec = effectiveStartSec.coerceAtLeast(0f)
        pendingSeekMs = if (clampedStartSec > 0.25f) (clampedStartSec * 1000f).toLong() else -1L
        pausedByTransientFocusLoss = false

        _state.update {
            it.copy(
                currentTrack = track,
                isPlaying = true,
                isPreparing = true,
                currentTime = clampedStartSec,
                duration = track.duration.coerceAtLeast(1L).toFloat(),
                playbackError = null
            )
        }
        persistLastTrack(force = true)
        if (track.type == "audio") {
            onTrackStartedPlaying?.invoke(track)
        }

        try {
            releaseEqualizer()
            mediaPlayer?.let { old ->
                runCatching { old.reset() }
                runCatching { old.release() }
            }
            mediaPlayer = null

            requestAudioFocus()
            val uri = Uri.parse(track.uri)
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            runCatching {
                mp.setWakeMode(context.applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
            }
            mp.setDataSource(context, uri)
            mp.setOnErrorListener { failedPlayer, what, extra ->
                if (generation != playGeneration || failedPlayer !== mediaPlayer) return@setOnErrorListener true
                Log.w("AuraAudioPlayer", "Audio error: what=$what extra=$extra")
                isPlayerPrepared = false
                pendingSeekMs = -1L
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isPreparing = false,
                        playbackError = "Unable to play this audio file."
                    )
                }
                true
            }
            mp.setOnCompletionListener { completedPlayer ->
                if (generation != playGeneration || completedPlayer !== mediaPlayer) return@setOnCompletionListener
                handleTrackEnded()
            }
            mp.setOnPreparedListener { prepared ->
                if (generation != playGeneration || prepared !== mediaPlayer) {
                    runCatching { prepared.release() }
                    return@setOnPreparedListener
                }
                isPlayerPrepared = true
                attachEqualizer(prepared.audioSessionId)
                applyVolume()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && _state.value.playbackSpeed != 1.0f) {
                    try {
                        prepared.playbackParams = prepared.playbackParams.setSpeed(_state.value.playbackSpeed)
                    } catch (_: Exception) {}
                }
                val seekTarget = pendingSeekMs
                pendingSeekMs = -1L
                if (seekTarget > 0L) {
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            prepared.seekTo(seekTarget, MediaPlayer.SEEK_CLOSEST)
                        } else {
                            prepared.seekTo(seekTarget.toInt())
                        }
                    }
                }
                val shouldStart = _state.value.isPlaying
                if (shouldStart) {
                    runCatching { prepared.start() }
                        .onFailure { err ->
                            Log.e("AuraAudioPlayer", "Start failed for ${track.name}: ${err.message}", err)
                            _state.update {
                                it.copy(
                                    isPlaying = false,
                                    isPreparing = false,
                                    playbackError = "Could not start playback: ${track.name}"
                                )
                            }
                            return@setOnPreparedListener
                        }
                }
                val realDur = (prepared.duration / 1000f)
                    .coerceAtLeast(track.duration.coerceAtLeast(1L).toFloat())
                _state.update {
                    it.copy(
                        isPlaying = shouldStart,
                        isPreparing = false,
                        duration = realDur,
                        seekRevision = it.seekRevision + 1L,
                        playbackError = null
                    )
                }
                if (shouldStart) {
                    MediaPlaybackService.ensureStarted(context)
                }
            }
            mediaPlayer = mp
            // Kick off foreground service immediately while still in user-interaction context
            MediaPlaybackService.ensureStarted(context)
            mp.prepareAsync()
        } catch (e: Exception) {
            Log.e("AuraAudioPlayer", "Failed to play ${track.name}: ${e.message}", e)
            isPlayerPrepared = false
            pendingSeekMs = -1L
            mediaPlayer?.release()
            mediaPlayer = null
            _state.update {
                it.copy(
                    isPlaying = false,
                    isPreparing = false,
                    playbackError = "Could not open audio file: ${track.name}"
                )
            }
        }
    }

    /**
     * Inserts [track] immediately after the currently playing track in the queue,
     * or starts playing it if nothing is currently queued.
     */
    fun playNext(track: MediaItem) {
        val current = _state.value.currentTrack
        if (current == null) {
            playTrack(track, listOf(track))
            return
        }
        val filtered = _state.value.queue.filterNot { it.id == track.id }.toMutableList()
        val currentIdx = filtered.indexOfFirst { it.id == current.id }
        val insertIdx = if (currentIdx >= 0) (currentIdx + 1).coerceAtMost(filtered.size) else 0
        filtered.add(insertIdx, track)
        _state.update { it.copy(queue = filtered) }
    }

    fun updateTrackMetadata(updated: MediaItem) {
        _state.update { state ->
            val updatedCurrent = if (state.currentTrack?.id == updated.id) updated else state.currentTrack
            val updatedQueue = state.queue.map { if (it.id == updated.id) updated else it }
            state.copy(currentTrack = updatedCurrent, queue = updatedQueue)
        }
    }

    /**
     * Safely removes a deleted track from the queue; if it was playing, stops playback cleanly.
     */
    fun removeTrackFromQueue(trackId: String) {
        val current = _state.value.currentTrack
        val remaining = _state.value.queue.filterNot { it.id == trackId }
        if (current?.id == trackId) {
            playGeneration++
            isPlayerPrepared = false
            pendingSeekMs = -1L
            try {
                mediaPlayer?.stop()
                mediaPlayer?.release()
            } catch (_: Exception) {}
            mediaPlayer = null
            abandonAudioFocus()
            _state.update {
                it.copy(
                    currentTrack = null,
                    isPlaying = false,
                    isPreparing = false,
                    currentTime = 0f,
                    duration = 0f,
                    queue = remaining
                )
            }
            persistLastTrack(force = true)
        } else {
            _state.update { it.copy(queue = remaining) }
        }
    }

    fun togglePlay() {
        val current = _state.value.currentTrack
        if (current == null && _state.value.queue.isNotEmpty()) {
            playTrack(_state.value.queue[0])
            return
        }
        if (current != null && mediaPlayer == null) {
            playTrack(current, startPosSec = _state.value.currentTime)
            return
        }
        val nextPlay = !_state.value.isPlaying
        _state.update { it.copy(isPlaying = nextPlay) }
        if (!isPlayerPrepared) {
            if (nextPlay) {
                requestAudioFocus()
                MediaPlaybackService.ensureStarted(context)
            } else {
                persistLastTrack(force = true)
            }
            return
        }
        try {
            if (nextPlay) {
                requestAudioFocus()
                mediaPlayer?.start()
                MediaPlaybackService.ensureStarted(context)
            } else {
                mediaPlayer?.pause()
                persistLastTrack(force = true)
            }
        } catch (e: Exception) {
            Log.w("AuraAudioPlayer", "togglePlay failed: ${e.message}")
            _state.update { it.copy(isPlaying = false) }
        }
    }

    fun pause() {
        _state.update { it.copy(isPlaying = false) }
        if (isPlayerPrepared) {
            try { mediaPlayer?.pause() } catch (_: Exception) {}
        }
        persistLastTrack(force = true)
    }

    fun resume() {
        val current = _state.value.currentTrack
        if (mediaPlayer == null && current != null) {
            playTrack(current, startPosSec = _state.value.currentTime)
            return
        }
        requestAudioFocus()
        _state.update { it.copy(isPlaying = true) }
        if (isPlayerPrepared) {
            try { mediaPlayer?.start() } catch (_: Exception) {}
        }
        MediaPlaybackService.ensureStarted(context)
    }

    fun nextTrack() {
        val q = _state.value.queue
        if (q.isEmpty()) return
        val currentIdx = q.indexOfFirst { it.id == _state.value.currentTrack?.id }
        val nextIdx = PlaybackQueueNavigator.nextIndex(
            queueSize = q.size,
            currentIndex = currentIdx,
            repeatMode = _state.value.repeatMode,
            isShuffle = _state.value.isShuffle
        )
        if (nextIdx == null) {
            pause()
            return
        }
        playTrack(q[nextIdx])
    }

    fun prevTrack() {
        val q = _state.value.queue
        if (q.isEmpty()) return
        if (q.size == 1) {
            seekTo(0f)
            return
        }
        val currentIdx = q.indexOfFirst { it.id == _state.value.currentTrack?.id }
        val prevIdx = PlaybackQueueNavigator.previousIndex(
            queueSize = q.size,
            currentIndex = currentIdx,
            repeatMode = _state.value.repeatMode,
            isShuffle = _state.value.isShuffle
        ) ?: return
        if (prevIdx == currentIdx) {
            seekTo(0f)
        } else {
            playTrack(q[prevIdx])
        }
    }

    fun seekTo(seconds: Float) {
        val maxSec = _state.value.duration.coerceAtLeast(1f)
        val target = seconds.coerceIn(0f, maxSec)
        val targetMs = (target * 1000f).toLong().coerceAtLeast(0L)
        _state.update {
            it.copy(
                currentTime = target,
                seekRevision = it.seekRevision + 1L
            )
        }
        if (isPlayerPrepared) {
            pendingSeekMs = -1L
            try {
                val mp = mediaPlayer
                if (mp != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        mp.seekTo(targetMs, MediaPlayer.SEEK_CLOSEST)
                    } else {
                        mp.seekTo(targetMs.toInt())
                    }
                }
            } catch (_: Exception) {}
        } else {
            pendingSeekMs = targetMs
        }
        persistLastTrack(force = true)
    }

    fun setVolume(vol: Float) {
        val clamped = vol.coerceIn(0f, 1f)
        _state.update { it.copy(volume = clamped) }
        applyVolume()
    }

    /**
     * Raises device media stream volume by 2 steps (or internal gain fallback) and returns percentage 0..100.
     */
    fun volumeUp(): Int {
        val am = audioManager
        if (am != null) {
            try {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val step = (max / 8).coerceAtLeast(1)
                val next = (am.getStreamVolume(AudioManager.STREAM_MUSIC) + step).coerceAtMost(max)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, next, AudioManager.FLAG_SHOW_UI)
                val ratio = next.toFloat() / max.toFloat()
                if (_state.value.volume < 0.85f) setVolume(0.85f)
                return (ratio * 100).toInt()
            } catch (e: Exception) {
                Log.w("AuraAudioPlayer", "System volumeUp fallback: ${e.message}")
            }
        }
        val nextInternal = (_state.value.volume + 0.15f).coerceIn(0f, 1f)
        setVolume(nextInternal)
        return (nextInternal * 100).toInt()
    }

    /**
     * Lowers device media stream volume by 2 steps (or internal gain fallback) and returns percentage 0..100.
     */
    fun volumeDown(): Int {
        val am = audioManager
        if (am != null) {
            try {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val step = (max / 8).coerceAtLeast(1)
                val next = (am.getStreamVolume(AudioManager.STREAM_MUSIC) - step).coerceAtLeast(0)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, next, AudioManager.FLAG_SHOW_UI)
                val ratio = next.toFloat() / max.toFloat()
                return (ratio * 100).toInt()
            } catch (e: Exception) {
                Log.w("AuraAudioPlayer", "System volumeDown fallback: ${e.message}")
            }
        }
        val nextInternal = (_state.value.volume - 0.15f).coerceIn(0f, 1f)
        setVolume(nextInternal)
        return (nextInternal * 100).toInt()
    }

    fun setVolumeBoost(percent: Int) {
        _state.update { it.copy(volumeBoostPercent = percent) }
        applyVolume()
    }

    private fun applyVolume() {
        try {
            val boost = _state.value.volumeBoostPercent / 100f
            val baseVol = (_state.value.volume * boost).coerceIn(0f, 1f)
            val finalVol = if (isDucked) (baseVol * 0.25f).coerceIn(0.05f, 1f) else baseVol
            mediaPlayer?.setVolume(finalVol, finalVol)
        } catch (_: Exception) {}
    }

    fun setPlaybackSpeed(speed: Float) {
        _state.update { it.copy(playbackSpeed = speed) }
        if (!isPlayerPrepared) return
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                mediaPlayer?.let {
                    it.playbackParams = it.playbackParams.setSpeed(speed)
                }
            }
        } catch (_: Exception) {}
    }

    fun cycleRepeat() {
        val next = when (_state.value.repeatMode) {
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
            RepeatMode.OFF -> RepeatMode.ALL
        }
        _state.update { it.copy(repeatMode = next) }
    }

    fun toggleShuffle() {
        _state.update { it.copy(isShuffle = !it.isShuffle) }
    }

    fun setTemplate(template: PlayerTemplate) {
        _state.update { it.copy(currentTemplate = template) }
    }

    fun setFullPlayerOpen(isOpen: Boolean) {
        _state.update { it.copy(isFullPlayerOpen = isOpen) }
    }

    fun setEqualizerPreset(preset: EqualizerPreset) {
        _state.update { it.copy(activePreset = preset) }
        applyEqualizerPreset(preset)
    }

    private fun attachEqualizer(audioSessionId: Int) {
        runCatching {
            val eq = Equalizer(0, audioSessionId)
            audioEqualizer = eq
            applyEqualizerPreset(_state.value.activePreset)
        }
    }

    private fun applyEqualizerPreset(preset: EqualizerPreset) {
        val eq = audioEqualizer ?: return
        runCatching {
            eq.enabled = true
            val bands = eq.numberOfBands.toInt().coerceAtLeast(0)
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            for (band in 0 until bands) {
                val gainDb = preset.gains.getOrElse(band) { preset.gains.lastOrNull() ?: 0 }
                val mb = (gainDb * 100).coerceIn(minMb, maxMb).toShort()
                eq.setBandLevel(band.toShort(), mb)
            }
        }
    }

    private fun releaseEqualizer() {
        runCatching { audioEqualizer?.release() }
        audioEqualizer = null
    }

    fun setSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == null) {
            _state.update { it.copy(sleepTimerMinutes = null, sleepTimerRemainingSeconds = null) }
            return
        }
        val totalSecs = minutes * 60
        _state.update {
            it.copy(sleepTimerMinutes = minutes, sleepTimerRemainingSeconds = totalSecs)
        }
        sleepTimerJob = scope.launch {
            var remaining = totalSecs
            while (remaining > 0 && isActive) {
                delay(1000)
                remaining--
                _state.update { it.copy(sleepTimerRemainingSeconds = remaining) }
                if (remaining <= 15) {
                    val fadeRatio = (remaining / 15f).coerceIn(0f, 1f)
                    val baseVol = _state.value.volume
                    try {
                        mediaPlayer?.setVolume(baseVol * fadeRatio, baseVol * fadeRatio)
                    } catch (_: Exception) {}
                }
            }
            pause()
            applyVolume()
            _state.update { it.copy(sleepTimerMinutes = null, sleepTimerRemainingSeconds = null) }
        }
    }

    private fun handleTrackEnded() {
        if (_state.value.repeatMode == RepeatMode.ONE) {
            seekTo(0f)
            resume()
        } else {
            nextTrack()
        }
    }

    fun release() {
        playGeneration++
        isPlayerPrepared = false
        pendingSeekMs = -1L
        persistLastTrack(force = true)
        progressJob?.cancel()
        sleepTimerJob?.cancel()
        abandonAudioFocus()
        releaseEqualizer()
        mediaPlayer?.release()
        mediaPlayer = null
    }
}
