package app.gagachat.feature.settings.backup

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ResumableDriveArchiveUploaderTest {
    @Test
    fun resumesFromServerConfirmedRangeAndCompletes() = runBlocking {
        val archive = File.createTempFile("gaga-encrypted-", ".gagabackup")
        archive.writeBytes(ByteArray(300_000) { (it % 251).toByte() })
        var calls = 0
        val client = HttpClient(MockEngine { request ->
            assertEquals("Bearer drive-token", request.headers[HttpHeaders.Authorization])
            calls++
            if (calls == 1) {
                assertEquals("bytes 0-262143/300000", request.headers[HttpHeaders.ContentRange])
                respond("", HttpStatusCode.PermanentRedirect, headersOf(HttpHeaders.Range, "bytes=0-262143"))
            } else {
                assertEquals("bytes 262144-299999/300000", request.headers[HttpHeaders.ContentRange])
                respond(
                    """{"id":"drive-file-1","name":"backup.gagabackup"}""",
                    HttpStatusCode.Created,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }) { expectSuccess = true }
        try {
            val result = ResumableDriveArchiveUploader(client, 256 * 1024)
                .upload("https://www.googleapis.com/upload/drive/v3/files?upload_id=test", "drive-token", archive)
            assertEquals("drive-file-1", result.fileId)
            assertEquals(300_000L, result.confirmedBytes)
            assertEquals(2, calls)
        } finally {
            client.close()
            archive.delete()
        }
    }

    @Test
    fun rejectsUntrustedSessionUrlBeforeSendingData() = runBlocking {
        val archive = File.createTempFile("gaga-encrypted-", ".gagabackup")
        archive.writeBytes(byteArrayOf(1, 2, 3))
        val client = HttpClient(MockEngine { error("No request should be sent") })
        try {
            val result = runCatching {
                ResumableDriveArchiveUploader(client, 256 * 1024)
                    .upload("https://attacker.example/upload", "drive-token", archive)
            }
            assertTrue(result.isFailure)
        } finally {
            client.close()
            archive.delete()
        }
    }
}
