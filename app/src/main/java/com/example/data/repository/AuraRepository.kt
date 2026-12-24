package com.example.data.repository

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import com.example.data.local.AuraDatabase
import com.example.data.model.CustomLabelEntity
import com.example.data.model.HisabCustomerEntity
import com.example.data.model.HisabReminderEntity
import com.example.data.model.HisabTransactionEntity
import com.example.data.model.MediaItem
import com.example.data.model.NoteItem
import com.example.data.model.PlaylistEntity
import com.example.data.model.PlaylistTrackCrossRef
import com.example.data.model.VaultItem
import com.example.util.MediaPermissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class MediaScanStatus(
    val isScanning: Boolean = false,
    val hasCompletedInitialScan: Boolean = false,
    val lastError: String? = null,
    val lastScannedAudioCount: Int = 0,
    val lastScannedVideoCount: Int = 0
)

data class LocalStorageSummary(
    val databaseBytes: Long,
    val audioCount: Int,
    val videoCount: Int,
    val noteCount: Int,
    val vaultCount: Int,
    val customerCount: Int,
    val transactionCount: Int
)

class AuraRepository(private val context: Context) {
    private val database = AuraDatabase.getDatabase(context)
    private val mediaDao = database.mediaDao()
    private val vaultDao = database.vaultDao()
    private val noteDao = database.noteDao()
    private val playlistDao = database.playlistDao()
    private val customLabelDao = database.customLabelDao()
    private val hisabDao = database.hisabDao()
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scanMutex = Mutex()

    val allMedia: Flow<List<MediaItem>> = mediaDao.getAllMedia()
    val audioTracks: StateFlow<List<MediaItem>> = mediaDao.getMediaByType("audio")
        .stateIn(repoScope, SharingStarted.Eagerly, emptyList())
    val favoriteAudioTracks: StateFlow<List<MediaItem>> = mediaDao.getFavoriteAudio()
        .stateIn(repoScope, SharingStarted.Eagerly, emptyList())
    val videos: StateFlow<List<MediaItem>> = mediaDao.getMediaByType("video")
        .stateIn(repoScope, SharingStarted.Eagerly, emptyList())
    val allVaultItems: Flow<List<VaultItem>> = vaultDao.getAllVaultItems()
    val allNotes: Flow<List<NoteItem>> = noteDao.getAllNotes()
    val allPlaylists: StateFlow<List<PlaylistEntity>> = playlistDao.getAllPlaylists()
        .stateIn(repoScope, SharingStarted.Eagerly, emptyList())
    val allPlaylistTracks: StateFlow<List<PlaylistTrackCrossRef>> = playlistDao.getAllPlaylistTracks()
        .stateIn(repoScope, SharingStarted.Eagerly, emptyList())
    val allCustomLabels: StateFlow<List<CustomLabelEntity>> = customLabelDao.getAllCustomLabels()
        .stateIn(repoScope, SharingStarted.Eagerly, emptyList())
    val allHisabCustomers: Flow<List<HisabCustomerEntity>> = hisabDao.getAllCustomers()
    val allHisabTransactions: Flow<List<HisabTransactionEntity>> = hisabDao.getAllTransactions()
    val allHisabReminders: Flow<List<HisabReminderEntity>> = hisabDao.getAllReminders()

    private val _hasLoadedCachedAudio = MutableStateFlow(false)
    val hasLoadedCachedAudio: StateFlow<Boolean> = _hasLoadedCachedAudio.asStateFlow()

    private val _scanStatus = MutableStateFlow(MediaScanStatus())
    val scanStatus: StateFlow<MediaScanStatus> = _scanStatus.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    init {
        repoScope.launch {
            try {
                // Immediately mark cache loaded once Room returns snapshot (no waiting for MediaStore scan!)
                mediaDao.getMediaByType("audio").first()
                _hasLoadedCachedAudio.value = true
            } catch (e: Exception) {
                Log.w("AuraRepository", "Initial cache warm warning: ${e.message}")
                _hasLoadedCachedAudio.value = true
            }
            try {
                if (mediaDao.countSampleAndLegacyCameraMedia() > 0) {
                    mediaDao.deleteSampleAndLegacyCameraMedia()
                }
            } catch (e: Exception) {
                Log.w("AuraRepository", "Cleanup warning: ${e.message}")
            }
            if (MediaPermissions.hasAudioPermission(context) || MediaPermissions.hasVideoPermission(context)) {
                scanDeviceMedia()
            }
        }
    }

