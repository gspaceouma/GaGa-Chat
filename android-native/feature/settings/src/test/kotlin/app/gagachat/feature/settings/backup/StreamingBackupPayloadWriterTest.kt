package app.gagachat.feature.settings.backup

import app.gagachat.core.network.config.SupabaseConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream

class StreamingBackupPayloadWriterTest {
    private val sections = listOf(
        "profile", "user_profile", "privacy_settings", "notification_preferences",
        "user_settings", "chats", "chat_user_settings", "chat_preferences", "chat_reads",
        "chat_hidden_users", "chat_pinned_messages", "friendships", "friend_requests",
        "blocked_users", "favorite_friends", "group_memberships", "group_join_requests",
        "saved_messages", "message_drafts", "notifications", "call_history",
        "scheduled_messages", "groups", "messages",
    )

    @Test
    fun writesOrderedPageFramesAndAuthenticatedPayloadSummary() = runBlocking {
        val client = createClient()
        try {
            val output = ByteArrayOutputStream()
            val summary = writer(client).write(output, "session-token", "account-1")

            assertEquals("account-1", summary.accountId)
            assertEquals(sections.size, summary.pageCount)
            assertEquals(0L, summary.rowCount)
            assertEquals(0, summary.mediaObjectCount)
            assertEquals(0L, summary.mediaBytes)

            val input = DataInputStream(ByteArrayInputStream(output.toByteArray()))
            val magic = ByteArray(8).also(input::readFully)
            assertEquals("GAGAPAY1", magic.toString(Charsets.US_ASCII))
            sections.forEach { expectedSection ->
                assertEquals(1, input.readUnsignedByte())
                val size = input.readInt()
                val json = ByteArray(size).also(input::readFully).toString(Charsets.UTF_8)
                assertTrue(json.contains("\"section\":\"$expectedSection\""))
            }
            assertEquals(5, input.readUnsignedByte())
            val summarySize = input.readInt()
            val summaryJson = ByteArray(summarySize).also(input::readFully).toString(Charsets.UTF_8)
            assertTrue(summaryJson.contains("\"account_id\":\"account-1\""))
            assertEquals(-1, input.read())
        } finally {
            client.close()
        }
    }

    @Test
    fun rejectsUnapprovedMediaBucketAndDoesNotWriteCompletionFrame() = runBlocking {
        val client = createClient(invalidMediaManifest = true)
        try {
            val output = ByteArrayOutputStream()
            val result = runCatching {
                writer(client).write(output, "session-token", "account-1")
            }
            assertTrue(result.isFailure)

            val input = DataInputStream(ByteArrayInputStream(output.toByteArray()))
            val magic = ByteArray(8).also(input::readFully)
            assertEquals("GAGAPAY1", magic.toString(Charsets.US_ASCII))
            var summarySeen = false
            while (input.available() > 0) {
                val frameType = input.readUnsignedByte()
                val length = input.readInt()
                val payload = ByteArray(length).also(input::readFully)
                if (frameType == 5) summarySeen = true
                assertTrue(frameType == 1 || frameType == 5)
                payload.fill(0)
            }
            assertTrue(!summarySeen)
        } finally {
            client.close()
        }
    }

    private fun writer(client: HttpClient): StreamingBackupPayloadWriter {
        val config = SupabaseConfig("https://example.supabase.co", "public-anon", "chat-media")
        return StreamingBackupPayloadWriter(
            pageClient = PaginatedBackupExportClient(client, config),
            mediaDownloader = BackupMediaDownloader(client, config),
            supabaseConfig = config,
        )
    }

    private fun createClient(invalidMediaManifest: Boolean = false): HttpClient {
        var requestIndex = 0
        return HttpClient(MockEngine { request ->
            assertEquals("Bearer session-token", request.headers[HttpHeaders.Authorization])
            assertEquals("public-anon", request.headers["apikey"])
            val section = sections[requestIndex]
            val isLast = requestIndex == sections.lastIndex
            val media = if (invalidMediaManifest && isLast) {
                """[{"bucket":"avatars","object_path":"messages/00000000-0000-0000-0000-000000000001/photo.jpg","references":[{"sender_id":"00000000-0000-0000-0000-000000000001"}]}]"""
            } else {
                "[]"
            }
            val cursor = if (isLast) "null" else "\"page-${requestIndex + 1}\""
            val body = """{"format":"gaga-account-backup-page","schema_version":1,"account_id":"account-1","section":"$section","offset":0,"page_size":250,"rows":[],"media_manifest":$media,"section_complete":true,"next_cursor":$cursor,"complete":$isLast}"""
            requestIndex++
            respond(
                body,
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }) {
            install(ContentNegotiation) { json() }
        }
    }
}
