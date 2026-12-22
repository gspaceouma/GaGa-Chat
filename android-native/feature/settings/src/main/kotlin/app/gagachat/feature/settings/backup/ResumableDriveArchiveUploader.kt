package app.gagachat.feature.settings.backup

import io.ktor.client.HttpClient
import io.ktor.client.plugins.ResponseException
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import java.io.File
import java.io.RandomAccessFile
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Uploads an already-encrypted archive using the Google Drive resumable protocol.
 * The caller owns and must securely delete the encrypted staging file.
 *
 * A 308 response advances from the server-confirmed Range header, not from the
 * number of bytes sent. This makes retries safe after a lost response.
 */
internal class ResumableDriveArchiveUploader(
    private val httpClient: HttpClient,
    private val chunkBytes: Int = DEFAULT_CHUNK_BYTES,
) {
    data class Result(val fileId: String, val confirmedBytes: Long)

    init {
        require(chunkBytes >= MIN_CHUNK_BYTES && chunkBytes % MIN_CHUNK_BYTES == 0) {
            "Drive upload chunks must be multiples of 256 KiB."
        }
    }

    suspend fun upload(
        sessionUrl: String,
        accessToken: String,
        encryptedArchive: File,
    ): Result {
        require(accessToken.isNotBlank())
        val uri = URI(sessionUrl)
        require(uri.scheme == "https" && uri.host in ALLOWED_UPLOAD_HOSTS && uri.userInfo == null) {
            "Google Drive returned an untrusted resumable upload URL."
        }
        require(encryptedArchive.isFile && encryptedArchive.length() > 0L) {
            "The encrypted backup staging file is missing or empty."
        }

        // The app-wide client has expectSuccess=true. Convert Drive's documented
        // 308 and retryable HTTP responses back into response values for handling.
        val totalBytes = encryptedArchive.length()
        var offset = 0L
        var noProgressCount = 0
        RandomAccessFile(encryptedArchive, "r").use { file ->
            while (offset < totalBytes) {
                val count = minOf(chunkBytes.toLong(), totalBytes - offset).toInt()
                val chunk = ByteArray(count)
                file.seek(offset)
                file.readFully(chunk)
                val endInclusive = offset + count - 1
                val response = try {
                    var attempt = 0
                    var accepted: HttpResponse? = null
                    while (accepted == null) {
                        val candidate = try {
                            httpClient.put(sessionUrl) {
                                header(HttpHeaders.Authorization, "Bearer $accessToken")
                                header(HttpHeaders.ContentType, BACKUP_MIME_TYPE)
                                header(HttpHeaders.ContentLength, count.toString())
                                header(HttpHeaders.ContentRange, "bytes $offset-$endInclusive/$totalBytes")
                                setBody(chunk)
                            }
                        } catch (failure: ResponseException) {
                            val status = failure.response.status
                            if (
                                status == HttpStatusCode.PermanentRedirect ||
                                status == HttpStatusCode.RequestTimeout ||
                                status == HttpStatusCode.TooManyRequests ||
                                status.value in 500..599
                            ) {
                                failure.response
                            } else {
                                throw failure
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Throwable) {
                            if (attempt >= MAX_RETRIES) throw failure
                            delay(RETRY_BASE_DELAY_MS * (1 shl attempt))
                            attempt++
                            continue
                        }

                        val retryable = candidate.status == HttpStatusCode.RequestTimeout ||
                            candidate.status == HttpStatusCode.TooManyRequests ||
                            candidate.status.value in 500..599
                        if (retryable) {
                            candidate.bodyAsText()
                            if (attempt >= MAX_RETRIES) {
                                error("Google Drive temporarily rejected the resumable upload after retries.")
                            }
                            delay(RETRY_BASE_DELAY_MS * (1 shl attempt))
                            attempt++
                        } else {
                            accepted = candidate
                        }
                    }
                    accepted ?: error("Google Drive did not return an upload response.")
                } finally {
                    chunk.fill(0)
                }

                when (response.status) {
                    HttpStatusCode.PermanentRedirect -> {
                        val confirmedEnd = response.headers[HttpHeaders.Range]
                            ?.substringAfterLast('-')
                            ?.toLongOrNull()
                        val confirmedOffset = confirmedEnd?.plus(1) ?: 0L
                        require(confirmedOffset in 0..totalBytes) {
                            "Google Drive returned an invalid resumable upload offset."
                        }
                        require(confirmedOffset >= offset) {
                            "Google Drive reported an upload offset behind the current chunk."
                        }
                        if (confirmedOffset == offset) {
                            if (noProgressCount >= MAX_RETRIES) {
                                error("Google Drive did not accept any bytes after repeated resumable upload attempts.")
                            }
                            delay(RETRY_BASE_DELAY_MS * (1 shl noProgressCount))
                            noProgressCount++
                        } else {
                            noProgressCount = 0
                        }
                        offset = confirmedOffset
                    }
                    HttpStatusCode.OK, HttpStatusCode.Created -> {
                        val payload = response.bodyAsText()
                        val id = FILE_ID_REGEX.find(payload)?.groupValues?.get(1)
                            ?: error("Google Drive completed the upload without returning a file ID.")
                        return Result(id, totalBytes)
                    }
                    else -> error("Google Drive resumable upload failed with HTTP ${response.status.value}.")
                }
            }
        }
        error("Google Drive did not confirm completion of the encrypted backup.")
    }

    private companion object {
        const val MIN_CHUNK_BYTES = 256 * 1024
        const val DEFAULT_CHUNK_BYTES = 8 * 1024 * 1024
        const val MAX_RETRIES = 3
        const val RETRY_BASE_DELAY_MS = 500L
        const val BACKUP_MIME_TYPE = "application/vnd.gagachat.backup"
        val ALLOWED_UPLOAD_HOSTS = setOf("www.googleapis.com", "content.googleapis.com")
        val FILE_ID_REGEX = Regex(""""id"\s*:\s*"([^"]+)"""")
    }
}
