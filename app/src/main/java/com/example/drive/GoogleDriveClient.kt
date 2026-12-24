package com.example.drive

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.example.security.SecureCredentialStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.FormBody
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure JVM verification & scope-safety helpers for Google Drive backups.
 * Guarantees zero-byte / mismatched remote uploads are never marked successful,
 * UTF-8 byte counts (including Hindi/Devanagari My Hisab text) are exact,
 * and Drive backup scope stays strictly restricted to Notebook and My Hisab.
 */
object DriveUploadVerifier {
    const val PERMANENT_HISAB_BACKUP_NAME = "Aura_Player_My_Hisab_Backup"
    const val PERMANENT_NOTEBOOK_BACKUP_NAME = "Aura_Player_Notebook_Backup"

    fun permanentFileNameForScope(scope: String): String? = when (scope.trim().lowercase()) {
        "hisab" -> PERMANENT_HISAB_BACKUP_NAME
        "notebook" -> PERMANENT_NOTEBOOK_BACKUP_NAME
        else -> null
    }

    fun nextBackupVersion(previousVersion: Int): Int = previousVersion.coerceAtLeast(0) + 1

    fun utf8ByteLength(text: String): Long = text.toByteArray(Charsets.UTF_8).size.toLong()

    fun isVerifiedRemoteSize(expectedBytes: Long, reportedRemoteSize: Long?): Boolean {
        if (expectedBytes <= 0L) return false
        val remote = reportedRemoteSize ?: return false
        return remote > 0L && remote == expectedBytes
    }

    fun isDuplicateFileMatch(
        expectedScope: String,
        expectedName: String,
        fileScope: String,
        fileName: String
    ): Boolean {
        val cleanExpectedScope = expectedScope.trim().lowercase()
        val cleanFileScope = fileScope.trim().lowercase()
        if (cleanExpectedScope.isNotEmpty() && cleanFileScope == cleanExpectedScope) return true
        if (expectedName.isNotBlank() && fileName.equals(expectedName, ignoreCase = true)) return true
        return false
    }

    fun formatBackupDateTime(timestampMs: Long): String {
        if (timestampMs <= 0L) return "Never backed up"
        return java.text.SimpleDateFormat("dd MMMM yyyy, hh:mm a", java.util.Locale.US)
            .format(java.util.Date(timestampMs))
    }

    fun allowedDriveBackupCategories(scope: String): Set<BackupCategory> = when (scope.trim().lowercase()) {
        "notebook" -> setOf(BackupCategory.NOTEBOOK_NOTES)
        "hisab" -> setOf(
            BackupCategory.HISAB_CUSTOMERS,
            BackupCategory.HISAB_TRANSACTIONS,
            BackupCategory.HISAB_BALANCES_HISTORY
        )
        else -> emptySet()
    }
}

data class DriveBackupFile(
    val id: String,
    val name: String,
    val modifiedTime: String,
    val sizeBytes: Long,
    val isAppDataFolder: Boolean,
    val backupScope: String = "",
    val originalCreatedAtMs: Long = 0L,
    val backupVersion: Int = 1,
    val dataUpdatedAtMs: Long = 0L
)

data class DriveConnectionState(
    val isConnected: Boolean = false,
    val accountEmail: String? = null,
    val grantedScope: String = "",
    val clientIdConfigured: Boolean = false,
    val isBusy: Boolean = false,
    val progressMessage: String? = null,
    val transferProgress: Float? = null,
    val lastError: String? = null,
    val lastSuccessfulBackupAtMs: Long = 0L,
    val lastVerifiedUploadBytes: Long = 0L,
    val backups: List<DriveBackupFile> = emptyList()
)

/**
 * Official Google OAuth 2.0 + PKCE (RFC 8252) & Google Drive REST API v3 client.
 * - Does NOT require Firebase.
 * - Does NOT hardcode OAuth client secrets.
 * - Uses minimum required Drive scope (`drive.appdata`) by default, with optional opt-in
 *   `drive.file` scope when user wants to upload media files to Drive.
 * - Encrypts access/refresh tokens at rest via Android Keystore (SecureCredentialStore).
 */
