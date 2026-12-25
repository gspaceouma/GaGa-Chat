package app.gagachat.feature.settings.backup

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gagachat.core.common.result.AppResult
import app.gagachat.core.data.repository.AuthRepository
import app.gagachat.core.data.repository.LinkedGoogleAccount
import app.gagachat.core.network.config.SupabaseConfig
import app.gagachat.feature.auth.presentation.login.GoogleCredentialSignIn
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.delete
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readAvailable
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class DriveBackupItem(val id: String, val name: String, val sizeBytes: Long?, val modifiedTime: String?)
data class BackupRestorePreview(val backupName: String, val pageCount: Int, val rowCount: Long, val mediaObjectCount: Int, val mediaBytes: Long, val sections: Map<String, Long>, val completedAtEpochMillis: Long)

data class BackupRestoreUiState(
    val isLoading: Boolean = true,
    val isLinking: Boolean = false,
    val isAuthorizingDrive: Boolean = false,
    val isCreatingBackup: Boolean = false,
    val lastBackupName: String? = null,
    val lastBackupBytes: Long? = null,
    val backups: List<DriveBackupItem> = emptyList(),
    val isLoadingBackups: Boolean = false,
    val deletingBackupId: String? = null,
    val inspectingBackupId: String? = null,
    val restorePreview: BackupRestorePreview? = null,
    val googleAccount: LinkedGoogleAccount? = null,
    val driveAuthorized: Boolean = false,
    val driveEmail: String? = null,
    val message: String? = null,
)

@Serializable
private data class GoogleDriveUserInfo(
    val sub: String,
    val email: String? = null,
    @SerialName("email_verified") val emailVerified: Boolean? = null,
)

@Serializable
private data class GoogleDriveFile(
    val id: String,
    val name: String? = null,
    val mimeType: String? = null,
    val size: String? = null,
    val modifiedTime: String? = null,
    val parents: List<String>? = null,
    val trashed: Boolean? = null,
)

@Serializable
private data class GoogleDriveFileList(
    val files: List<GoogleDriveFile> = emptyList(),
    val nextPageToken: String? = null,
)

