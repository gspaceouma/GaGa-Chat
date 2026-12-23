package app.gagachat.feature.settings.backup

import app.gagachat.core.network.config.SupabaseConfig
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Streams a private Storage object through the caller's current GaGa JWT.
 *
 * The destination is owned by the caller and MUST be an encrypted archive
 * stream or disposable staging sink. If this method throws after writing bytes,
 * the caller must discard the entire staging archive; partial media is invalid.
 */
internal class BackupMediaDownloader(
    private val httpClient: HttpClient,
    private val supabaseConfig: SupabaseConfig,
) {
    suspend fun copyAuthorizedMediaToSink(
        durableUrl: String,
        expectedSenderId: String,
        callerAccessToken: String,
        destination: OutputStream,
        maxBytes: Long = DEFAULT_MAX_OBJECT_BYTES,
    ): Long = withContext(Dispatchers.IO) {
        require(callerAccessToken.isNotBlank()) { "A current GaGa session is required." }
        require(maxBytes in 1..MAX_ALLOWED_OBJECT_BYTES) { "Invalid media size limit." }

        val reference = BackupMediaReferencePolicy.parse(
            durableUrl = durableUrl,
            storageBaseUrl = supabaseConfig.storageUrl,
            expectedOwnerId = expectedSenderId,
        ) ?: error("The media reference is not an eligible private GaGa object.")

        val url = buildObjectUrl(supabaseConfig.storageUrl, reference.bucket, reference.objectPath)
        val response = httpClient.get(url) {
            header("apikey", supabaseConfig.anonKey)
            header(HttpHeaders.Authorization, "Bearer $callerAccessToken")
            header(HttpHeaders.Accept, "application/octet-stream")
        }
        require(response.status.value in 200..299) {
            "Storage did not authorize this media object for the current account."
        }
        val declaredLength = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
        require(declaredLength == null || declaredLength in 0..maxBytes) {
            "The media object exceeds the backup size limit."
        }

        val channel = response.bodyAsChannel()
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        var total = 0L
        try {
            while (true) {
                val read = channel.readAvailable(buffer, 0, buffer.size)
                if (read < 0) break
                if (read == 0) continue
                total += read
                require(total <= maxBytes) { "The media object exceeds the backup size limit." }
                destination.write(buffer, 0, read)
            }
            require(declaredLength == null || declaredLength == total) {
                "The media object transfer was incomplete."
            }
            destination.flush()
            total
        } finally {
            buffer.fill(0)
        }
    }

    private fun buildObjectUrl(storageUrl: String, bucket: String, objectPath: String): String {
        val encodedPath = objectPath.split('/').joinToString("/") { segment ->
            URLEncoder.encode(segment, StandardCharsets.UTF_8.name()).replace("+", "%20")
        }
        return "${storageUrl.trimEnd('/')}/object/$bucket/$encodedPath"
    }

    private companion object {
        const val COPY_BUFFER_BYTES = 64 * 1024
        const val DEFAULT_MAX_OBJECT_BYTES = 100L * 1024 * 1024
        const val MAX_ALLOWED_OBJECT_BYTES = 1024L * 1024 * 1024
    }
}