class GoogleDriveClient(
    private val context: Context,
    private val credentialStore: SecureCredentialStore
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<DriveConnectionState> = _state.asStateFlow()

    @Volatile
    private var pendingCodeVerifier: String? = null
    @Volatile
    private var pendingOAuthState: String? = null
    @Volatile
    private var pendingRequestedScope: String? = null
    @Volatile
    private var activeCall: Call? = null
    private val cancelRequested = AtomicBoolean(false)

    /**
     * Cancels any currently running upload/download HTTP transfer safely.
     */
    fun cancelActiveTransfer() {
        cancelRequested.set(true)
        activeCall?.cancel()
        activeCall = null
        _state.update {
            it.copy(
                isBusy = false,
                transferProgress = null,
                progressMessage = "Transfer cancelled by user",
                lastError = null
            )
        }
    }

    private fun loadInitialState(): DriveConnectionState {
        return DriveConnectionState(
            isConnected = credentialStore.isDriveConnected(),
            accountEmail = credentialStore.getDriveAccountEmail(),
            grantedScope = credentialStore.getDriveGrantedScope(),
            clientIdConfigured = !credentialStore.getGoogleOAuthClientId().isNullOrBlank()
        )
    }

    fun refreshState() {
        _state.update {
            it.copy(
                isConnected = credentialStore.isDriveConnected(),
                accountEmail = credentialStore.getDriveAccountEmail(),
                grantedScope = credentialStore.getDriveGrantedScope(),
                clientIdConfigured = !credentialStore.getGoogleOAuthClientId().isNullOrBlank()
            )
        }
    }

    fun saveClientId(clientId: String?) {
        credentialStore.saveGoogleOAuthClientId(clientId)
        refreshState()
    }

    fun getMaskedClientId(): String = credentialStore.maskSecret(credentialStore.getGoogleOAuthClientId())
    fun getRawClientId(): String = credentialStore.getGoogleOAuthClientId().orEmpty()

    /**
     * Launches Google's official OAuth 2.0 consent page in the device browser using PKCE (S256).
     * Requires the user's personal Google Cloud Android OAuth Client ID (no client secret needed).
     */
    fun buildOAuthLaunchIntent(includeMediaUploadScope: Boolean): Result<Intent> {
        val clientId = credentialStore.getGoogleOAuthClientId()?.trim()
        if (clientId.isNullOrBlank()) {
            val msg = "Please enter your Google Cloud Android OAuth Client ID in Setup before connecting."
            _state.update { it.copy(lastError = msg) }
            return Result.failure(IllegalStateException(msg))
        }

        val verifier = generatePkceVerifier()
        val challenge = computePkceChallenge(verifier)
        val oauthState = generatePkceVerifier().take(24)
        val scopes = buildList {
            add(SCOPE_DRIVE_APPDATA)
            if (includeMediaUploadScope) add(SCOPE_DRIVE_FILE)
            add(SCOPE_USERINFO_EMAIL)
        }.joinToString(" ")

        pendingCodeVerifier = verifier
        pendingOAuthState = oauthState
        pendingRequestedScope = scopes

        val authUri = Uri.parse(GOOGLE_AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", scopes)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", oauthState)
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent")
            .build()

        val intent = Intent(Intent.ACTION_VIEW, authUri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        return Result.success(intent)
    }

    /**
     * Handles the OAuth redirect URI `com.example:/oauth2redirect?code=...&state=...`.
     */
    suspend fun handleOAuthRedirect(redirectUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        val err = redirectUri.getQueryParameter("error")
        if (!err.isNullOrBlank()) {
            val msg = "Google sign-in was cancelled or denied ($err)."
            _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val code = redirectUri.getQueryParameter("code")
        val returnedState = redirectUri.getQueryParameter("state")
        val expectedState = pendingOAuthState
        val verifier = pendingCodeVerifier
        val clientId = credentialStore.getGoogleOAuthClientId()?.trim()

        if (code.isNullOrBlank() || verifier.isNullOrBlank() || clientId.isNullOrBlank()) {
            val msg = "OAuth session expired or invalid redirect. Please tap Connect Google Drive again."
            _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
            return@withContext Result.failure(IllegalStateException(msg))
        }
        if (expectedState != null && returnedState != expectedState) {
            val msg = "OAuth security state mismatch. Please retry connecting."
            _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
            return@withContext Result.failure(SecurityException(msg))
        }

        _state.update { it.copy(isBusy = true, lastError = null, progressMessage = "Exchanging OAuth token securely...") }

        try {
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("code", code)
                .add("code_verifier", verifier)
                .add("grant_type", "authorization_code")
                .add("redirect_uri", REDIRECT_URI)
                .build()
            val req = Request.Builder().url(GOOGLE_TOKEN_ENDPOINT).post(form).build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = extractGoogleError(body) ?: "HTTP ${resp.code}"
                    val msg = "Google token exchange failed: $detail"
                    _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val json = JSONObject(body)
                val accessToken = json.optString("access_token")
                val refreshToken = json.optString("refresh_token").ifBlank { null }
                val expiresInSec = json.optLong("expires_in", 3600L)
                val scope = json.optString("scope", pendingRequestedScope.orEmpty())
                if (accessToken.isBlank()) {
                    val msg = "Google returned an empty access token."
                    _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val expiresAt = System.currentTimeMillis() + (expiresInSec - 60L).coerceAtLeast(60L) * 1000L
                val email = fetchConnectedAccountEmail(accessToken)
                credentialStore.saveDriveTokens(
                    accessToken = accessToken,
                    refreshToken = refreshToken,
                    expiresAtMs = expiresAt,
                    accountEmail = email,
                    grantedScope = scope
                )
                pendingCodeVerifier = null
                pendingOAuthState = null

                _state.update {
                    it.copy(
                        isConnected = true,
                        accountEmail = email ?: credentialStore.getDriveAccountEmail(),
                        grantedScope = scope,
                        isBusy = false,
                        progressMessage = "Connected to Google Drive${if (!email.isNullOrBlank()) " ($email)" else ""}",
                        lastError = null
                    )
                }
                listBackupFiles()
                Result.success(email ?: "Connected")
            }
        } catch (e: Exception) {
            val msg = "Connection error during Google Drive sign-in: ${e.message ?: "network error"}"
            _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
            Result.failure(e)
        }
    }

    suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        val token = credentialStore.getDriveAccessToken()
        if (!token.isNullOrBlank()) {
            try {
                val form = FormBody.Builder().add("token", token).build()
                http.newCall(Request.Builder().url(GOOGLE_REVOKE_ENDPOINT).post(form).build()).execute().close()
            } catch (_: Exception) {
                // Local disconnect still succeeds offline
            }
        }
        credentialStore.clearDriveSession()
        _state.update {
            it.copy(
                isConnected = false,
                accountEmail = null,
                grantedScope = "",
                backups = emptyList(),
                isBusy = false,
                progressMessage = "Disconnected from Google Drive",
                lastError = null
            )
        }
    }

    suspend fun listBackupFiles(): Result<List<DriveBackupFile>> = withContext(Dispatchers.IO) {
        val token = getValidAccessToken().getOrElse { err ->
            _state.update { it.copy(isBusy = false, lastError = err.message, progressMessage = null) }
            return@withContext Result.failure(err)
        }
        _state.update { it.copy(isBusy = true, lastError = null, progressMessage = "Fetching Google Drive backups...") }

        try {
            val url = Uri.parse(DRIVE_FILES_ENDPOINT).buildUpon()
                .appendQueryParameter("spaces", "appDataFolder")
                .appendQueryParameter("fields", "files(id,name,modifiedTime,size,appProperties)")
                .appendQueryParameter("orderBy", "modifiedTime desc")
                .appendQueryParameter("pageSize", "30")
                .build()
                .toString()

            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = extractGoogleError(body) ?: "HTTP ${resp.code}"
                    val msg = if (resp.code == 401) {
                        "Google Drive session expired. Please reconnect your account."
                    } else {
                        "Could not list Drive backups: $detail"
                    }
                    _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
                    return@withContext Result.failure(IllegalStateException(msg))
                }

                val filesArr = JSONObject(body).optJSONArray("files") ?: JSONArray()
                val result = mutableListOf<DriveBackupFile>()
                for (i in 0 until filesArr.length()) {
                    val f = filesArr.optJSONObject(i) ?: continue
                    val appProps = f.optJSONObject("appProperties")
                    result.add(
                        DriveBackupFile(
                            id = f.optString("id"),
                            name = f.optString("name", "Aura_Player_Backup"),
                            modifiedTime = f.optString("modifiedTime", ""),
                            sizeBytes = f.optString("size", "0").toLongOrNull() ?: 0L,
                            isAppDataFolder = true,
                            backupScope = appProps?.optString("auraBackupScope", "").orEmpty(),
                            originalCreatedAtMs = appProps?.optString("originalCreatedAtMs", "0")?.toLongOrNull() ?: 0L,
                            backupVersion = appProps?.optString("backupVersion", "1")?.toIntOrNull() ?: 1,
                            dataUpdatedAtMs = appProps?.optString("dataUpdatedAtMs", "0")?.toLongOrNull() ?: 0L
                        )
                    )
                }
                _state.update {
                    it.copy(
                        isBusy = false,
                        backups = result,
                        progressMessage = "Found ${result.size} backup(s) on Google Drive",
                        lastError = null
                    )
                }
                Result.success(result)
            }
        } catch (e: Exception) {
            val msg = "Network error listing Drive backups: ${e.message ?: "offline"}"
            _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
            Result.failure(e)
        }
    }

    /**
     * Uploads a structured UTF-8 JSON backup to the private appDataFolder using
     * Google Drive Resumable Upload + mandatory post-upload remote byte-size verification.
     */
    suspend fun uploadBackupJson(
        fileName: String,
        jsonContent: String,
        overwriteFileId: String? = null,
        backupScope: String? = null,
        originalCreatedAtMs: Long = System.currentTimeMillis(),
        onProgress: (Float) -> Unit = {}
    ): Result<DriveBackupFile> {
        val bytes = jsonContent.toByteArray(Charsets.UTF_8)
        return uploadBackupBytes(
            fileName = fileName,
            content = bytes,
            mimeType = "application/json; charset=UTF-8",
            overwriteFileId = overwriteFileId,
            backupScope = backupScope,
            originalCreatedAtMs = originalCreatedAtMs,
            onProgress = onProgress
        )
    }

    suspend fun downloadBackupJson(fileId: String): Result<String> = withContext(Dispatchers.IO) {
        val token = getValidAccessToken().getOrElse { err ->
            _state.update { it.copy(isBusy = false, lastError = err.message, progressMessage = null) }
            return@withContext Result.failure(err)
        }
        _state.update { it.copy(isBusy = true, lastError = null, progressMessage = "Downloading backup from Google Drive...") }

        try {
            val req = Request.Builder()
                .url("$DRIVE_FILES_ENDPOINT/$fileId?alt=media")
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = extractGoogleError(body) ?: "HTTP ${resp.code}"
                    val msg = if (resp.code == 401) {
                        "Google Drive session expired. Please reconnect your account."
                    } else {
                        "Drive download failed: $detail"
                    }
                    _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                if (body.isEmpty()) {
                    val msg = "Downloaded backup file is empty (0 bytes)."
                    _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                _state.update { it.copy(isBusy = false, progressMessage = "Backup downloaded", lastError = null) }
                Result.success(body)
            }
        } catch (e: Exception) {
            val msg = "Backup download error: ${e.message ?: "network error"}"
            _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
            Result.failure(e)
        }
    }

    /**
     * Uploads a binary `.aura` archive (or UTF-8 JSON backup) to Google Drive `appDataFolder`
     * via the official **Resumable Upload Protocol** (`uploadType=resumable`).
     *
     * Reliability guarantees:
     *  1. Rejects 0-byte local payloads immediately before touching the network.
     *  2. Streams bytes with explicit `Content-Length` and real-time progress callbacks.
     *  3. Prevents duplicate files by reusing the existing Drive file for [backupScope] ("notebook"/"hisab").
     *  4. Embeds [originalCreatedAtMs] in Drive `appProperties` so backup dates never drift.
     *  5. Verifies remote file size via `GET /drive/v3/files/{id}?fields=id,name,size,modifiedTime,appProperties`.
     *  6. Retries safely on transient errors or 0-byte remote responses (deletes corrupt newly created file).
     *  7. NEVER reports success until `remoteSize > 0L && remoteSize == content.size.toLong()`.
     */
    suspend fun uploadBackupBytes(
        fileName: String,
        content: ByteArray,
        mimeType: String = AuraArchiveCodec.MIME_TYPE_AURA,
        overwriteFileId: String? = null,
        backupScope: String? = null,
        originalCreatedAtMs: Long = System.currentTimeMillis(),
        backupVersion: Int = 1,
        dataUpdatedAtMs: Long = originalCreatedAtMs,
        onProgress: (Float) -> Unit = {}
    ): Result<DriveBackupFile> = withContext(Dispatchers.IO) {
        if (content.isEmpty()) {
            val msg = "Cannot upload an empty backup file (0 bytes)."
            _state.update { it.copy(isBusy = false, transferProgress = null, lastError = msg, progressMessage = null) }
            return@withContext Result.failure(IllegalArgumentException(msg))
        }

        val token = getValidAccessToken().getOrElse { err ->
            _state.update { it.copy(isBusy = false, transferProgress = null, lastError = err.message, progressMessage = null) }
            return@withContext Result.failure(err)
        }

        cancelRequested.set(false)
        val expectedBytes = content.size.toLong()
        val safeMime = mimeType.ifBlank { "application/octet-stream" }
        val cleanScope = backupScope?.trim()?.lowercase().orEmpty()
        val canonicalName = DriveUploadVerifier.permanentFileNameForScope(cleanScope) ?: fileName
        val safeVersion = backupVersion.coerceAtLeast(1)

        // Resolve existing permanent Drive file ID (saved slot ID first, then scope/name lookup)
        // so repeated uploads ALWAYS update the same Drive file instead of creating duplicates.
        val resolvedExistingId = if (!overwriteFileId.isNullOrBlank()) {
            overwriteFileId
        } else if (cleanScope.isNotEmpty()) {
            findExistingBackupFileIdForScope(token, cleanScope, canonicalName)
        } else {
            findExistingBackupFileIdByName(token, canonicalName)
        }
        var targetFileId: String? = resolvedExistingId

        _state.update {
            it.copy(
                isBusy = true,
                transferProgress = 0.05f,
                lastError = null,
                progressMessage = "Preparing upload ($expectedBytes bytes)..."
            )
        }
        onProgress(0.05f)

        var lastFailure: Exception? = null
        val maxAttempts = 3

        for (attempt in 1..maxAttempts) {
            if (cancelRequested.get()) {
                return@withContext Result.failure(IOException("Upload cancelled by user."))
            }

            try {
                if (attempt > 1) {
                    val backoffMs = if (attempt == 2) 600L else 1_400L
                    _state.update {
                        it.copy(progressMessage = "Retrying upload (attempt $attempt of $maxAttempts)...")
                    }
                    delay(backoffMs)
                }

                // Step 1: Initiate resumable upload session (PATCH existing ID or POST once if missing)
                val metadata = JSONObject().apply {
                    put("name", canonicalName)
                    if (targetFileId == null) {
                        put("parents", JSONArray(listOf("appDataFolder")))
                    }
                    val appProps = JSONObject().apply {
                        if (cleanScope.isNotEmpty()) put("auraBackupScope", cleanScope)
                        put("originalCreatedAtMs", originalCreatedAtMs.toString())
                        put("dataUpdatedAtMs", dataUpdatedAtMs.toString())
                        put("backupVersion", safeVersion.toString())
                        put("expectedSizeBytes", expectedBytes.toString())
                        put("lastBackupDisplay", DriveUploadVerifier.formatBackupDateTime(dataUpdatedAtMs))
                    }
                    put("appProperties", appProps)
                }.toString()

                val initUrl = if (targetFileId != null) {
                    "$DRIVE_UPLOAD_ENDPOINT/$targetFileId?uploadType=resumable&fields=id,name,modifiedTime,size,appProperties"
                } else {
                    "$DRIVE_UPLOAD_ENDPOINT?uploadType=resumable&fields=id,name,modifiedTime,size,appProperties"
                }

                val initReqBuilder = Request.Builder()
                    .url(initUrl)
                    .header("Authorization", "Bearer $token")
                    .header("X-Upload-Content-Type", safeMime)
                    .header("X-Upload-Content-Length", expectedBytes.toString())
                val initBody = metadata.toRequestBody("application/json; charset=UTF-8".toMediaType())
                val initReq = if (targetFileId != null) initReqBuilder.patch(initBody).build() else initReqBuilder.post(initBody).build()

                val initCall = http.newCall(initReq)
                activeCall = initCall
                val sessionUri = initCall.execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val errBody = resp.body?.string().orEmpty()
                        val detail = extractGoogleError(errBody) ?: "HTTP ${resp.code}"
                        if (resp.code == 401) {
                            throw IllegalStateException("Google Drive session expired. Please reconnect your account.")
                        }
                        if (resp.code == 404 && targetFileId != null) {
                            // Previously saved file was removed externally; clear stale target and retry once
                            targetFileId = if (cleanScope.isNotEmpty()) {
                                findExistingBackupFileIdForScope(token, cleanScope, canonicalName)
                                    ?.takeUnless { it == targetFileId }
                            } else {
                                null
                            }
                            throw IOException("Existing Drive backup file not found; creating permanent replacement.")
                        }
                        throw IOException("Failed to start resumable upload: $detail")
                    }
                    resp.header("Location")?.takeIf { it.isNotBlank() }
                        ?: throw IOException("Google Drive did not return a resumable upload URL.")
                }

                // Step 2: Stream actual byte payload with exact Content-Length & progress tracking
                _state.update {
                    it.copy(
                        transferProgress = 0.15f,
                        progressMessage = if (targetFileId != null) "Updating $canonicalName..." else "Uploading $canonicalName..."
                    )
                }
                onProgress(0.15f)

                val streamingBody = object : RequestBody() {
                    override fun contentType(): MediaType = safeMime.toMediaType()
                    override fun contentLength(): Long = expectedBytes
                    override fun writeTo(sink: BufferedSink) {
                        val chunkSize = 64 * 1024
                        var offset = 0
                        while (offset < content.size) {
                            if (cancelRequested.get()) {
                                throw IOException("Upload cancelled by user.")
                            }
                            val toWrite = minOf(chunkSize, content.size - offset)
                            sink.write(content, offset, toWrite)
                            offset += toWrite
                            val fraction = (0.15f + 0.70f * (offset.toFloat() / expectedBytes.toFloat())).coerceIn(0.15f, 0.85f)
                            onProgress(fraction)
                            _state.update { it.copy(transferProgress = fraction) }
                        }
                        sink.flush()
                    }
                }

                val putReq = Request.Builder()
                    .url(sessionUri)
                    .header("Content-Length", expectedBytes.toString())
                    .header("Content-Type", safeMime)
                    .put(streamingBody)
                    .build()

                val putCall = http.newCall(putReq)
                activeCall = putCall
                val uploadedId = putCall.execute().use { resp ->
                    val respBody = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val detail = extractGoogleError(respBody) ?: "HTTP ${resp.code}"
                        throw IOException("Upload stream failed: $detail")
                    }
                    val obj = JSONObject(respBody)
                    obj.optString("id").takeIf { it.isNotBlank() }
                        ?: throw IOException("Drive upload did not return a valid file ID.")
                }

                // Step 3: Mandatory remote verification (NEVER trust upload response blindly!)
                _state.update {
                    it.copy(
                        transferProgress = 0.92f,
                        progressMessage = "Verifying uploaded file size on Google Drive..."
                    )
                }
                onProgress(0.92f)

                val verifiedMeta = verifyRemoteFileMetadata(token, uploadedId)
                val remoteSize = verifiedMeta?.sizeBytes
                if (!DriveUploadVerifier.isVerifiedRemoteSize(expectedBytes, remoteSize)) {
                    // Clean up broken 0-byte or partial remote file ONLY if it was newly created in this attempt
                    if (targetFileId == null) {
                        runCatching { deleteRemoteFileQuietly(token, uploadedId) }
                    }
                    throw IOException(
                        "Remote size verification failed (expected $expectedBytes bytes, Drive reported ${remoteSize ?: "unknown"} bytes)."
                    )
                }

                activeCall = null
                val confirmedFile = verifiedMeta!!
                val verifiedAt = System.currentTimeMillis()
                onProgress(1f)
                _state.update {
                    it.copy(
                        isBusy = false,
                        transferProgress = 1f,
                        lastSuccessfulBackupAtMs = verifiedAt,
                        lastVerifiedUploadBytes = confirmedFile.sizeBytes,
                        progressMessage = "Verified upload: ${confirmedFile.name} (${confirmedFile.sizeBytes} bytes)",
                        lastError = null
                    )
                }
                listBackupFiles()
                return@withContext Result.success(confirmedFile)
            } catch (e: Exception) {
                activeCall = null
                lastFailure = e
                if (cancelRequested.get() || e.message?.contains("session expired", ignoreCase = true) == true) {
                    break
                }
            }
        }

        val errMsg = if (cancelRequested.get()) {
            "Upload cancelled."
        } else {
            "Backup upload failed after verification: ${lastFailure?.message ?: "check internet connection"}"
        }
        _state.update {
            it.copy(
                isBusy = false,
                transferProgress = null,
                lastError = errMsg,
                progressMessage = null
            )
        }
        Result.failure(lastFailure ?: IOException(errMsg))
    }

    private fun findExistingBackupFileIdForScope(
        token: String,
        scope: String,
        permanentName: String
    ): String? {
        val byScope = try {
            val query = "appProperties has { key='auraBackupScope' and value='$scope' } and trashed = false"
            val url = Uri.parse(DRIVE_FILES_ENDPOINT).buildUpon()
                .appendQueryParameter("spaces", "appDataFolder")
                .appendQueryParameter("q", query)
                .appendQueryParameter("fields", "files(id,name,modifiedTime,size)")
                .appendQueryParameter("orderBy", "modifiedTime desc")
                .appendQueryParameter("pageSize", "5")
                .build()
                .toString()

            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val files = JSONObject(resp.body?.string().orEmpty()).optJSONArray("files") ?: return@use null
                if (files.length() == 0) return@use null
                files.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
        return byScope ?: findExistingBackupFileIdByName(token, permanentName)
    }

    private fun findExistingBackupFileIdByName(token: String, exactName: String): String? {
        if (exactName.isBlank()) return null
        return try {
            val escaped = exactName.replace("'", "\\'")
            val query = "name = '$escaped' and trashed = false"
            val url = Uri.parse(DRIVE_FILES_ENDPOINT).buildUpon()
                .appendQueryParameter("spaces", "appDataFolder")
                .appendQueryParameter("q", query)
                .appendQueryParameter("fields", "files(id,name,modifiedTime,size)")
                .appendQueryParameter("orderBy", "modifiedTime desc")
                .appendQueryParameter("pageSize", "5")
                .build()
                .toString()

            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val files = JSONObject(resp.body?.string().orEmpty()).optJSONArray("files") ?: return null
                if (files.length() == 0) return null
                files.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun verifyRemoteFileMetadata(token: String, fileId: String): DriveBackupFile? {
        val url = Uri.parse("$DRIVE_FILES_ENDPOINT/$fileId").buildUpon()
            .appendQueryParameter("fields", "id,name,modifiedTime,size,appProperties")
            .build()
            .toString()
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        return http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val obj = JSONObject(resp.body?.string().orEmpty())
            val sizeStr = obj.optString("size", "")
            val parsedSize = sizeStr.toLongOrNull() ?: return null
            val appProps = obj.optJSONObject("appProperties")
            DriveBackupFile(
                id = obj.optString("id", fileId),
                name = obj.optString("name", "Aura_Player_Backup"),
                modifiedTime = obj.optString("modifiedTime", ""),
                sizeBytes = parsedSize,
                isAppDataFolder = true,
                backupScope = appProps?.optString("auraBackupScope", "").orEmpty(),
                originalCreatedAtMs = appProps?.optString("originalCreatedAtMs", "0")?.toLongOrNull() ?: 0L,
                backupVersion = appProps?.optString("backupVersion", "1")?.toIntOrNull() ?: 1,
                dataUpdatedAtMs = appProps?.optString("dataUpdatedAtMs", "0")?.toLongOrNull() ?: 0L
            )
        }
    }

    private fun deleteRemoteFileQuietly(token: String, fileId: String) {
        val req = Request.Builder()
            .url("$DRIVE_FILES_ENDPOINT/$fileId")
            .header("Authorization", "Bearer $token")
            .delete()
            .build()
        http.newCall(req).execute().use { /* ignore cleanup response */ }
    }

    /**
     * Downloads raw bytes for a `.aura` ZIP archive or legacy `.json` backup from Google Drive.
     */
    suspend fun downloadBackupBytes(fileId: String): Result<ByteArray> = withContext(Dispatchers.IO) {
        val token = getValidAccessToken().getOrElse { err ->
            _state.update { it.copy(isBusy = false, lastError = err.message, progressMessage = null) }
            return@withContext Result.failure(err)
        }
        _state.update { it.copy(isBusy = true, lastError = null, progressMessage = "Downloading backup from Google Drive...") }

        try {
            val req = Request.Builder()
                .url("$DRIVE_FILES_ENDPOINT/$fileId?alt=media")
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val detail = extractGoogleError(body) ?: "HTTP ${resp.code}"
                    val msg = if (resp.code == 401) {
                        "Google Drive session expired. Please reconnect your account."
                    } else {
                        "Drive download failed: $detail"
                    }
                    _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val bytes = resp.body?.bytes() ?: ByteArray(0)
                if (bytes.isEmpty()) {
                    val msg = "Downloaded backup file is empty."
                    _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                _state.update { it.copy(isBusy = false, progressMessage = "Backup downloaded", lastError = null) }
                Result.success(bytes)
            }
        } catch (e: Exception) {
            val msg = "Backup download error: ${e.message ?: "network error"}"
            _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
            Result.failure(e)
        }
    }

    /**
     * Permanently deletes a selected backup file from Google Drive `appDataFolder`.
     */
    suspend fun deleteBackupFile(fileId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val token = getValidAccessToken().getOrElse { err ->
            _state.update { it.copy(isBusy = false, lastError = err.message, progressMessage = null) }
            return@withContext Result.failure(err)
        }
        _state.update { it.copy(isBusy = true, lastError = null, progressMessage = "Deleting backup from Google Drive...") }

        try {
            val req = Request.Builder()
                .url("$DRIVE_FILES_ENDPOINT/$fileId")
                .header("Authorization", "Bearer $token")
                .delete()
                .build()

            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 204) {
                    val body = resp.body?.string().orEmpty()
                    val detail = extractGoogleError(body) ?: "HTTP ${resp.code}"
                    val msg = if (resp.code == 401) {
                        "Google Drive session expired. Please reconnect your account."
                    } else {
                        "Could not delete Drive backup: $detail"
                    }
                    _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                _state.update { it.copy(isBusy = false, progressMessage = "Backup deleted from Google Drive", lastError = null) }
                listBackupFiles()
                Result.success(Unit)
            }
        } catch (e: Exception) {
            val msg = "Drive delete error: ${e.message ?: "network error"}"
            _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
            Result.failure(e)
        }
    }

    /**
     * Optional upload for personal media/documents (Video, Audio, Image, Document).
     * Requires the user to have granted optional `drive.file` scope; clearly explains if scope/size prevents upload.
     */
    suspend fun uploadMediaFileFromUri(
        uri: Uri,
        displayName: String,
        mimeType: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val granted = credentialStore.getDriveGrantedScope()
        if (!granted.contains("drive.file")) {
            val msg = "Media uploads require enabling \"Include Media Uploads (drive.file)\" and reconnecting Google Drive. Notebook & My Hisaab backups still work with minimum appDataFolder scope."
            _state.update { it.copy(lastError = msg, progressMessage = null) }
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val token = getValidAccessToken().getOrElse { err ->
            _state.update { it.copy(isBusy = false, lastError = err.message, progressMessage = null) }
            return@withContext Result.failure(err)
        }

        _state.update { it.copy(isBusy = true, lastError = null, progressMessage = "Uploading $displayName...") }

        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                val raw = stream.readBytes()
                if (raw.size > MAX_SINGLE_MEDIA_UPLOAD_BYTES) {
                    val msg = "File exceeds 25 MB single-request limit (${raw.size / (1024 * 1024)} MB). Choose a smaller media file or upload large videos directly in Google Drive."
                    _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                raw
            } ?: return@withContext Result.failure(IllegalStateException("Could not read selected file."))

            val metadata = JSONObject().apply {
                put("name", displayName)
                put("description", "Uploaded from Aura Player personal app")
            }.toString()

            val mediaType = (mimeType.ifBlank { "application/octet-stream" }).toMediaType()
            val multipart = MultipartBody.Builder()
                .setType("multipart/related".toMediaType())
                .addPart(metadata.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .addPart(bytes.toRequestBody(mediaType))
                .build()

            val req = Request.Builder()
                .url("$DRIVE_UPLOAD_ENDPOINT?uploadType=multipart&fields=id,name")
                .header("Authorization", "Bearer $token")
                .post(multipart)
                .build()

            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = extractGoogleError(body) ?: "HTTP ${resp.code}"
                    val msg = "Media upload failed: $detail"
                    _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val uploadedName = JSONObject(body).optString("name", displayName)
                _state.update {
                    it.copy(
                        isBusy = false,
                        progressMessage = "Uploaded to Google Drive: $uploadedName",
                        lastError = null
                    )
                }
                Result.success(uploadedName)
            }
        } catch (e: Exception) {
            val msg = "Media upload error: ${e.message ?: "network error"}"
            _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
            Result.failure(e)
        }
    }

    private fun getValidAccessToken(): Result<String> {
        val currentToken = credentialStore.getDriveAccessToken()
        val expiresAt = credentialStore.getDriveExpiresAtMs()
        if (!currentToken.isNullOrBlank() && System.currentTimeMillis() < expiresAt) {
            return Result.success(currentToken)
        }

        val refreshToken = credentialStore.getDriveRefreshToken()
        val clientId = credentialStore.getGoogleOAuthClientId()?.trim()
        if (refreshToken.isNullOrBlank() || clientId.isNullOrBlank()) {
            return Result.failure(IllegalStateException("Google Drive token expired. Please reconnect your Google account."))
        }

        return try {
            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("refresh_token", refreshToken)
                .add("grant_type", "refresh_token")
                .build()
            val req = Request.Builder().url(GOOGLE_TOKEN_ENDPOINT).post(form).build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = extractGoogleError(body) ?: "HTTP ${resp.code}"
                    return Result.failure(IllegalStateException("Session refresh failed ($detail). Please reconnect Google Drive."))
                }
                val json = JSONObject(body)
                val newToken = json.optString("access_token")
                val expiresIn = json.optLong("expires_in", 3600L)
                if (newToken.isBlank()) {
                    return Result.failure(IllegalStateException("Could not refresh Google Drive token."))
                }
                credentialStore.saveDriveTokens(
                    accessToken = newToken,
                    refreshToken = refreshToken,
                    expiresAtMs = System.currentTimeMillis() + (expiresIn - 60L).coerceAtLeast(60L) * 1000L,
                    accountEmail = credentialStore.getDriveAccountEmail(),
                    grantedScope = credentialStore.getDriveGrantedScope()
                )
                Result.success(newToken)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Offline or network error refreshing token: ${e.message}"))
        }
    }

    private fun fetchConnectedAccountEmail(accessToken: String): String? {
        return try {
            val req = Request.Builder()
                .url(GOOGLE_USERINFO_ENDPOINT)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                JSONObject(resp.body?.string().orEmpty()).optString("email").ifBlank { null }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractGoogleError(body: String): String? {
        return try {
            val obj = JSONObject(body)
            obj.optString("error_description").ifBlank {
                obj.optJSONObject("error")?.optString("message")?.ifBlank { null }
                    ?: obj.optString("error").ifBlank { null }
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val REDIRECT_URI = "com.example:/oauth2redirect"
        const val SCOPE_DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
        const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
        const val SCOPE_USERINFO_EMAIL = "https://www.googleapis.com/auth/userinfo.email"

        private const val GOOGLE_AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
        private const val GOOGLE_TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
        private const val GOOGLE_REVOKE_ENDPOINT = "https://oauth2.googleapis.com/revoke"
        private const val GOOGLE_USERINFO_ENDPOINT = "https://www.googleapis.com/oauth2/v2/userinfo"
        private const val DRIVE_FILES_ENDPOINT = "https://www.googleapis.com/drive/v3/files"
        private const val DRIVE_UPLOAD_ENDPOINT = "https://www.googleapis.com/upload/drive/v3/files"
        private const val MAX_SINGLE_MEDIA_UPLOAD_BYTES = 25 * 1024 * 1024 // 25 MB safety cap

        fun generatePkceVerifier(): String {
            val bytes = ByteArray(32)
            SecureRandom().nextBytes(bytes)
            return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }

        fun computePkceChallenge(verifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
            return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }
    }
}