@HiltViewModel
class BackupRestoreViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val httpClient: HttpClient,
    private val supabaseConfig: SupabaseConfig,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(BackupRestoreUiState())
    val state = _state.asStateFlow()

    // OAuth access tokens are intentionally memory-only. They are never written
    // to DataStore, Room, logs, or the GaGa backend.
    private var driveAccessToken: String? = null
    private var driveFolderId: String? = null

    init {
        refreshGoogleAccount()
    }

    fun refreshGoogleAccount() {
        if (_state.value.isLinking || _state.value.isAuthorizingDrive) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, message = null)
            when (val result = authRepository.getLinkedGoogleAccount()) {
                is AppResult.Success -> _state.value = _state.value.copy(
                    isLoading = false,
                    googleAccount = result.data,
                    message = null,
                )
                is AppResult.Failure -> _state.value = _state.value.copy(
                    isLoading = false,
                    message = "GaGa could not verify the linked Google account. Try again.",
                )
                AppResult.Loading -> Unit
            }
        }
    }

    fun linkGoogleAccount(activityContext: Context) {
        if (_state.value.isLinking || _state.value.googleAccount != null) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isLinking = true, message = null)
            try {
                val proof = GoogleCredentialSignIn.request(activityContext)
                when (val result = authRepository.linkGoogleIdentity(proof.idToken, proof.rawNonce)) {
                    is AppResult.Success -> {
                        when (val status = authRepository.getLinkedGoogleAccount()) {
                            is AppResult.Success -> _state.value = _state.value.copy(
                                isLoading = false,
                                googleAccount = status.data,
                                message = if (status.data == null) {
                                    "Google verification completed, but Supabase did not return a linked identity. Backup remains disabled."
                                } else {
                                    "Google account verified and linked to this GaGa account."
                                },
                            )
                            is AppResult.Failure -> _state.value = _state.value.copy(
                                message = "Google was linked, but GaGa could not reload its identity status. Reopen this screen to verify.",
                            )
                            AppResult.Loading -> Unit
                        }
                    }
                    is AppResult.Failure -> _state.value = _state.value.copy(
                        message = "Google could not be linked. Confirm Google Auth and manual identity linking are enabled in the GaGa Supabase project, then try again.",
                    )
                    AppResult.Loading -> Unit
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                _state.value = _state.value.copy(
                    message = "Google account selection or verification failed. No backup data was uploaded.",
                )
            } finally {
                _state.value = _state.value.copy(isLinking = false, isLoading = false)
            }
        }
    }

    /**
     * Requests only drive.file plus OIDC identity scopes. The user must explicitly
     * start this action; GaGa never asks for general Drive access.
     */
    fun requestDriveAuthorization(
        context: Context,
        launchResolution: (IntentSenderRequest) -> Unit,
    ) {
        if (_state.value.googleAccount == null || _state.value.isAuthorizingDrive) return
        val activity = context.findActivity()
        if (activity == null) {
            _state.value = _state.value.copy(message = "Open Backup & Restore from an active GaGa screen to connect Drive.")
            return
        }
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(
                listOf(
                    Scope(DRIVE_FILE_SCOPE),
                    Scope("openid"),
                    Scope("email"),
                ),
            )
            .build()
        _state.value = _state.value.copy(isAuthorizingDrive = true, message = null)
        Identity.getAuthorizationClient(activity).authorize(request)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pendingIntent = result.pendingIntent
                    if (pendingIntent == null) {
                        _state.value = _state.value.copy(
                            isAuthorizingDrive = false,
                            message = "Google did not return a Drive permission request. Try again.",
                        )
                    } else {
                        launchResolution(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
                    }
                } else {
                    verifyDriveAccount(result.accessToken)
                }
            }
            .addOnFailureListener {
                _state.value = _state.value.copy(
                    isAuthorizingDrive = false,
                    message = "Google Drive permission was not granted. No GaGa data was uploaded.",
                )
            }
    }

    fun handleDriveAuthorizationResult(
        context: Context,
        resultIntent: Intent?,
        resultOk: Boolean,
    ) {
        val activity = context.findActivity()
        if (!resultOk || resultIntent == null) {
            _state.value = _state.value.copy(
                isAuthorizingDrive = false,
                message = "Google Drive permission was cancelled. No GaGa data was uploaded.",
            )
            return
        }
        if (activity == null) {
            _state.value = _state.value.copy(
                isAuthorizingDrive = false,
                message = "GaGa could not complete Google Drive authorization.",
            )
            return
        }
        try {
            val result = Identity.getAuthorizationClient(activity)
                .getAuthorizationResultFromIntent(resultIntent)
            verifyDriveAccount(result.accessToken)
        } catch (_: Throwable) {
            _state.value = _state.value.copy(
                isAuthorizingDrive = false,
                message = "Google Drive authorization could not be verified.",
            )
        }
    }

    private fun verifyDriveAccount(accessToken: String?) {
        if (accessToken.isNullOrBlank()) {
            _state.value = _state.value.copy(
                isAuthorizingDrive = false,
                message = "Google did not provide a Drive access token. Try again.",
            )
            return
        }
        viewModelScope.launch {
            try {
                val linked = _state.value.googleAccount
                    ?: error("Link a Google identity to GaGa before connecting Drive.")
                val expectedSubject = linked.subject
                    ?: error("The linked Google identity has no stable subject. Relink Google before continuing.")
                val info = httpClient.get(USER_INFO_URL) {
                    header("Authorization", "Bearer $accessToken")
                }.body<GoogleDriveUserInfo>()
                require(info.emailVerified == true) { "The selected Google email is not verified." }
                require(info.sub == expectedSubject) {
                    "The selected Drive account does not match the Google account linked to GaGa."
                }
                val folder = findOrCreateBackupFolder(accessToken)
                driveAccessToken = accessToken
                driveFolderId = folder.id
                refreshDriveBackups()
                _state.value = _state.value.copy(
                    isAuthorizingDrive = false,
                    driveAuthorized = true,
                    driveEmail = info.email,
                    message = "Google Drive connected. The GaGa Chat Backups folder is ready.",
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                _state.value = _state.value.copy(
                    isAuthorizingDrive = false,
                    driveAuthorized = false,
                    driveEmail = null,
                    message = when {
                        failure.message?.contains("does not match") == true ->
                            "This is a different Google account. Connect the same verified Google account you linked to GaGa."
                        else -> "Google Drive could not be verified or the GaGa Chat Backups folder could not be created. Check Drive API access and try again."
                    },
                )
            }
        }
    }

    private suspend fun findOrCreateBackupFolder(accessToken: String): GoogleDriveFile {
        val query = "appProperties has { key='gagaBackupFolder' and value='v1' } and mimeType = '$FOLDER_MIME_TYPE' and trashed = false"
        val existing = httpClient.get(DRIVE_FILES_URL) {
            header("Authorization", "Bearer $accessToken")
            parameter("q", query)
            parameter("spaces", "drive")
            parameter("pageSize", 10)
            parameter("fields", "files(id,name,mimeType)")
        }.body<GoogleDriveFileList>().files.firstOrNull()
        if (existing != null) return existing

        return httpClient.post("$DRIVE_FILES_URL?fields=id,name,mimeType") {
            header("Authorization", "Bearer $accessToken")
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("name", BACKUP_FOLDER_NAME)
                    put("mimeType", FOLDER_MIME_TYPE)
                    put("parents", JsonArray(listOf(JsonPrimitive("root"))))
                    put("appProperties", buildJsonObject { put("gagaBackupFolder", "v1") })
                },
            )
        }.body()
    }

    /** Load only GaGa backup archives in the app-created Drive folder. */
    fun refreshDriveBackups() {
        val token = driveAccessToken
        val folderId = driveFolderId
        if (token.isNullOrBlank() || folderId.isNullOrBlank()) return
        if (_state.value.isLoadingBackups) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoadingBackups = true)
            try {
                val found = mutableListOf<DriveBackupItem>()
                var pageToken: String? = null
                var pageCount = 0
                do {
                    require(pageCount++ < MAX_DRIVE_LIST_PAGES) { "Google Drive returned too many backup pages." }
                    val response = httpClient.get(DRIVE_FILES_URL) {
                        header(HttpHeaders.Authorization, "Bearer $token")
                        parameter("q", "'$folderId' in parents and mimeType = '$BACKUP_MIME_TYPE' and trashed = false")
                        parameter("spaces", "drive")
                        parameter("pageSize", 100)
                        parameter("orderBy", "modifiedTime desc")
                        parameter("fields", "nextPageToken,files(id,name,mimeType,size,modifiedTime)")
                        pageToken?.let { parameter("pageToken", it) }
                    }.body<GoogleDriveFileList>()
                    response.files.forEach { file ->
                        if (file.id.isNotBlank() && file.mimeType == BACKUP_MIME_TYPE &&
                            file.name?.endsWith(".gagabackup") == true
                        ) {
                            found += DriveBackupItem(
                                id = file.id,
                                name = file.name,
                                sizeBytes = file.size?.toLongOrNull(),
                                modifiedTime = file.modifiedTime,
                            )
                        }
                    }
                    pageToken = response.nextPageToken
                } while (!pageToken.isNullOrBlank())
                _state.value = _state.value.copy(backups = found)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                _state.value = _state.value.copy(
                    message = "GaGa could not load the backup list from Google Drive. Reconnect Drive and try again.",
                )
            } finally {
                _state.value = _state.value.copy(isLoadingBackups = false)
            }
        }
    }


    /** Downloads, decrypts and validates a listed backup. No data is imported. */
    fun inspectDriveBackup(fileId: String, recoveryPassphrase: CharArray) {
        val token = driveAccessToken
        val folderId = driveFolderId
        val listed = _state.value.backups.firstOrNull { it.id == fileId }
        if (token.isNullOrBlank() || folderId.isNullOrBlank() || listed == null ||
            !fileId.matches(Regex("[A-Za-z0-9_-]{10,}")) || _state.value.inspectingBackupId != null
        ) {
            recoveryPassphrase.fill(0.toChar())
            _state.value = _state.value.copy(message = "Reconnect Google Drive and select a listed GaGa backup.")
            return
        }
        if (recoveryPassphrase.size < 12) {
            recoveryPassphrase.fill(0.toChar())
            _state.value = _state.value.copy(message = "Enter the recovery passphrase used when this backup was created.")
            return
        }
        _state.value = _state.value.copy(inspectingBackupId = fileId, restorePreview = null, message = null)
        viewModelScope.launch {
            var encryptedFile: File? = null
            var plaintextFile: File? = null
            try {
                val session = authRepository.sessionFlow.value ?: error("Sign in to the same GaGa account first.")
                require(session.userId.isNotBlank() && session.accessToken.isNotBlank())
                val expectedGoogleSubject = _state.value.googleAccount?.subject
                require(!expectedGoogleSubject.isNullOrBlank() && _state.value.driveAuthorized)
                val directory = File(appContext.cacheDir, "gaga-restore-staging")
                require(directory.isDirectory || directory.mkdirs())
                // Remove abandoned staging from a prior process death before starting
                // a new inspection. This directory is dedicated to restore inspection.
                directory.listFiles()?.forEach { stale ->
                    if (stale.isFile) runCatching { stale.delete() }
                }
                encryptedFile = File(directory, "encrypted-${java.util.UUID.randomUUID()}.gagabackup")
                plaintextFile = File(directory, "decrypted-${java.util.UUID.randomUUID()}.payload")
                val metadata = httpClient.get("$DRIVE_FILES_URL/$fileId") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    parameter("fields", "id,name,mimeType,size,parents,trashed")
                }.body<GoogleDriveFile>()
                val remoteSize = metadata.size?.toLongOrNull()
                require(metadata.id == listed.id && metadata.mimeType == BACKUP_MIME_TYPE &&
                    metadata.name == listed.name && metadata.name?.endsWith(".gagabackup") == true &&
                    metadata.parents?.contains(folderId) == true && metadata.trashed != true &&
                    remoteSize != null && remoteSize in 1..MAX_DRIVE_ARCHIVE_BYTES &&
                    (listed.sizeBytes == null || listed.sizeBytes == remoteSize)
                )
                withContext(Dispatchers.IO) {
                    downloadDriveArchive(token, fileId, encryptedFile!!, remoteSize!!)
                    FileInputStream(encryptedFile!!).use { input ->
                        FileOutputStream(plaintextFile!!).use { output ->
                            val stats = StreamingBackupArchiveCodec.decode(input, output, recoveryPassphrase)
                            require(stats.plaintextBytes == plaintextFile!!.length())
                        }
                    }
                    require(authRepository.sessionFlow.value?.userId == session.userId) {
                        "The active GaGa account changed while the backup was being inspected."
                    }
                    require(_state.value.driveAuthorized && _state.value.googleAccount?.subject == expectedGoogleSubject) {
                        "The linked Google account changed while the backup was being inspected."
                    }
                    val preview = BackupRestorePayloadInspector.inspect(plaintextFile!!, session.userId)
                    _state.value = _state.value.copy(
                        restorePreview = BackupRestorePreview(
                            listed.name, preview.pageCount, preview.rowCount, preview.mediaObjectCount,
                            preview.mediaBytes, preview.sections, preview.completedAtEpochMillis,
                        ),
                        message = "Backup decrypted and validated for this GaGa account. No data has been restored or changed.",
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                _state.value = _state.value.copy(
                    restorePreview = null,
                    message = "This backup could not be verified. Check the recovery passphrase, account, Drive file and archive integrity. No data was restored.",
                )
            } finally {
                recoveryPassphrase.fill(0.toChar())
                encryptedFile?.let { runCatching { it.delete() } }
                plaintextFile?.let { runCatching { it.delete() } }
                _state.value = _state.value.copy(inspectingBackupId = null)
            }
        }
    }

    private suspend fun downloadDriveArchive(accessToken: String, fileId: String, destination: File, expectedSize: Long) {
        val response = httpClient.get("$DRIVE_FILES_URL/$fileId?alt=media") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            header(HttpHeaders.Accept, BACKUP_MIME_TYPE)
        }
        require(response.status == HttpStatusCode.OK)
        val declaredLength = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
        require(declaredLength == null || declaredLength in 1..MAX_DRIVE_ARCHIVE_BYTES)
        val channel = response.bodyAsChannel()
        val buffer = ByteArray(DRIVE_COPY_BUFFER_BYTES)
        var total = 0L
        try {
            FileOutputStream(destination).use { output ->
                while (true) {
                    val read = channel.readAvailable(buffer, 0, buffer.size)
                    if (read < 0) break
                    if (read == 0) continue
                    total += read
                    require(total <= MAX_DRIVE_ARCHIVE_BYTES)
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
            require(total == expectedSize && (declaredLength == null || declaredLength == total))
        } finally {
            buffer.fill(0)
        }
    }

    /** Delete only a listed GaGa archive after the user confirms in the UI. */
    fun deleteDriveBackup(fileId: String) {
        val token = driveAccessToken
        val folderId = driveFolderId
        val listed = _state.value.backups.firstOrNull { it.id == fileId }
        if (token.isNullOrBlank() || folderId.isNullOrBlank() || listed == null ||
            !fileId.matches(Regex("[A-Za-z0-9_-]{10,}")) ||
            _state.value.deletingBackupId != null
        ) return
        viewModelScope.launch {
            _state.value = _state.value.copy(deletingBackupId = fileId, message = null)
            try {
                // Re-fetch and validate the Drive object immediately before deletion.
                // A stale or substituted ID must never delete a non-GaGa file.
                val metadata = httpClient.get("$DRIVE_FILES_URL/$fileId") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    parameter("fields", "id,name,mimeType,parents,trashed")
                }.body<GoogleDriveFile>()
                require(
                    metadata.id == listed.id &&
                        metadata.name == listed.name &&
                        metadata.mimeType == BACKUP_MIME_TYPE &&
                        metadata.parents?.contains(folderId) == true &&
                        metadata.trashed != true &&
                        metadata.name?.endsWith(".gagabackup") == true
                ) { "The selected Drive item is not a verified GaGa backup in the GaGa backup folder." }
                val response = httpClient.delete("$DRIVE_FILES_URL/$fileId") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                }
                require(response.status == HttpStatusCode.NoContent || response.status == HttpStatusCode.OK) {
                    "Google Drive did not confirm deletion."
                }
                _state.value = _state.value.copy(
                    backups = _state.value.backups.filterNot { it.id == fileId },
                    message = "The selected GaGa backup was deleted from Google Drive.",
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                _state.value = _state.value.copy(
                    message = "GaGa could not delete that backup. Refresh the list and try again.",
                )
            } finally {
                _state.value = _state.value.copy(deletingBackupId = null)
            }
        }
    }

    /**
     * Builds the paginated account export and private media directly into an
     * encrypted streaming archive, then uploads ciphertext in Drive-confirmed
     * resumable chunks. No plaintext archive is persisted.
     */
    fun createEncryptedBackup(passphrase: CharArray, confirmation: CharArray) {
        if (!BACKUP_UPLOAD_ENABLED) {
            passphrase.fill(0.toChar())
            confirmation.fill(0.toChar())
            _state.value = _state.value.copy(
                message = "Encrypted backup upload is implemented in this draft but remains disabled until production endpoint, account-isolation and physical-device tests pass.",
            )
            return
        }
        if (_state.value.isCreatingBackup) {
            passphrase.fill(0.toChar())
            confirmation.fill(0.toChar())
            return
        }
        if (!passphrase.contentEquals(confirmation)) {
            passphrase.fill(0.toChar())
            confirmation.fill(0.toChar())
            _state.value = _state.value.copy(message = "The recovery passphrases do not match.")
            return
        }
        confirmation.fill(0.toChar())
        if (passphrase.size < 12) {
            passphrase.fill(0.toChar())
            _state.value = _state.value.copy(message = "Use a recovery passphrase with at least 12 characters.")
            return
        }
        val driveToken = driveAccessToken
        val folderId = driveFolderId
        if (!_state.value.driveAuthorized || driveToken.isNullOrBlank() || folderId.isNullOrBlank()) {
            passphrase.fill(0.toChar())
            _state.value = _state.value.copy(message = "Connect the verified Google Drive account before creating a backup.")
            return
        }

        viewModelScope.launch {
            var encryptedStagingFile: File? = null
            _state.value = _state.value.copy(isCreatingBackup = true, message = null)
            try {
                val session = authRepository.sessionFlow.value
                    ?: error("Sign in to GaGa again before creating a backup.")
                require(session.userId.isNotBlank() && session.accessToken.isNotBlank()) {
                    "The GaGa session is not valid. Sign in again."
                }

                val stagingDirectory = File(appContext.cacheDir, "gaga-encrypted-backups")
                require(stagingDirectory.isDirectory || stagingDirectory.mkdirs()) {
                    "GaGa could not prepare private encrypted backup storage."
                }
                val stagingFile = File(
                    stagingDirectory,
                    "backup-${java.util.UUID.randomUUID()}.gagabackup",
                )
                encryptedStagingFile = stagingFile

                val payloadWriter = StreamingBackupPayloadWriter(
                    pageClient = PaginatedBackupExportClient(httpClient, supabaseConfig),
                    mediaDownloader = BackupMediaDownloader(httpClient, supabaseConfig),
                    supabaseConfig = supabaseConfig,
                )
                val builder = StreamingBackupArchiveBuilder(payloadWriter)
                val built = withContext(Dispatchers.IO) {
                    builder.build(
                        callerAccessToken = session.accessToken,
                        expectedAccountId = session.userId,
                        recoveryPassphrase = passphrase,
                        encryptedStagingFile = stagingFile,
                    )
                }
                require(built.payload.accountId == session.userId) {
                    "The backup export did not match the signed-in GaGa account."
                }
                require(stagingFile.isFile && stagingFile.length() > 0L) {
                    "GaGa did not produce a complete encrypted backup archive."
                }

                val fileName = "GaGa-Backup-${java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())}.gagabackup"
                val archiveBytes = stagingFile.length()
                val uploadSession = httpClient.post(DRIVE_UPLOAD_URL) {
                    header(HttpHeaders.Authorization, "Bearer $driveToken")
                    header("X-Upload-Content-Type", BACKUP_MIME_TYPE)
                    header("X-Upload-Content-Length", archiveBytes.toString())
                    contentType(ContentType.Application.Json)
                    parameter("uploadType", "resumable")
                    parameter("fields", "id,name,mimeType,size")
                    setBody(
                        buildJsonObject {
                            put("name", fileName)
                            put("mimeType", BACKUP_MIME_TYPE)
                            put("parents", JsonArray(listOf(JsonPrimitive(folderId))))
                        },
                    )
                }
                val uploadUrl = uploadSession.headers[HttpHeaders.Location]
                    ?: error("Google Drive did not return a resumable upload session.")
                val uploaded = withContext(Dispatchers.IO) {
                    ResumableDriveArchiveUploader(httpClient).upload(
                        sessionUrl = uploadUrl,
                        accessToken = driveToken,
                        encryptedArchive = stagingFile,
                    )
                }

                require(uploaded.fileId.isNotBlank() && uploaded.confirmedBytes == archiveBytes) {
                    "Google Drive did not confirm the complete encrypted backup upload."
                }
                _state.value = _state.value.copy(
                    lastBackupName = fileName,
                    lastBackupBytes = archiveBytes,
                    message = "Encrypted backup uploaded to Google Drive. Keep your recovery passphrase safe; Google sign-in alone cannot decrypt it.",
                )
                refreshDriveBackups()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                _state.value = _state.value.copy(
                    message = "Backup could not be completed. Any incomplete encrypted staging file was discarded. Check your connection and Drive authorization, then try again.",
                )
            } finally {
                passphrase.fill(0.toChar())
                encryptedStagingFile?.let { runCatching { it.delete() } }
                _state.value = _state.value.copy(isCreatingBackup = false)
            }
        }
    }

    private fun Context.findActivity(): Activity? =
        generateSequence(this) { current -> (current as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>()
            .firstOrNull()

    private companion object {
        const val DRIVE_COPY_BUFFER_BYTES = 64 * 1024
        const val MAX_DRIVE_ARCHIVE_BYTES = 11L * 1024 * 1024 * 1024
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        const val USER_INFO_URL = "https://openidconnect.googleapis.com/v1/userinfo"
        const val DRIVE_FILES_URL = "https://www.googleapis.com/drive/v3/files"
        const val DRIVE_UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files"
        const val BACKUP_MIME_TYPE = "application/vnd.gagachat.backup"
        const val BACKUP_UPLOAD_ENABLED = false
        const val BACKUP_FOLDER_NAME = "GaGa Chat Backups"
        const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
        const val MAX_DRIVE_LIST_PAGES = 10
    }
}
