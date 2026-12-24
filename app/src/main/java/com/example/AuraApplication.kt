package com.example

import android.app.Application
import com.example.ai.GeminiAssistantEngine
import com.example.data.preferences.AuraPreferencesManager
import com.example.data.repository.AuraRepository
import com.example.drive.AuraBackupManager
import com.example.drive.GoogleDriveClient
import com.example.player.AuraAudioPlayer
import com.example.player.SmartIntroSkipEngine
import com.example.security.SecureCredentialStore
import com.example.voice.VoiceControlManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AuraApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val analyzingTrackIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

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
                if (analyzingTrackIds.add(track.id)) {
                    appScope.launch {
                        try {
                            val result = SmartIntroSkipEngine.analyzeTrack(applicationContext, track)
                            repository.updateDetectedIntroStart(track.id, result.detectedVocalStartMs)
                            player.updateTrackMetadata(track.copy(introDetectedStartMs = result.detectedVocalStartMs))
                        } finally {
                            analyzingTrackIds.remove(track.id)
                        }
                    }
                }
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
    }
}
