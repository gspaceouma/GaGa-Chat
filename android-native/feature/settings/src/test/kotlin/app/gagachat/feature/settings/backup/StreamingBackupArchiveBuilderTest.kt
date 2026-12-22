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
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files

class StreamingBackupArchiveBuilderTest {
    private val sections = listOf(
        "profile", "user_profile", "privacy_settings", "notification_preferences",
        "user_settings", "chats", "chat_user_settings", "chat_preferences", "chat_reads",
        "chat_hidden_users", "chat_pinned_messages", "friendships", "friend_requests",
        "blocked_users", "favorite_friends", "group_memberships", "group_join_requests",
        "saved_messages", "message_drafts", "notifications", "call_history",
        "scheduled_messages", "groups", "messages",
    )

    @Test
    fun streamsPayloadIntoAuthenticatedEncryptedArchive() = runBlocking {
        val directory = Files.createTempDirectory("gaga-backup-builder").toFile()
        val archive = File(directory, "backup.gagabackup")
        val passphrase = "correct horse battery staple".toCharArray()
        val decodePassphrase = passphrase.copyOf()
        val client = createClient()
        try {
            val result = builder(client).build(
                callerAccessToken = "session-token",
                expectedAccountId = "account-1",
                recoveryPassphrase = passphrase,
                encryptedStagingFile = archive,
            )

            assertTrue(archive.isFile)
            assertTrue(archive.length() > 0L)
            assertEquals("account-1", result.payload.accountId)
            assertEquals(sections.size, result.payload.pageCount)
            assertEquals(0L, result.payload.rowCount)
            assertTrue(passphrase.all { it == '\u0000' })

            val restoredPayload = ByteArrayOutputStream()
            val stats = FileInputStream(archive).use { input ->
                StreamingBackupArchiveCodec.decode(input, restoredPayload, decodePassphrase)
            }
            assertEquals(result.archive.archiveId, stats.archiveId)
            assertEquals(result.archive.plaintextBytes, stats.plaintextBytes)
            assertArrayEquals(
                "GAGAPAY1".toByteArray(Charsets.US_ASCII),
                restoredPayload.toByteArray().copyOfRange(0, 8),
            )
        } finally {
            client.close()
            archive.delete()
            directory.deleteRecursively()
        }
    }

    @Test
    fun failedMediaAuthorizationDiscardsEncryptedStagingFile() = runBlocking {
        val directory = Files.createTempDirectory("gaga-backup-builder-failure").toFile()
        val archive = File(directory, "backup.gagabackup")
        val passphrase = "correct horse battery staple".toCharArray()
        val client = createClient(invalidMediaManifest = true)
        try {
            val result = runCatching {
                builder(client).build(
                    callerAccessToken = "session-token",
                    expectedAccountId = "account-1",
                    recoveryPassphrase = passphrase,
                    encryptedStagingFile = archive,
                )
            }
            assertTrue(result.isFailure)
            assertFalse(archive.exists())
            assertTrue(passphrase.all { it == '\u0000' })
        } finally {
            client.close()
            archive.delete()
            directory.deleteRecursively()
        }
    }

    private fun builder(client: HttpClient): StreamingBackupArchiveBuilder {
        val config = SupabaseConfig("https://example.supabase.co", "public-anon", "chat-media")
        val writer = StreamingBackupPayloadWriter(
            pageClient = PaginatedBackupExportClient(client, config),
            mediaDownloader = BackupMediaDownloader(client, config),
            supabaseConfig = config,
        )
        return StreamingBackupArchiveBuilder(writer)
    }

    private fun createClient(invalidMediaManifest: Boolean = false): HttpClient {
        var requestIndex = 0
        return HttpClient(MockEngine {
            val section = sections[requestIndex]
            val isLast = requestIndex == sections.lastIndex
            val media = if (invalidMediaManifest && isLast) {
                """[{"bucket":"avatars","object_path":"messages/account-1/photo.jpg","references":[{"sender_id":"account-1"}]}]"""
            } else {
                "[]"
            }
            val cursor = if (isLast) "null" else "\"next-${requestIndex + 1}\""
            val body = """{"format":"gaga-account-backup-page","schema_version":1,"account_id":"account-1","section":"$section","offset":0,"page_size":250,"rows":[],"media_manifest":$media,"section_complete":true,"next_cursor":$cursor,"complete":$isLast}"""
            requestIndex++
            respond(
                body,
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }) { install(ContentNegotiation) { json() } }
    }
}
