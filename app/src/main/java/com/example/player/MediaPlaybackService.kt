package com.example.player

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.AuraApplication
import com.example.MainActivity
import com.example.R
import com.example.data.model.MediaItem
import com.example.util.AudioArtworkLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Unified Android MediaSession + MediaStyle Foreground Playback Service.
 *
 * Uses the single AuraApplication.audioPlayer instance (no duplicate players or services).
 * Provides lockscreen, Quick Settings, notification shade, and headset/Bluetooth controls:
 *   - Previous Song
 *   - Play / Pause
 *   - Next Song
 *   - Scrub / Seek via MediaSession
 *
 * Note: Playback continues smoothly when Aura Player's Activity is in the background,
 * until stopped by the user or Force Stopped by Android OS.
 */
class MediaPlaybackService : Service() {

    private val audioPlayer: AuraAudioPlayer
        get() = (application as AuraApplication).audioPlayer

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var notificationManager: NotificationManager? = null
    private var mediaSession: MediaSession? = null
    private var isForegroundActive: Boolean = false
    private var lastLoadedArtworkUri: String? = null
    private var cachedArtworkBitmap: Bitmap? = null
    private var artworkLoadJob: Job? = null
    private var fallbackArtBitmap: Bitmap? = null
    private var noisyReceiverRegistered: Boolean = false

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && audioPlayer.state.value.isPlaying) {
                audioPlayer.pause()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        ensureNotificationChannel()
        initMediaSession()
        registerNoisyReceiver()
        observePlayerState()
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        runCatching {
            ContextCompat.registerReceiver(
                this,
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            noisyReceiverRegistered = true
        }
    }

    private fun initMediaSession() {
        val session = MediaSession(this, "AuraPlayerMediaSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    audioPlayer.resume()
                }

                override fun onPause() {
                    audioPlayer.pause()
                }

                override fun onSkipToNext() {
                    audioPlayer.nextTrack()
                }

                override fun onSkipToPrevious() {
                    audioPlayer.prevTrack()
                }

                override fun onSeekTo(pos: Long) {
                    audioPlayer.seekTo(pos / 1000f)
                }

                override fun onStop() {
                    audioPlayer.pause()
                    stopPlaybackNotification()
                }

                override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                    val keyEvent: KeyEvent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                    }
                    if (keyEvent != null && keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                        return handleMediaKeyCode(keyEvent.keyCode)
                    }
                    return super.onMediaButtonEvent(mediaButtonIntent)
                }
            })
            isActive = true
        }
        mediaSession = session
    }

    private fun handleMediaKeyCode(keyCode: Int): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                audioPlayer.resume()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                audioPlayer.pause()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK -> {
                audioPlayer.togglePlay()
                true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                audioPlayer.nextTrack()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                audioPlayer.prevTrack()
                true
            }
            KeyEvent.KEYCODE_MEDIA_STOP -> {
                audioPlayer.pause()
                stopPlaybackNotification()
                true
            }
            else -> false
        }
    }

    private fun observePlayerState() {
        // Observe track & play/pause transitions to update notification & artwork without blocking
        serviceScope.launch {
            audioPlayer.state
                .map { Triple(it.currentTrack, it.isPlaying, it.duration) }
                .distinctUntilChanged()
                .collect { (track, isPlaying, durationSec) ->
                    if (track == null) {
                        stopPlaybackNotification()
                        return@collect
                    }

                    val trackChanged = track.uri != lastLoadedArtworkUri
                    if (trackChanged) {
                        lastLoadedArtworkUri = track.uri
                        // Show cached memory art immediately on frame 1 (or fallback) so notification updates instantaneously
                        cachedArtworkBitmap = AudioArtworkLoader.peekCachedAlbumArt(track.uri, 512)
                            ?: AudioArtworkLoader.peekCachedAlbumArt(track.uri, 256)
                        artworkLoadJob?.cancel()
                        val requestedUri = track.uri
                        artworkLoadJob = serviceScope.launch {
                            val loaded = AudioArtworkLoader.loadAlbumArt(
                                context = applicationContext,
                                uriString = requestedUri,
                                targetSizePx = 512
                            )
                            val latest = audioPlayer.state.value
                            val latestTrack = latest.currentTrack
                            if (lastLoadedArtworkUri == requestedUri && latestTrack != null && latestTrack.uri == requestedUri) {
                                if (loaded != null && loaded !== cachedArtworkBitmap) {
                                    cachedArtworkBitmap = loaded
                                    val posMs = (latest.currentTime * 1000f).toLong().coerceAtLeast(0L)
                                    updateMediaSessionState(latestTrack, latest.isPlaying, posMs, latest.duration)
                                    postOrUpdateNotification(latestTrack, latest.isPlaying)
                                }
                            }
                        }
                    }

                    val currentPosMs = (audioPlayer.state.value.currentTime * 1000f).toLong().coerceAtLeast(0L)
                    updateMediaSessionState(track, isPlaying, currentPosMs, durationSec)
                    postOrUpdateNotification(track, isPlaying)
                }
        }

        // Keep MediaSession playback position & speed synced immediately on seek and periodically for Android 13/14 media scrub bar
        serviceScope.launch {
            audioPlayer.state
                .map {
                    listOf(
                        (it.currentTime / 1f).toInt(),
                        it.isPlaying,
                        it.seekRevision,
                        it.playbackSpeed
                    )
                }
                .distinctUntilChanged()
                .collect {
                    val s = audioPlayer.state.value
                    if (s.currentTrack == null) return@collect
                    updatePlaybackStateOnly(
                        isPlaying = s.isPlaying,
                        positionMs = (s.currentTime * 1000f).toLong().coerceAtLeast(0L),
                        playbackSpeed = s.playbackSpeed
                    )
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_PLAY_PAUSE -> {
                audioPlayer.togglePlay()
            }
            ACTION_NEXT -> {
                audioPlayer.nextTrack()
            }
            ACTION_PREVIOUS -> {
                audioPlayer.prevTrack()
            }
            ACTION_STOP -> {
                audioPlayer.pause()
                stopPlaybackNotification()
                return START_NOT_STICKY
            }
            Intent.ACTION_MEDIA_BUTTON -> {
                val keyEvent: KeyEvent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                }
                if (keyEvent != null && keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                    handleMediaKeyCode(keyEvent.keyCode)
                }
            }
        }

        // Always fulfill startForegroundService contract promptly & keep lockscreen/notification in sync
        val state = audioPlayer.state.value
        val track = state.currentTrack
        if (track != null) {
            val posMs = (state.currentTime * 1000f).toLong().coerceAtLeast(0L)
            updateMediaSessionState(
                track = track,
                isPlaying = state.isPlaying,
                positionMs = posMs,
                durationSec = state.duration
            )
            val mustPromoteForeground = !isForegroundActive && (
                action == ACTION_SYNC_PLAYBACK ||
                    action == ACTION_PLAY_PAUSE ||
                    action == ACTION_NEXT ||
                    action == ACTION_PREVIOUS ||
                    action == null
                )
            postOrUpdateNotification(
                track = track,
                isPlaying = state.isPlaying,
                forceForeground = mustPromoteForeground
            )
            // If user paused from a background notification PendingIntent, detach after fulfilling FGS start
            if (mustPromoteForeground && !state.isPlaying && isForegroundActive) {
                runCatching {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                    isForegroundActive = false
                    isForegroundRunning = false
                }
            }
        } else {
            stopPlaybackNotification()
        }
        return START_NOT_STICKY
    }

    private fun updateMediaSessionState(
        track: MediaItem,
        isPlaying: Boolean,
        positionMs: Long,
        durationSec: Float
    ) {
        val session = mediaSession ?: return
        val art = cachedArtworkBitmap ?: getFallbackArtBitmap()
        val durationMs = (durationSec.coerceAtLeast(track.duration.toFloat()) * 1000f).toLong().coerceAtLeast(0L)

        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, track.id)
            .putString(MediaMetadata.METADATA_KEY_TITLE, track.name)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artist?.takeIf { it.isNotBlank() } ?: "Unknown Artist")
            .putString(MediaMetadata.METADATA_KEY_ALBUM, track.album?.takeIf { it.isNotBlank() } ?: track.folder)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
            .apply {
                if (art != null) {
                    putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
                    putBitmap(MediaMetadata.METADATA_KEY_ART, art)
                }
            }
            .build()
        session.setMetadata(metadata)
        updatePlaybackStateOnly(
            isPlaying = isPlaying,
            positionMs = positionMs,
            playbackSpeed = audioPlayer.state.value.playbackSpeed
        )
    }

    private fun updatePlaybackStateOnly(
        isPlaying: Boolean,
        positionMs: Long,
        playbackSpeed: Float
    ) {
        val session = mediaSession ?: return
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP

        val playbackState = PlaybackState.Builder()
            .setActions(actions)
            .setState(
                if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                positionMs,
                if (isPlaying) playbackSpeed else 0f,
                SystemClock.elapsedRealtime()
            )
            .build()
        session.setPlaybackState(playbackState)
    }

    private fun postOrUpdateNotification(
        track: MediaItem,
        isPlaying: Boolean,
        forceForeground: Boolean = false
    ) {
        val notification = buildMediaStyleNotification(track, isPlaying)
        try {
            if (isPlaying || forceForeground) {
                val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
                isForegroundActive = true
                isForegroundRunning = true
            } else {
                if (isForegroundActive) {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                    isForegroundActive = false
                    isForegroundRunning = false
                }
                notificationManager?.notify(NOTIFICATION_ID, notification)
            }
        } catch (se: SecurityException) {
            Log.w(TAG, "Media notification foreground security warning: ${se.message}")
            isForegroundActive = false
            isForegroundRunning = false
            runCatching { notificationManager?.notify(NOTIFICATION_ID, notification) }
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                Log.w(TAG, "Foreground promotion blocked from background: ${e.message}")
            } else {
                Log.w(TAG, "Media notification update warning: ${e.message}")
            }
            isForegroundActive = false
            isForegroundRunning = false
            runCatching { notificationManager?.notify(NOTIFICATION_ID, notification) }
        }
    }

    private fun buildMediaStyleNotification(track: MediaItem, isPlaying: Boolean): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_FULL_PLAYER, true)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_PLAYER,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevPendingIntent = serviceActionPendingIntent(ACTION_PREVIOUS, REQ_PREV, useForegroundService = true)
        val playPausePendingIntent = serviceActionPendingIntent(ACTION_PLAY_PAUSE, REQ_PLAY_PAUSE, useForegroundService = true)
        val nextPendingIntent = serviceActionPendingIntent(ACTION_NEXT, REQ_NEXT, useForegroundService = true)
        val stopPendingIntent = serviceActionPendingIntent(ACTION_STOP, REQ_STOP, useForegroundService = false)

        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            "Previous",
            prevPendingIntent
        ).build()

        val playPauseAction = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            ),
            if (isPlaying) "Pause" else "Play",
            playPausePendingIntent
        ).build()

        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            "Next",
            nextPendingIntent
        ).build()

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
            .apply {
                mediaSession?.sessionToken?.let { setMediaSession(it) }
            }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val artwork = cachedArtworkBitmap ?: getFallbackArtBitmap()

        return builder
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(track.name)
            .setContentText(track.artist?.takeIf { it.isNotBlank() } ?: "Unknown Artist")
            .setSubText(track.album?.takeIf { it.isNotBlank() && it != "Unknown Album" } ?: "Aura Player")
            .setLargeIcon(artwork)
            .setContentIntent(contentPendingIntent)
            .setDeleteIntent(stopPendingIntent)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .setStyle(mediaStyle)
            .build()
    }

    private fun serviceActionPendingIntent(
        action: String,
        requestCode: Int,
        useForegroundService: Boolean
    ): PendingIntent {
        val intent = Intent(this, MediaPlaybackService::class.java).apply {
            this.action = action
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return if (useForegroundService && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(this, requestCode, intent, flags)
        } else {
            PendingIntent.getService(this, requestCode, intent, flags)
        }
    }

    private fun getFallbackArtBitmap(): Bitmap? {
        fallbackArtBitmap?.let { return it }
        return try {
            val drawable = ContextCompat.getDrawable(this, R.mipmap.ic_launcher) ?: return null
            val size = 192
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            fallbackArtBitmap = bmp
            bmp
        } catch (_: Exception) {
            null
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Aura Music Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Media playback controls (Previous, Play/Pause, Next) for Aura Player."
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notificationManager?.createNotificationChannel(channel)
        }
    }

    private fun stopPlaybackNotification() {
        try {
            if (isForegroundActive) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                isForegroundActive = false
                isForegroundRunning = false
            }
            notificationManager?.cancel(NOTIFICATION_ID)
        } catch (_: Exception) {}
        stopSelf()
    }

    override fun onDestroy() {
        isServiceRunning = false
        isForegroundRunning = false
        artworkLoadJob?.cancel()
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
        serviceScope.cancel()
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "MediaPlaybackService"
        const val CHANNEL_ID = "aura_media_playback_channel"
        const val NOTIFICATION_ID = 4301

        const val ACTION_SYNC_PLAYBACK = "com.example.player.ACTION_SYNC_PLAYBACK"
        const val ACTION_PREVIOUS = "com.example.player.ACTION_PREVIOUS"
        const val ACTION_PLAY_PAUSE = "com.example.player.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.player.ACTION_NEXT"
        const val ACTION_STOP = "com.example.player.ACTION_STOP"
        const val EXTRA_OPEN_FULL_PLAYER = "extra_open_full_player"

        private const val REQ_OPEN_PLAYER = 2001
        private const val REQ_PREV = 2002
        private const val REQ_PLAY_PAUSE = 2003
        private const val REQ_NEXT = 2004
        private const val REQ_STOP = 2005

        @Volatile
        var isServiceRunning: Boolean = false
            private set

        @Volatile
        var isForegroundRunning: Boolean = false
            private set

        /**
         * Safely ensures the single MediaPlaybackService is running and promoted to foreground
         * when actively playing. Never creates duplicate services; handles Android 12+ background
         * FGS restrictions gracefully.
         */
        fun ensureStarted(context: Context) {
            if (isServiceRunning && isForegroundRunning) return
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, MediaPlaybackService::class.java).apply {
                action = ACTION_SYNC_PLAYBACK
            }
            try {
                ContextCompat.startForegroundService(appCtx, intent)
            } catch (e: Exception) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    e is ForegroundServiceStartNotAllowedException
                ) {
                    Log.w(TAG, "Cannot promote MediaPlaybackService from background: ${e.message}")
                } else {
                    Log.w(TAG, "Could not start MediaPlaybackService: ${e.message}")
                }
            }
        }
    }
}