    /**
     * Genuine Android MediaStore scanner for Audio and Video files.
     * Deduplicates entries, extracts clean human-readable names, preserves user Favorites,
     * and skips videos currently locked in Private Vault.
     */
    suspend fun scanDeviceMedia(): Int = withContext(Dispatchers.IO) {
        if (scanMutex.isLocked) {
            return@withContext _scanStatus.value.lastScannedAudioCount + _scanStatus.value.lastScannedVideoCount
        }
        scanMutex.withLock {
            _isScanning.value = true
            _scanStatus.value = _scanStatus.value.copy(isScanning = true, lastError = null)

            var audioCount = 0
            var videoCount = 0
            var errorMessage: String? = null

            try {
                if (mediaDao.countSampleAndLegacyCameraMedia() > 0) {
                    mediaDao.deleteSampleAndLegacyCameraMedia()
                }

                val existingMedia = mediaDao.getAllMediaSnapshot()
                val existingById = existingMedia.associateBy { it.id }
                val existingByUri = existingMedia.associateBy { it.uri }
                // Unique fingerprint fallback preserves favorites/position when a file is moved or renamed
                val existingAudioByFingerprint = existingMedia
                    .filter { it.type == "audio" && it.size > 0L && it.duration > 0L }
                    .groupBy { audioFingerprint(it.size, it.duration, it.format) }
                    .filterValues { it.size == 1 }
                    .mapValues { it.value.first() }

                val lockedVaultItems = vaultDao.getAllVaultItemsSnapshot()
                val lockedMediaIds = lockedVaultItems.mapNotNull { it.originalMediaId }.toSet()
                val lockedUris = lockedVaultItems.mapNotNull { it.uri }.toSet()

                val hasAudioPerm = MediaPermissions.hasAudioPermission(context)
                val hasVideoPerm = MediaPermissions.hasVideoPermission(context)

                val discoveredAudio = LinkedHashMap<String, MediaItem>()
                val discoveredVideo = LinkedHashMap<String, MediaItem>()

                if (hasAudioPerm) {
                    scanAudioFromMediaStore(
                        existingById = existingById,
                        existingByUri = existingByUri,
                        existingByFingerprint = existingAudioByFingerprint,
                        outMap = discoveredAudio
                    )
                    audioCount = discoveredAudio.size
                }

                if (hasVideoPerm) {
                    scanVideosFromMediaStore(
                        existingById = existingById,
                        existingByUri = existingByUri,
                        lockedMediaIds = lockedMediaIds,
                        lockedUris = lockedUris,
                        outMap = discoveredVideo
                    )
                    videoCount = discoveredVideo.size
                }

                val merged = buildList {
                    addAll(discoveredAudio.values)
                    addAll(discoveredVideo.values)
                }

                // Diff-based upsert: only write new or actually modified rows to prevent unnecessary UI flicker
                val toUpsert = merged.filter { item ->
                    val prev = existingById[item.id]
                    prev == null || hasMediaChanged(prev, item)
                }
                if (toUpsert.isNotEmpty()) {
                    toUpsert.chunked(250).forEach { chunk ->
                        mediaDao.insertAll(chunk)
                    }
                }

                val staleIds = mutableListOf<String>()
                if (hasAudioPerm) {
                    val liveAudioIds = discoveredAudio.values.map { it.id }.toSet()
                    existingMedia
                        .filter { it.type == "audio" && it.id.startsWith("device-audio-") && it.id !in liveAudioIds }
                        .forEach { staleIds.add(it.id) }
                }
                if (hasVideoPerm) {
                    val liveVideoIds = discoveredVideo.values.map { it.id }.toSet()
                    existingMedia
                        .filter { it.type == "video" && it.id.startsWith("device-video-") && it.id !in liveVideoIds }
                        .forEach { staleIds.add(it.id) }
                }
                if (staleIds.isNotEmpty()) {
                    staleIds.chunked(500).forEach { chunk ->
                        mediaDao.deleteByIds(chunk)
                    }
                }
                _hasLoadedCachedAudio.value = true
            } catch (se: SecurityException) {
                Log.w("AuraRepository", "Media scan security exception: ${se.message}")
                errorMessage = "Storage permission is required to scan device media."
            } catch (e: Exception) {
                Log.e("AuraRepository", "Media scan error: ${e.message}", e)
                errorMessage = "Could not complete media scan. Pull or tap refresh to retry."
            } finally {
                _isScanning.value = false
                _scanStatus.value = MediaScanStatus(
                    isScanning = false,
                    hasCompletedInitialScan = true,
                    lastError = errorMessage,
                    lastScannedAudioCount = audioCount,
                    lastScannedVideoCount = videoCount
                )
            }
            audioCount + videoCount
        }
    }

    private fun scanAudioFromMediaStore(
        existingById: Map<String, MediaItem>,
        existingByUri: Map<String, MediaItem>,
        existingByFingerprint: Map<String, MediaItem>,
        outMap: LinkedHashMap<String, MediaItem>
    ) {
        val audioUri: Uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projectionList = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_ADDED
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
            projectionList.add(MediaStore.Audio.Media.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            projectionList.add(MediaStore.Audio.Media.DATA)
        }

        val selectionParts = mutableListOf(
            "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR (${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND ${MediaStore.Audio.Media.IS_ALARM} = 0 AND ${MediaStore.Audio.Media.IS_NOTIFICATION} = 0))",
            "${MediaStore.Audio.Media.SIZE} > 0"
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            selectionParts.add("${MediaStore.MediaColumns.IS_PENDING} = 0")
            selectionParts.add("${MediaStore.MediaColumns.IS_TRASHED} = 0")
        }

        context.contentResolver.query(
            audioUri,
            projectionList.toTypedArray(),
            selectionParts.joinToString(" AND "),
            null,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val displayCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
            val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
            val dateAddedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
            val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
            } else -1
            val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else -1
            @Suppress("DEPRECATION")
            val dataCol = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            } else -1

