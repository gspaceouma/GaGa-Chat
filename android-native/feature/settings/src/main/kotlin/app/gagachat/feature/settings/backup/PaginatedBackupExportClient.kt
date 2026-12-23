package app.gagachat.feature.settings.backup

import app.gagachat.core.network.config.SupabaseConfig
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.put

/**
 * Strict sequential reader for the server-defined account export pages.
 *
 * The callback must append each page to a disposable/encrypted staging stream.
 * If any page, cursor, offset, account identity, or callback fails, the caller
 * must discard the complete staging output and must not upload/import it.
 */
internal class PaginatedBackupExportClient(
    private val httpClient: HttpClient,
    private val supabaseConfig: SupabaseConfig,
) {
    data class Page(
        val section: String,
        val offset: Int,
        val rows: JsonArray,
        val mediaManifest: JsonArray,
        val sectionComplete: Boolean,
        val exportComplete: Boolean,
    )

    data class Summary(
        val accountId: String,
        val totalRows: Long,
        val pageCount: Int,
        val completedAtEpochMillis: Long,
    )

    suspend fun export(
        callerAccessToken: String,
        expectedAccountId: String,
        onPage: suspend (Page) -> Unit,
    ): Summary {
        require(callerAccessToken.isNotBlank()) { "A current GaGa session is required." }
        require(expectedAccountId.isNotBlank()) { "The GaGa account identity is unavailable." }

        var cursor: String? = null
        var sectionIndex = 0
        var expectedOffset = 0
        var totalRows = 0L
        var pageCount = 0
        val seenCursors = mutableSetOf<String>()

        while (true) {
            require(pageCount < MAX_PAGE_COUNT) { "The account export exceeded its page safety limit." }
            if (cursor != null) {
                require(cursor.length <= MAX_CURSOR_LENGTH && seenCursors.add(cursor)) {
                    "The account export cursor repeated or was invalid."
                }
            }

            val request = httpClient.post("${supabaseConfig.functionsUrl}/account-backup-export-page") {
                header("apikey", supabaseConfig.anonKey)
                header(HttpHeaders.Authorization, "Bearer $callerAccessToken")
                contentType(ContentType.Application.Json)
                setBody(
                    buildJsonObject {
                        cursor?.let { put("cursor", it) }
                    },
                )
            }
            require(request.status.value in 200..299) {
                "GaGa could not safely retrieve the next account backup page."
            }

            val responseText = request.bodyAsText()
            val root = runCatching { Json.parseToJsonElement(responseText).jsonObject }
                .getOrElse { throw IllegalStateException("The account backup page was not valid JSON.") }
            require(root.string("format") == "gaga-account-backup-page" && root.int("schema_version") == 1) {
                "The account backup page format is unsupported."
            }
            require(root.int("page_size") == PAGE_SIZE) { "The account backup page size changed unexpectedly." }
            val accountId = root.string("account_id")
            require(accountId == expectedAccountId) { "The export account identity changed during pagination." }

            val section = root.string("section")
            require(sectionIndex < SECTION_ORDER.size && section == SECTION_ORDER[sectionIndex]) {
                "The account export returned a missing, repeated, or out-of-order section."
            }
            val offset = root.int("offset")
            require(offset == expectedOffset) { "The account export page offset was missing or repeated." }
            val rows = root["rows"]?.jsonArray
                ?: error("The account export page omitted its rows array.")
            val mediaManifest = root["media_manifest"]?.jsonArray ?: JsonArray(emptyList())
            val sectionComplete = root.boolean("section_complete")
            val exportComplete = root.boolean("complete")
            val nextCursor = root["next_cursor"]?.let { element ->
                if (element == kotlinx.serialization.json.JsonNull) null else element.jsonPrimitive.content
            }

            require(rows.size <= PAGE_SIZE) { "The account export page exceeded its row limit." }
            require(section == "messages" || mediaManifest.isEmpty()) {
                "A non-message section unexpectedly included media references."
            }
            if (!sectionComplete) {
                require(rows.size == PAGE_SIZE && !nextCursor.isNullOrBlank()) {
                    "The account export page ended before the section was complete."
                }
            } else {
                require(rows.size < PAGE_SIZE) {
                    "The account export marked a full page complete without an overflow check."
                }
            }

            totalRows += rows.size
            pageCount++
            onPage(
                Page(
                    section = section,
                    offset = offset,
                    rows = rows,
                    mediaManifest = mediaManifest,
                    sectionComplete = sectionComplete,
                    exportComplete = exportComplete,
                ),
            )

            if (exportComplete) {
                require(sectionComplete && sectionIndex == SECTION_ORDER.lastIndex && nextCursor == null) {
                    "The account export reported completion before all sections were read."
                }
                return Summary(
                    accountId = accountId,
                    totalRows = totalRows,
                    pageCount = pageCount,
                    completedAtEpochMillis = System.currentTimeMillis(),
                )
            }

            require(!nextCursor.isNullOrBlank()) { "The account export omitted its next cursor." }
            if (sectionComplete) {
                sectionIndex++
                expectedOffset = 0
                require(sectionIndex < SECTION_ORDER.size) {
                    "The account export ended before its completion marker."
                }
            } else {
                expectedOffset += rows.size
            }
            cursor = nextCursor
        }
    }

    private fun JsonObject.string(name: String): String =
        this[name]?.jsonPrimitive?.content ?: error("The account export page omitted $name.")

    private fun JsonObject.int(name: String): Int =
        this[name]?.jsonPrimitive?.int ?: error("The account export page omitted $name.")

    private fun JsonObject.boolean(name: String): Boolean =
        this[name]?.jsonPrimitive?.boolean ?: error("The account export page omitted $name.")

    private companion object {
        const val PAGE_SIZE = 250
        const val MAX_CURSOR_LENGTH = 256
        const val MAX_PAGE_COUNT = 24 * 21
        val SECTION_ORDER = listOf(
            "profile",
            "user_profile",
            "privacy_settings",
            "notification_preferences",
            "user_settings",
            "chats",
            "chat_user_settings",
            "chat_preferences",
            "chat_reads",
            "chat_hidden_users",
            "chat_pinned_messages",
            "friendships",
            "friend_requests",
            "blocked_users",
            "favorite_friends",
            "group_memberships",
            "group_join_requests",
            "saved_messages",
            "message_drafts",
            "notifications",
            "call_history",
            "scheduled_messages",
            "groups",
            "messages",
        )
    }
}
