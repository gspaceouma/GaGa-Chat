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

class PaginatedBackupExportClientTest {
    private val sections = listOf(
        "profile", "user_profile", "privacy_settings", "notification_preferences",
        "user_settings", "chats", "chat_user_settings", "chat_preferences", "chat_reads",
        "chat_hidden_users", "chat_pinned_messages", "friendships", "friend_requests",
        "blocked_users", "favorite_friends", "group_memberships", "group_join_requests",
        "saved_messages", "message_drafts", "notifications", "call_history",
        "scheduled_messages", "groups", "messages",
    )

    @Test
    fun consumesEverySectionInOrderAndUsesCallerJwt() = runBlocking {
        var requestIndex = 0
        val engine = MockEngine { request ->
            assertEquals("Bearer session-token", request.headers[HttpHeaders.Authorization])
            assertEquals("public-anon", request.headers["apikey"])
            val section = sections[requestIndex]
            val complete = requestIndex == sections.lastIndex
            val cursor = if (complete) "null" else "\"page-${requestIndex + 1}\""
            val body = """{"format":"gaga-account-backup-page","schema_version":1,"account_id":"account-1","section":"$section","offset":0,"page_size":250,"rows":[],"media_manifest":[],"section_complete":true,"next_cursor":$cursor,"complete":$complete}"""
            requestIndex++
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
        }
        val client = HttpClient(engine) { install(ContentNegotiation) { json() } }
        try {
            val received = mutableListOf<String>()
            val summary = PaginatedBackupExportClient(
                client,
                SupabaseConfig("https://example.supabase.co", "public-anon", "chat-media"),
            ).export("session-token", "account-1") { page ->
                received += page.section
            }
            assertEquals(sections, received)
            assertEquals(sections.size, requestIndex)
            assertEquals("account-1", summary.accountId)
            assertEquals(0L, summary.totalRows)
            assertEquals(sections.size, summary.pageCount)
        } finally {
            client.close()
        }
    }

    @Test
    fun rejectsPageForAnotherAccountBeforeCallingConsumer() = runBlocking {
        val engine = MockEngine {
            respond(
                """{"format":"gaga-account-backup-page","schema_version":1,"account_id":"other-account","section":"profile","offset":0,"page_size":250,"rows":[],"media_manifest":[],"section_complete":true,"next_cursor":"next","complete":false}""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val client = HttpClient(engine) { install(ContentNegotiation) { json() } }
        try {
            var consumed = false
            val result = runCatching {
                PaginatedBackupExportClient(
                    client,
                    SupabaseConfig("https://example.supabase.co", "public-anon", "chat-media"),
                ).export("session-token", "account-1") { consumed = true }
            }
            assertTrue(result.isFailure)
            assertTrue(!consumed)
        } finally {
            client.close()
        }
    }

    @Test
    fun rejectsOutOfOrderOrIncompletePageBeforeConsumer() = runBlocking {
        val engine = MockEngine {
            respond(
                """{"format":"gaga-account-backup-page","schema_version":1,"account_id":"account-1","section":"messages","offset":0,"page_size":250,"rows":[],"media_manifest":[],"section_complete":true,"next_cursor":null,"complete":true}""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val client = HttpClient(engine) { install(ContentNegotiation) { json() } }
        try {
            var consumed = false
            val result = runCatching {
                PaginatedBackupExportClient(
                    client,
                    SupabaseConfig("https://example.supabase.co", "public-anon", "chat-media"),
                ).export("session-token", "account-1") { consumed = true }
            }
            assertTrue(result.isFailure)
            assertTrue(!consumed)
        } finally {
            client.close()
        }
    }
}
