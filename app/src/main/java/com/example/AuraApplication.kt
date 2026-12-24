package com.example

import android.app.Application
import com.example.ai.GeminiAssistantEngine
import com.example.data.model.MediaItem
import com.example.data.preferences.AuraPreferencesManager
import com.example.data.repository.AuraRepository
import com.example.drive.AuraBackupManager
import com.example.drive.GoogleDriveClient
import com.example.player.AuraAudioPlayer
import com.example.player.SmartIntroCacheStore
import com.example.player.SmartIntroSkipEngine
import com.example.security.SecureCredentialStore
import com.example.voice.VoiceControlManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class AuraApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val analyzingTrackIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val analysisSemaphore = Semaphore(1)

    val introCacheStore: SmartIntroCacheStore by lazy {
        SmartIntroCacheStore(applicationContext)
    }

    val preferences: AuraPreferencesManager by lazy {
        AuraPreferencesManager(applicationContext)
    }

    val repository: AuraRepository by lazy {
        AuraRepository(applicationContext)
    }

    val audioPlayer: AuraAudioPlayer by lazy {
        AuraAudioPlayer(applicationContext).also { player ->
            player.onPersistLastTrack = { trackId, positionSec ->
                preferences.saveLastPlayback(trackId, positionSec)
            }
            player.isSmartIntroSkipEnabled = {
                preferences.settings.value.smartIntroSkipEnabled
            }
            player.isManualIntroActiveWhenGlobalOff = {
                preferences.settings.value.manualIntroActiveWhenGlobalOff
            }
            player.getIntroConfidence = { track ->
                val expectedFp = SmartIntroSkipEngine.fileFingerprint(track.size, track.duration)
                val cached = introCacheStore.get(track.id)
                when {
                    cached != null && cached.fingerprint == expectedFp -> cached.confidence
                    track.introDetectedStartMs >= 0L && cached == null -> 0.8f
                    else -> 0f
                }
            }
            player.getIntroFingerprintFresh = { track ->
                introCacheStore.isFreshForTrack(track)
            }
            player.onTrackStartedPlaying = { track ->
                appScope.launch {
                    val now = System.currentTimeMillis()
                    repository.recordTrackPlayed(track.id, now)
                    player.updateTrackMetadata(track.copy(lastPlayedAt = now))
                }
            }
            player.onTrackPlayCountThresholdReached = { track ->
                appScope.launch {
                    val now = System.currentTimeMillis()
                    repository.incrementPlayCount(track.id, now)
                    player.updateTrackMetadata(track.copy(playCount = track.playCount + 1, lastPlayedAt = now))
                }
            }
            player.onAnalyzeIntroRequested = { track ->
                enqueueTrackIntroAnalysis(track, force = false)
            }
        }
    }

    fun enqueueTrackIntroAnalysis(track: MediaItem, force: Boolean = false) {
        if (track.type != "audio") return
        val expectedFp = SmartIntroSkipEngine.fileFingerprint(track.size, track.duration)
        if (!force && (track.introManualStartMs >= 0L || !SmartIntroSkipEngine.needsReanalysis(track, introCacheStore.get(track.id)?.fingerprint))) {
            return
        }
        if (!analyzingTrackIds.add(track.id)) return
        appScope.launch {
            try {
                analysisSemaphore.withPermit {
                    val result = SmartIntroSkipEngine.analyzeTrack(applicationContext, track)
                    val safeStartMs = if (result.isConfidentSkip) result.detectedVocalStartMs else 0L
                    introCacheStore.put(track.id, expectedFp, result.copy(detectedVocalStartMs = safeStartMs))
                    repository.updateDetectedIntroStart(track.id, safeStartMs)
                    val latestTrack = repository.audioTracks.value.firstOrNull { it.id == track.id } ?: track
                    audioPlayer.updateTrackMetadata(latestTrack.copy(introDetectedStartMs = safeStartMs))
                }
            } finally {
                analyzingTrackIds.remove(track.id)
            }
        }
    }

    val voiceControlManager: VoiceControlManager by lazy {
        VoiceControlManager(
            context = applicationContext,
            repository = repository,
            audioPlayer = audioPlayer
        )
    }

    val credentialStore: SecureCredentialStore by lazy {
        SecureCredentialStore(applicationContext)
    }

    val googleDriveClient: GoogleDriveClient by lazy {
        GoogleDriveClient(
            context = applicationContext,
            credentialStore = credentialStore
        )
    }

    val backupManager: AuraBackupManager by lazy {
        AuraBackupManager(
            context = applicationContext,
            preferences = preferences
        )
    }

    val geminiAssistantEngine: GeminiAssistantEngine by lazy {
        GeminiAssistantEngine(
            context = applicationContext,
            repository = repository,
            audioPlayer = audioPlayer,
            credentialStore = credentialStore
        )
    }

    override fun onCreate() {
        super.onCreate()
        // Touch repository early so Room starts emitting cached songs immediately on cold launch
        repository

        // Proactively analyze un-analyzed or changed audio tracks in the background ONLY when
        // Smart Intro Skip is enabled (100% offline, non-blocking, single worker).
        appScope.launch {
            delay(2_500L) // Keep cold app startup completely snappy
            combine(
                preferences.settings.map { it.smartIntroSkipEnabled }.distinctUntilChanged(),
                repository.audioTracks
            ) { enabled, tracks -> enabled to tracks }
                .collect { (enabled, tracks) ->
                    if (!enabled) return@collect
                    for (track in tracks) {
                        if (!preferences.settings.value.smartIntroSkipEnabled) break
                        if (track.introSkipDisabled || track.introManualStartMs >= 0L) continue
                        val cachedFp = introCacheStore.get(track.id)?.fingerprint
                        if (SmartIntroSkipEngine.needsReanalysis(track, cachedFp)) {
                            enqueueTrackIntroAnalysis(track, force = false)
                        }
                    }
                }
        }
    }
}