            while (cursor.moveToNext()) {
                if (idCol == -1) continue
                val id = cursor.getLong(idCol)
                val contentUri = ContentUris.withAppendedId(audioUri, id).toString()
                if (outMap.containsKey(contentUri)) continue

                val rawTitle = if (titleCol != -1) cursor.getString(titleCol) else null
                val rawDisplayName = if (displayCol != -1) cursor.getString(displayCol) else null
                val rawArtist = if (artistCol != -1) cursor.getString(artistCol) else null
                val rawAlbum = if (albumCol != -1) cursor.getString(albumCol) else null
                val durationMs = if (durCol != -1) cursor.getLong(durCol) else 0L
                val sizeBytes = if (sizeCol != -1) cursor.getLong(sizeCol) else 0L
                val mimeType = if (mimeCol != -1) cursor.getString(mimeCol) else null
                val dateAddedSec = if (dateAddedCol != -1) cursor.getLong(dateAddedCol) else (System.currentTimeMillis() / 1000L)
                val addedMs = if (dateAddedSec > 0L) dateAddedSec * 1000L else System.currentTimeMillis()

                val folderName = extractFolderName(
                    bucket = if (bucketCol != -1) cursor.getString(bucketCol) else null,
                    relativePath = if (relPathCol != -1) cursor.getString(relPathCol) else null,
                    legacyPath = if (dataCol != -1) cursor.getString(dataCol) else null,
                    fallback = "Music"
                )

                val cleanArtist = cleanMetadataField(rawArtist, "Unknown Artist")
                val cleanAlbum = cleanMetadataField(rawAlbum, "Unknown Album")
                val cleanTitle = resolveCleanAudioTitle(
                    metaTitle = rawTitle,
                    displayName = rawDisplayName,
                    artist = cleanArtist,
                    addedAtMs = addedMs
                )
                val format = resolveFormat(rawDisplayName, mimeType, "MP3")

                val itemId = "device-audio-$id"
                val durationSec = (durationMs / 1000L).coerceAtLeast(0L)
                val fingerprint = if (sizeBytes > 0L && durationSec > 0L) {
                    audioFingerprint(sizeBytes, durationSec, format)
                } else {
                    null
                }
                val previous = existingById[itemId]
                    ?: existingByUri[contentUri]
                    ?: (fingerprint?.let { existingByFingerprint[it] })

                val fileChanged = previous != null && (
                    previous.size != sizeBytes || previous.duration != durationSec
                )
                outMap[contentUri] = MediaItem(
                    id = itemId,
                    name = cleanTitle,
                    type = "audio",
                    size = sizeBytes,
                    duration = durationSec,
                    uri = contentUri,
                    folder = folderName,
                    format = format,
                    artist = cleanArtist,
                    album = cleanAlbum,
                    bitrate = null,
                    addedAt = addedMs,
                    isFavorite = previous?.isFavorite ?: false,
                    lastPlayedPosition = previous?.lastPlayedPosition ?: 0L,
                    playCount = previous?.playCount ?: 0,
                    lastPlayedAt = previous?.lastPlayedAt ?: 0L,
                    introDetectedStartMs = if (fileChanged) -1L else (previous?.introDetectedStartMs ?: -1L),
                    introManualStartMs = if (fileChanged) -1L else (previous?.introManualStartMs ?: -1L),
                    introSkipDisabled = previous?.introSkipDisabled ?: false
                )
            }
        }
    }

    private fun scanVideosFromMediaStore(
        existingById: Map<String, MediaItem>,
        existingByUri: Map<String, MediaItem>,
        lockedMediaIds: Set<String>,
        lockedUris: Set<String>,
        outMap: LinkedHashMap<String, MediaItem>
    ) {
        val videoUri: Uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val projectionList = mutableListOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            projectionList.add(MediaStore.Video.Media.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            projectionList.add(MediaStore.Video.Media.DATA)
        }

        val selectionParts = mutableListOf("${MediaStore.Video.Media.SIZE} > 0")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            selectionParts.add("${MediaStore.MediaColumns.IS_PENDING} = 0")
            selectionParts.add("${MediaStore.MediaColumns.IS_TRASHED} = 0")
        }

        context.contentResolver.query(
            videoUri,
            projectionList.toTypedArray(),
            selectionParts.joinToString(" AND "),
            null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndex(MediaStore.Video.Media._ID)
            val titleCol = cursor.getColumnIndex(MediaStore.Video.Media.TITLE)
            val displayCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
            val durCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
            val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
            val mimeCol = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
            val dateAddedCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
            val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
            val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
            val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            } else -1
            val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
            } else -1
            @Suppress("DEPRECATION")
            val dataCol = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Video.Media.DATA)
            } else -1

            while (cursor.moveToNext()) {
                if (idCol == -1) continue
                val id = cursor.getLong(idCol)
                val itemId = "device-video-$id"
                val contentUri = ContentUris.withAppendedId(videoUri, id).toString()

                if (itemId in lockedMediaIds || contentUri in lockedUris) continue
                if (outMap.containsKey(contentUri)) continue

                val rawTitle = if (titleCol != -1) cursor.getString(titleCol) else null
                val rawDisplayName = if (displayCol != -1) cursor.getString(displayCol) else null
                val durationMs = if (durCol != -1) cursor.getLong(durCol) else 0L
                val sizeBytes = if (sizeCol != -1) cursor.getLong(sizeCol) else 0L
                val mimeType = if (mimeCol != -1) cursor.getString(mimeCol) else null
                val dateAddedSec = if (dateAddedCol != -1) cursor.getLong(dateAddedCol) else (System.currentTimeMillis() / 1000L)
                val addedMs = if (dateAddedSec > 0L) dateAddedSec * 1000L else System.currentTimeMillis()
                val width = if (widthCol != -1) cursor.getInt(widthCol) else 0
                val height = if (heightCol != -1) cursor.getInt(heightCol) else 0

                val folderName = extractFolderName(
                    bucket = if (bucketCol != -1) cursor.getString(bucketCol) else null,
                    relativePath = if (relPathCol != -1) cursor.getString(relPathCol) else null,
                    legacyPath = if (dataCol != -1) cursor.getString(dataCol) else null,
                    fallback = "Movies"
                )

                val cleanTitle = resolveCleanVideoTitle(
                    metaTitle = rawTitle,
                    displayName = rawDisplayName,
                    folderName = folderName,
                    addedAtMs = addedMs
                )
                val format = resolveFormat(rawDisplayName, mimeType, "MP4")
                val resolutionLabel = when {
                    maxOf(width, height) >= 3840 -> "4K UHD"
                    maxOf(width, height) >= 1920 -> "1080p HD"
                    maxOf(width, height) >= 1280 -> "720p HD"
                    width > 0 && height > 0 -> "${minOf(width, height)}p"
                    else -> null
                }

                val previous = existingById[itemId] ?: existingByUri[contentUri]

                outMap[contentUri] = MediaItem(
                    id = itemId,
                    name = cleanTitle,
                    type = "video",
                    size = sizeBytes,
                    duration = (durationMs / 1000L).coerceAtLeast(0L),
                    uri = contentUri,
                    folder = folderName,
                    format = format,
                    artist = folderName,
                    album = folderName,
                    bitrate = resolutionLabel,
                    addedAt = addedMs,
                    isFavorite = previous?.isFavorite ?: false,
                    lastPlayedPosition = previous?.lastPlayedPosition ?: 0L,
                    playCount = previous?.playCount ?: 0,
                    lastPlayedAt = previous?.lastPlayedAt ?: 0L,
                    introDetectedStartMs = previous?.introDetectedStartMs ?: -1L,
                    introManualStartMs = previous?.introManualStartMs ?: -1L,
                    introSkipDisabled = previous?.introSkipDisabled ?: false
                )
            }
        }
    }

    private fun extractFolderName(
        bucket: String?,
        relativePath: String?,
        legacyPath: String?,
        fallback: String
    ): String {
        if (!bucket.isNullOrBlank()) return bucket.trim()
        if (!relativePath.isNullOrBlank()) {
            val trimmed = relativePath.trim().trimEnd('/')
            val lastSeg = trimmed.substringAfterLast('/')
            if (lastSeg.isNotBlank()) return lastSeg
        }
        if (!legacyPath.isNullOrBlank()) {
            val parent = File(legacyPath).parentFile?.name
            if (!parent.isNullOrBlank()) return parent
        }
        return fallback
    }

    private fun cleanMetadataField(raw: String?, fallback: String): String {
        val cleaned = raw?.trim().orEmpty()
        return if (
            cleaned.isEmpty() ||
            cleaned.equals("<unknown>", ignoreCase = true) ||
            cleaned.equals("unknown", ignoreCase = true) ||
            cleaned.equals("null", ignoreCase = true)
        ) {
            fallback
        } else {
            cleaned
        }
    }

    private fun stripMediaExtension(name: String): String {
        val trimmed = name.trim()
        val lastDot = trimmed.lastIndexOf('.')
        if (lastDot <= 0) return trimmed
        val ext = trimmed.substring(lastDot + 1).lowercase(Locale.ROOT)
        return if (ext in KNOWN_MEDIA_EXTENSIONS) {
            trimmed.substring(0, lastDot).trim()
        } else {
            trimmed
        }
    }

    private fun isTechnicalTimestampName(value: String): Boolean {
        val v = value.trim()
        if (v.isEmpty()) return true
        return RAW_EPOCH_REGEX.matches(v) ||
            RAW_CAMERA_DATE_REGEX.matches(v) ||
            RAW_DIGITS_ONLY_REGEX.matches(v)
    }

    private fun humanizeFilename(rawName: String): String {
        val stripped = stripMediaExtension(rawName)
        val spaced = if (!stripped.contains(' ') && stripped.contains('_')) {
            stripped.replace('_', ' ')
        } else {
            stripped
        }
        return spaced.replace(Regex("\\s+"), " ").trim()
    }

    private fun formatCameraDateTitle(prefix: String, raw: String, addedAtMs: Long): String {
        val match = RAW_CAMERA_DATE_EXTRACT.find(raw)
        if (match != null) {
            val datePart = match.groupValues[1]
            val timePart = match.groupValues[2]
            if (datePart.length == 8 && timePart.length >= 4) {
                val yyyy = datePart.substring(0, 4)
                val mm = datePart.substring(4, 6)
                val dd = datePart.substring(6, 8)
                val hh = timePart.substring(0, 2)
                val min = timePart.substring(2, 4)
                return "$prefix $yyyy-$mm-$dd $hh:$min"
            }
        }
        val formattedDate = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(addedAtMs))
        return "$prefix • $formattedDate"
    }

    private fun resolveCleanAudioTitle(
        metaTitle: String?,
        displayName: String?,
        artist: String,
        addedAtMs: Long
    ): String {
        val cleanedMeta = metaTitle?.let { stripMediaExtension(it) }?.takeIf {
            it.isNotBlank() &&
                !it.equals("<unknown>", ignoreCase = true) &&
                !it.equals("unknown", ignoreCase = true)
        }
        val cleanedDisplay = displayName?.let { humanizeFilename(it) }?.takeIf { it.isNotBlank() }

        if (cleanedMeta != null && !isTechnicalTimestampName(cleanedMeta)) {
            return cleanedMeta
        }
        if (cleanedDisplay != null && !isTechnicalTimestampName(cleanedDisplay)) {
            return cleanedDisplay
        }
        if (cleanedMeta != null && RAW_CAMERA_DATE_EXTRACT.containsMatchIn(cleanedMeta)) {
            return formatCameraDateTitle("Audio", cleanedMeta, addedAtMs)
        }
        if (cleanedDisplay != null && RAW_CAMERA_DATE_EXTRACT.containsMatchIn(cleanedDisplay)) {
            return formatCameraDateTitle("Audio", cleanedDisplay, addedAtMs)
        }
        if (artist != "Unknown Artist") {
            val formattedDate = SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(addedAtMs))
            return "$artist • $formattedDate"
        }
        val formattedDate = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(addedAtMs))
        return "Audio Track • $formattedDate"
    }

    private fun resolveCleanVideoTitle(
        metaTitle: String?,
        displayName: String?,
        folderName: String,
        addedAtMs: Long
    ): String {
        val cleanedMeta = metaTitle?.let { stripMediaExtension(it) }?.takeIf {
            it.isNotBlank() &&
                !it.equals("<unknown>", ignoreCase = true) &&
                !it.equals("unknown", ignoreCase = true)
        }
        val cleanedDisplay = displayName?.let { humanizeFilename(it) }?.takeIf { it.isNotBlank() }

        if (cleanedMeta != null && !isTechnicalTimestampName(cleanedMeta)) {
            return humanizeFilename(cleanedMeta)
        }
        if (cleanedDisplay != null && !isTechnicalTimestampName(cleanedDisplay)) {
            return cleanedDisplay
        }
        val candidate = cleanedDisplay ?: cleanedMeta
        if (candidate != null && RAW_CAMERA_DATE_EXTRACT.containsMatchIn(candidate)) {
            return formatCameraDateTitle(
                prefix = if (folderName.isNotBlank() && folderName != "Movies") folderName else "Video",
                raw = candidate,
                addedAtMs = addedAtMs
            )
        }
        val formattedDate = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(addedAtMs))
        return if (folderName.isNotBlank()) "$folderName Video • $formattedDate" else "Video • $formattedDate"
    }

    private fun resolveFormat(displayName: String?, mimeType: String?, fallback: String): String {
        val fromExt = displayName?.substringAfterLast('.', "")?.uppercase(Locale.ROOT)
        if (!fromExt.isNullOrBlank() && fromExt.length in 2..5 && fromExt != displayName.uppercase(Locale.ROOT)) {
            return fromExt
        }
        val fromMime = mimeType?.substringAfterLast('/')?.uppercase(Locale.ROOT)
        return when (fromMime) {
            "MPEG" -> "MP3"
            "MP4", "M4A" -> fromMime
            "X-MATROSKA" -> "MKV"
            "QUICKTIME" -> "MOV"
            "X-WAV", "WAV" -> "WAV"
            "FLAC" -> "FLAC"
            "OGG" -> "OGG"
            "WEBM" -> "WEBM"
            "3GPP" -> "3GP"
            else -> fallback
        }
    }

    suspend fun toggleFavorite(mediaId: String, isFavorite: Boolean) = withContext(Dispatchers.IO) {
        mediaDao.updateFavorite(mediaId, isFavorite)
    }

    suspend fun insertMedia(item: MediaItem) = withContext(Dispatchers.IO) {
        mediaDao.insert(item)
    }

    suspend fun deleteMedia(id: String) = withContext(Dispatchers.IO) {
        mediaDao.deleteById(id)
    }

    suspend fun updateMedia(item: MediaItem) = withContext(Dispatchers.IO) {
        mediaDao.update(item)
    }

    // --- Playlists CRUD ---
    suspend fun createPlaylist(name: String, description: String = ""): PlaylistEntity = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val playlist = PlaylistEntity(
            id = "pl-${UUID.randomUUID()}",
            name = name.trim().ifEmpty { "My Playlist" },
            description = description.trim(),
            createdAt = now,
            updatedAt = now
        )
        playlistDao.upsertPlaylist(playlist)
        playlist
    }

    suspend fun updatePlaylist(playlist: PlaylistEntity, newName: String, newDescription: String) = withContext(Dispatchers.IO) {
        playlistDao.upsertPlaylist(
            playlist.copy(
                name = newName.trim().ifEmpty { playlist.name },
                description = newDescription.trim(),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deletePlaylist(playlistId: String) = withContext(Dispatchers.IO) {
        playlistDao.deletePlaylist(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: String, mediaId: String) = withContext(Dispatchers.IO) {
        playlistDao.addTrackToPlaylist(
            PlaylistTrackCrossRef(
                playlistId = playlistId,
                mediaId = mediaId,
                addedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun removeTrackFromPlaylist(playlistId: String, mediaId: String) = withContext(Dispatchers.IO) {
        playlistDao.removeTrackFromPlaylist(playlistId, mediaId)
    }

    // --- Safe Custom Display Labels (Music, Videos, Folders, Artists, Albums) ---
    suspend fun saveCustomLabel(targetKey: String, customTitle: String, note: String = "") = withContext(Dispatchers.IO) {
        val trimmed = customTitle.trim()
        if (trimmed.isEmpty()) {
            customLabelDao.deleteLabel(targetKey)
        } else {
            customLabelDao.upsertLabel(
                CustomLabelEntity(
                    targetKey = targetKey,
                    customTitle = trimmed,
                    note = note.trim(),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun clearCustomLabel(targetKey: String) = withContext(Dispatchers.IO) {
        customLabelDao.deleteLabel(targetKey)
    }

    // --- Notebook CRUD ---
    suspend fun saveNote(existingId: String?, title: String, content: String, isPinned: Boolean = false): NoteItem =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val cleanTitle = title.trim().ifEmpty { "Untitled Note" }
            val existing = existingId?.let { noteDao.getNoteById(it) }
            val note = if (existing != null) {
                existing.copy(
                    title = cleanTitle,
                    content = content,
                    updatedAt = now,
                    isPinned = isPinned
                )
            } else {
                NoteItem(
                    id = "note-${UUID.randomUUID()}",
                    title = cleanTitle,
                    content = content,
                    createdAt = now,
                    updatedAt = now,
                    isPinned = isPinned
                )
            }
            noteDao.insert(note)
            note
        }

    suspend fun deleteNote(id: String) = withContext(Dispatchers.IO) {
        noteDao.deleteById(id)
    }

    suspend fun toggleNotePin(note: NoteItem) = withContext(Dispatchers.IO) {
        noteDao.update(note.copy(isPinned = !note.isPinned))
    }

    // --- My Hisab Ledger CRUD (Zero PII logging) ---
    fun getTransactionsForCustomer(customerId: String): Flow<List<HisabTransactionEntity>> =
        hisabDao.getTransactionsForCustomer(customerId)

    suspend fun getTransactionsForCustomerChronological(customerId: String): List<HisabTransactionEntity> =
        withContext(Dispatchers.IO) { hisabDao.getTransactionsForCustomerChronological(customerId) }

    suspend fun findHisabCustomerByNormalizedPhone(normalizedPhone: String): HisabCustomerEntity? =
        withContext(Dispatchers.IO) { hisabDao.findCustomerByNormalizedPhone(normalizedPhone) }

    suspend fun saveHisabCustomer(customer: HisabCustomerEntity): HisabCustomerEntity = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val updated = customer.copy(updatedAt = now)
        hisabDao.upsertCustomer(updated)
        updated
    }

    suspend fun deleteHisabCustomer(customerId: String) = withContext(Dispatchers.IO) {
        hisabDao.deleteCustomerById(customerId)
    }

    suspend fun saveHisabTransaction(transaction: HisabTransactionEntity): HisabTransactionEntity = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val saved = transaction.copy(updatedAt = now)
        hisabDao.upsertTransaction(saved)
        hisabDao.touchCustomerUpdatedAt(saved.customerId, now)
        saved
    }

    suspend fun deleteHisabTransaction(transactionId: String, customerId: String) = withContext(Dispatchers.IO) {
        hisabDao.deleteTransactionById(transactionId)
        hisabDao.touchCustomerUpdatedAt(customerId, System.currentTimeMillis())
    }

    suspend fun saveHisabReminder(reminder: HisabReminderEntity): HisabReminderEntity = withContext(Dispatchers.IO) {
        hisabDao.upsertReminder(reminder)
        reminder
    }

    suspend fun markHisabReminderCompleted(reminderId: String, completed: Boolean = true) = withContext(Dispatchers.IO) {
        hisabDao.setReminderCompleted(reminderId, completed)
    }

    suspend fun deleteHisabReminder(reminderId: String) = withContext(Dispatchers.IO) {
        hisabDao.deleteReminderById(reminderId)
    }

    suspend fun getLocalStorageSummary(): LocalStorageSummary = withContext(Dispatchers.IO) {
        val dbFile = context.getDatabasePath("aura_player.db")
        val dbSize = if (dbFile.exists()) dbFile.length() else 0L
        val media = mediaDao.getAllMediaSnapshot()
        val notes = noteDao.getAllNotesSnapshot()
        val vault = vaultDao.getAllVaultItemsSnapshot()
        val customers = hisabDao.getAllCustomersSnapshot()
        val transactions = hisabDao.getAllTransactionsSnapshot()
        LocalStorageSummary(
            databaseBytes = dbSize,
            audioCount = media.count { it.type == "audio" },
            videoCount = media.count { it.type == "video" },
            noteCount = notes.size,
            vaultCount = vault.size,
            customerCount = customers.size,
            transactionCount = transactions.size
        )
    }

    /**
     * Generates a local offline JSON backup containing Notebook notes and My Hisab customers/transactions.
     */
    suspend fun exportNotebookAndHisabBackupJson(): File = withContext(Dispatchers.IO) {
        val notes = noteDao.getAllNotesSnapshot()
        val customers = hisabDao.getAllCustomersSnapshot()
        val transactions = hisabDao.getAllTransactionsSnapshot()

        val root = JSONObject().apply {
            put("app", "Aura Player")
            put("schemaVersion", 3)
            put("exportedAt", System.currentTimeMillis())

            val notesArr = JSONArray()
            notes.forEach { n ->
                notesArr.put(
                    JSONObject().apply {
                        put("id", n.id)
                        put("title", n.title)
                        put("content", n.content)
                        put("isPinned", n.isPinned)
                        put("createdAt", n.createdAt)
                        put("updatedAt", n.updatedAt)
                    }
                )
            }
            put("notes", notesArr)

            val custArr = JSONArray()
            customers.forEach { c ->
                custArr.put(
                    JSONObject().apply {
                        put("id", c.id)
                        put("name", c.name)
                        put("phone", c.phone)
                        put("address", c.address)
                        put("notes", c.notes)
                        put("customerType", c.customerType)
                        put("category", c.category)
                        put("openingBalancePaise", c.openingBalancePaise)
                        put("createdAt", c.createdAt)
                        put("updatedAt", c.updatedAt)
                    }
                )
            }
            put("hisabCustomers", custArr)

            val txArr = JSONArray()
            transactions.forEach { t ->
                txArr.put(
                    JSONObject().apply {
                        put("id", t.id)
                        put("customerId", t.customerId)
                        put("amountPaise", t.amountPaise)
                        put("type", t.type)
                        put("description", t.description)
                        put("timestamp", t.timestamp)
                    }
                )
            }
            put("hisabTransactions", txArr)
        }

        val backupDir = File(context.cacheDir, "hisab_pdfs").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outFile = File(backupDir, "AuraPlayer_Backup_$stamp.json")
        outFile.writeText(root.toString(2), Charsets.UTF_8)
        outFile
    }

    // --- SHA-256 PIN Security Implementation ---
    fun hashPin(pin: String): String {
        if (pin.isEmpty()) return ""
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(pin.toByteArray(Charsets.UTF_8))
        return digest.fold("") { str, it -> str + "%02x".format(it) }
    }

    fun verifyPin(inputPin: String, storedHash: String?): Boolean {
        if (storedHash.isNullOrEmpty()) return true
        val inputHash = hashPin(inputPin)
        return inputHash == storedHash || inputPin == storedHash
    }

    suspend fun lockVideoToVault(video: MediaItem, pin: String): VaultItem = withContext(Dispatchers.IO) {
        val existingVault = allVaultItems.first()
        val nextNumber = existingVault.size + 1
        val hashedPin = if (pin.isNotEmpty()) hashPin(pin) else null

        val vaultItem = VaultItem(
            id = "vault-locked-${System.currentTimeMillis()}",
            itemNumber = nextNumber,
            title = stripMediaExtension(video.name),
            type = "video",
            uri = video.uri,
            size = video.size,
            createdAt = System.currentTimeMillis(),
            isPinned = false,
            isLocked = !hashedPin.isNullOrEmpty(),
            lockPin = hashedPin,
            notes = "Locked from Video Player (${video.folder})",
            originalFolder = video.folder,
            originalMediaId = video.id
        )
        vaultDao.insert(vaultItem)
        mediaDao.deleteById(video.id)
        vaultItem
    }

    suspend fun unlockAndRestoreVideo(vaultItem: VaultItem): MediaItem = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val restoredMedia = MediaItem(
            id = vaultItem.originalMediaId ?: "restored-$now",
            name = stripMediaExtension(vaultItem.title),
            type = "video",
            size = vaultItem.size,
            duration = 0L,
            uri = vaultItem.uri ?: "",
            folder = vaultItem.originalFolder.ifEmpty { "Movies" },
            format = "MP4",
            artist = vaultItem.originalFolder.ifEmpty { "Movies" },
            album = vaultItem.originalFolder.ifEmpty { "Movies" },
            addedAt = now
        )
        mediaDao.insert(restoredMedia)
        vaultDao.deleteById(vaultItem.id)
        restoredMedia
    }

    suspend fun insertVaultItem(item: VaultItem) = withContext(Dispatchers.IO) {
        val secureItem = if (!item.lockPin.isNullOrEmpty() && item.lockPin.length < 64) {
            item.copy(lockPin = hashPin(item.lockPin))
        } else {
            item
        }
        vaultDao.insert(secureItem)
    }

    suspend fun deleteVaultItem(id: String) = withContext(Dispatchers.IO) {
        vaultDao.deleteById(id)
    }

    suspend fun updateVaultItem(item: VaultItem) = withContext(Dispatchers.IO) {
        val secureItem = if (!item.lockPin.isNullOrEmpty() && item.lockPin.length < 64) {
            item.copy(lockPin = hashPin(item.lockPin))
        } else {
            item
        }
        vaultDao.update(secureItem)
    }

    companion object {
        private val KNOWN_MEDIA_EXTENSIONS = setOf(
            "mp3", "m4a", "wav", "flac", "aac", "ogg", "opus", "wma", "amr", "mid", "midi",
            "mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v", "ts", "flv", "wmv", "mpeg", "mpg"
        )
        private val RAW_EPOCH_REGEX = Regex(
            pattern = "^(audio|video|aud|vid|rec|recording|media|file|clip|track)[-_ ]?\\d{9,}([-_ ]?\\d+)?$",
            option = RegexOption.IGNORE_CASE
        )
        private val RAW_CAMERA_DATE_REGEX = Regex(
            pattern = "^(vid|pxl|img|mov|aud|rec|screen|screenrecording|inshot|whatsapp[-_ ]?video|whatsapp[-_ ]?audio)[-_ ]?\\d{8}[-_ ]?\\d{4,9}.*$",
            option = RegexOption.IGNORE_CASE
        )
        private val RAW_CAMERA_DATE_EXTRACT = Regex("(\\d{8})[-_ ](\\d{4,6})")
        private val RAW_DIGITS_ONLY_REGEX = Regex("^\\d{6,}$")

        fun audioFingerprint(sizeBytes: Long, durationSec: Long, format: String): String =
            "${sizeBytes}_${durationSec}_${format.uppercase(Locale.ROOT)}"

        fun hasMediaChanged(old: MediaItem, new: MediaItem): Boolean {
            return old.name != new.name ||
                old.type != new.type ||
                old.size != new.size ||
                old.duration != new.duration ||
                old.uri != new.uri ||
                old.folder != new.folder ||
                old.format != new.format ||
                old.artist != new.artist ||
                old.album != new.album ||
                old.bitrate != new.bitrate ||
                old.addedAt != new.addedAt ||
                old.isFavorite != new.isFavorite ||
                old.lastPlayedPosition != new.lastPlayedPosition ||
                old.playCount != new.playCount ||
                old.lastPlayedAt != new.lastPlayedAt ||
                old.introDetectedStartMs != new.introDetectedStartMs ||
                old.introManualStartMs != new.introManualStartMs ||
                old.introSkipDisabled != new.introSkipDisabled
        }
    }

    suspend fun recordTrackPlayed(id: String, playedAtMs: Long = System.currentTimeMillis()) =
        withContext(Dispatchers.IO) {
            mediaDao.updateLastPlayedAt(id, playedAtMs)
        }

    suspend fun incrementPlayCount(id: String, playedAtMs: Long = System.currentTimeMillis()) =
        withContext(Dispatchers.IO) {
            mediaDao.incrementPlayCount(id, playedAtMs)
        }

    suspend fun updateDetectedIntroStart(id: String, detectedMs: Long) =
        withContext(Dispatchers.IO) {
            mediaDao.updateDetectedIntroStart(id, detectedMs.coerceAtLeast(0L))
        }

    suspend fun updateManualIntroSetting(id: String, manualMs: Long, disabled: Boolean) =
        withContext(Dispatchers.IO) {
            mediaDao.updateManualIntroSetting(id, manualMs, disabled)
        }

    suspend fun resetIntroDetection(id: String) =
        withContext(Dispatchers.IO) {
            mediaDao.resetIntroDetection(id)
        }
}
