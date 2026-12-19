package com.example.drive

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.example.security.SecureCredentialStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class DriveBackupFile(
    val id: String,
    val name: String,
    val modifiedTime: String,
    val sizeBytes: Long,
    val isAppDataFolder: Boolean
)

data class DriveConnectionState(
    val isConnected: Boolean = false,
    val accountEmail: String? = null,
    val grantedScope: String = "",
    val clientIdConfigured: Boolean = false,
    val isBusy: Boolean = false,
    val progressMessage: String? = null,
    val lastError: String? = null,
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
                .appendQueryParameter("fields", "files(id,name,modifiedTime,size)")
                .appendQueryParameter("orderBy", "modifiedTime desc")
                .appendQueryParameter("pageSize", "25")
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
                    result.add(
                        DriveBackupFile(
                            id = f.optString("id"),
                            name = f.optString("name", "aura_backup.json"),
                            modifiedTime = f.optString("modifiedTime", ""),
                            sizeBytes = f.optString("size", "0").toLongOrNull() ?: 0L,
                            isAppDataFolder = true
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
     * Uploads a structured JSON backup to the private appDataFolder.
     * If [overwriteFileId] is provided, updates that existing Drive file; otherwise creates a new timestamped file.
     */
    suspend fun uploadBackupJson(
        fileName: String,
        jsonContent: String,
        overwriteFileId: String? = null
    ): Result<DriveBackupFile> = withContext(Dispatchers.IO) {
        val token = getValidAccessToken().getOrElse { err ->
            _state.update { it.copy(isBusy = false, lastError = err.message, progressMessage = null) }
            return@withContext Result.failure(err)
        }
        _state.update { it.copy(isBusy = true, lastError = null, progressMessage = "Uploading backup to Google Drive...") }

        try {
            val metadata = JSONObject().apply {
                put("name", fileName)
                if (overwriteFileId == null) {
                    put("parents", JSONArray(listOf("appDataFolder")))
                }
            }.toString()

            val multipart = MultipartBody.Builder()
                .setType("multipart/related".toMediaType())
                .addPart(metadata.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .addPart(jsonContent.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()

            val uploadUrl = if (overwriteFileId != null) {
                "$DRIVE_UPLOAD_ENDPOINT/$overwriteFileId?uploadType=multipart&fields=id,name,modifiedTime,size"
            } else {
                "$DRIVE_UPLOAD_ENDPOINT?uploadType=multipart&fields=id,name,modifiedTime,size"
            }

            val reqBuilder = Request.Builder()
                .url(uploadUrl)
                .header("Authorization", "Bearer $token")
            val req = if (overwriteFileId != null) {
                reqBuilder.patch(multipart).build()
            } else {
                reqBuilder.post(multipart).build()
            }

            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = extractGoogleError(body) ?: "HTTP ${resp.code}"
                    val msg = "Drive backup upload failed: $detail"
                    _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val obj = JSONObject(body)
                val uploaded = DriveBackupFile(
                    id = obj.optString("id"),
                    name = obj.optString("name", fileName),
                    modifiedTime = obj.optString("modifiedTime", ""),
                    sizeBytes = obj.optString("size", jsonContent.length.toString()).toLongOrNull()
                        ?: jsonContent.length.toLong(),
                    isAppDataFolder = true
                )
                _state.update {
                    it.copy(
                        isBusy = false,
                        progressMessage = "Backup uploaded: ${uploaded.name}",
                        lastError = null
                    )
                }
                listBackupFiles()
                Result.success(uploaded)
            }
        } catch (e: Exception) {
            val msg = "Backup upload error: ${e.message ?: "check internet connection"}"
            _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
            Result.failure(e)
        }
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
                    val msg = "Drive download failed: $detail"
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
     * Uploads a binary `.aura` ZIP archive (or any backup payload) to Google Drive `appDataFolder`.
     * Never reports success until HTTP 2xx finishes and Drive confirms the file metadata.
     */
    suspend fun uploadBackupBytes(
        fileName: String,
        content: ByteArray,
        mimeType: String = AuraArchiveCodec.MIME_TYPE_AURA,
        overwriteFileId: String? = null,
        onProgress: (Float) -> Unit = {}
    ): Result<DriveBackupFile> = withContext(Dispatchers.IO) {
        if (content.isEmpty()) {
            val msg = "Cannot upload an empty backup file."
            _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
            return@withContext Result.failure(IllegalArgumentException(msg))
        }
        val token = getValidAccessToken().getOrElse { err ->
            _state.update { it.copy(isBusy = false, lastError = err.message, progressMessage = null) }
            return@withContext Result.failure(err)
        }

        onProgress(0.15f)
        _state.update { it.copy(isBusy = true, lastError = null, progressMessage = "Uploading $fileName to Google Drive...") }

        try {
            val metadata = JSONObject().apply {
                put("name", fileName)
                if (overwriteFileId == null) {
                    put("parents", JSONArray(listOf("appDataFolder")))
                }
            }.toString()

            val multipart = MultipartBody.Builder()
                .setType("multipart/related".toMediaType())
                .addPart(metadata.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .addPart(content.toRequestBody(mimeType.ifBlank { "application/octet-stream" }.toMediaType()))
                .build()

            val uploadUrl = if (overwriteFileId != null) {
                "$DRIVE_UPLOAD_ENDPOINT/$overwriteFileId?uploadType=multipart&fields=id,name,modifiedTime,size"
            } else {
                "$DRIVE_UPLOAD_ENDPOINT?uploadType=multipart&fields=id,name,modifiedTime,size"
            }

            val reqBuilder = Request.Builder()
                .url(uploadUrl)
                .header("Authorization", "Bearer $token")
            val req = if (overwriteFileId != null) {
                reqBuilder.patch(multipart).build()
            } else {
                reqBuilder.post(multipart).build()
            }

            onProgress(0.45f)
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = extractGoogleError(body) ?: "HTTP ${resp.code}"
                    val msg = "Drive backup upload failed: $detail"
                    _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val obj = JSONObject(body)
                val uploadedId = obj.optString("id")
                if (uploadedId.isBlank()) {
                    val msg = "Drive upload did not return a valid file ID."
                    _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val uploaded = DriveBackupFile(
                    id = uploadedId,
                    name = obj.optString("name", fileName),
                    modifiedTime = obj.optString("modifiedTime", ""),
                    sizeBytes = obj.optString("size", content.size.toString()).toLongOrNull()
                        ?: content.size.toLong(),
                    isAppDataFolder = true
                )
                onProgress(1f)
                _state.update {
                    it.copy(
                        isBusy = false,
                        progressMessage = "Uploaded ${uploaded.name} to Google Drive",
                        lastError = null
                    )
                }
                listBackupFiles()
                Result.success(uploaded)
            }
        } catch (e: Exception) {
            val msg = "Backup upload error: ${e.message ?: "check internet connection"}"
            _state.update { it.copy(isBusy = false, lastError = msg, progressMessage = null) }
            Result.failure(e)
        }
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
                    val msg = "Drive download failed: $detail"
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
                    val msg = "Could not delete Drive backup: $detail"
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
