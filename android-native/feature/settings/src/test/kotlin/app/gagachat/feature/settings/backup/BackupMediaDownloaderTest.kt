package app.gagachat.feature.settings.backup

import app.gagachat.core.network.config.SupabaseConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class BackupMediaDownloaderTest {
    private val owner = "11111111-1111-4111-8111-111111111111"
    private val baseUrl = "https://example.supabase.co/storage/v1"
    private val durableUrl =
        "$baseUrl/object/public/chat-media/$owner/photo.jpg"

    @Test
    fun downloadsPrivateObjectWithCallerJwtAndStreamsExactBytes() = runBlocking {
        val payload = ByteArray(180_000) { (it % 251).toByte() }
        val engine = MockEngine { request ->
            assertEquals("https://example.supabase.co/storage/v1/object/chat-media/$owner/photo.jpg", request.url.toString())
            assertEquals("Bearer caller-session-jwt", request.headers[HttpHeaders.Authorization])
            assertEquals("public-anon-key", request.headers["apikey"])
            respond(
                content = ByteReadChannel(payload),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentLength, payload.size.toString()),
            )
        }
        val client = HttpClient(engine)
        val destination = ByteArrayOutputStream()
        try {
            val copied = BackupMediaDownloader(
                client,
                SupabaseConfig("https://example.supabase.co", "public-anon-key", "chat-media"),
            ).copyAuthorizedMediaToSink(
                durableUrl = durableUrl,
                expectedSenderId = owner,
                callerAccessToken = "caller-session-jwt",
                destination = destination,
            )
            assertEquals(payload.size.toLong(), copied)
            assertArrayEquals(payload, destination.toByteArray())
        } finally {
            client.close()
        }
    }

    @Test
    fun rejectsForeignOriginBeforeAnyStorageRequest() = runBlocking {
        var requested = false
        val engine = MockEngine {
            requested = true
            respond("unexpected", HttpStatusCode.OK)
        }
        val client = HttpClient(engine)
        try {
            val destination = ByteArrayOutputStream()
            val result = runCatching {
                BackupMediaDownloader(
                    client,
                    SupabaseConfig("https://example.supabase.co", "public-anon-key", "chat-media"),
                ).copyAuthorizedMediaToSink(
                    durableUrl = "https://attacker.invalid/storage/v1/object/public/chat-media/$owner/photo.jpg",
                    expectedSenderId = owner,
                    callerAccessToken = "caller-session-jwt",
                    destination = destination,
                )
            }
            assertTrue(result.isFailure)
            assertTrue(!requested)
            assertEquals(0, destination.size())
        } finally {
            client.close()
        }
    }

    @Test
    fun refusesStorageDenialWithoutWritingPartialObject() = runBlocking {
        val engine = MockEngine {
            respond("denied", HttpStatusCode.Forbidden)
        }
        val client = HttpClient(engine)
        try {
            val destination = ByteArrayOutputStream()
            val result = runCatching {
                BackupMediaDownloader(
                    client,
                    SupabaseConfig("https://example.supabase.co", "public-anon-key", "chat-media"),
                ).copyAuthorizedMediaToSink(
                    durableUrl = durableUrl,
                    expectedSenderId = owner,
                    callerAccessToken = "caller-session-jwt",
                    destination = destination,
                )
            }
            assertTrue(result.isFailure)
            assertEquals(0, destination.size())
        } finally {
            client.close()
        }
    }

    @Test
    fun rejectsDeclaredOversizeObjectBeforeCopyingBytes() = runBlocking {
        val engine = MockEngine {
            respond(
                content = ByteReadChannel(ByteArray(1)),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentLength, "1024"),
            )
        }
        val client = HttpClient(engine)
        try {
            val destination = ByteArrayOutputStream()
            val result = runCatching {
                BackupMediaDownloader(
                    client,
                    SupabaseConfig("https://example.supabase.co", "public-anon-key", "chat-media"),
                ).copyAuthorizedMediaToSink(
                    durableUrl = durableUrl,
                    expectedSenderId = owner,
                    callerAccessToken = "caller-session-jwt",
                    destination = destination,
                    maxBytes = 100,
                )
            }
            assertTrue(result.isFailure)
            assertEquals(0, destination.size())
        } finally {
            client.close()
        }
    }
}
