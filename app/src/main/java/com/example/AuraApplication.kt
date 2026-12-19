package com.example

import android.app.Application
import com.example.ai.GeminiAssistantEngine
import com.example.data.preferences.AuraPreferencesManager
import com.example.data.repository.AuraRepository
import com.example.drive.AuraBackupManager
import com.example.drive.GoogleDriveClient
import com.example.player.AuraAudioPlayer
import com.example.security.SecureCredentialStore
import com.example.voice.VoiceControlManager

class AuraApplication : Application() {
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
