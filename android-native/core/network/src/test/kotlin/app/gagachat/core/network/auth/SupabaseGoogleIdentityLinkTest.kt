package app.gagachat.core.network.auth

import app.gagachat.core.network.config.SupabaseConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.content.TextContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.parseToJsonElement
import io.ktor.serialization.kotlinx.json.json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

class SupabaseGoogleIdentityLinkTest {

    @Test
    fun linksNativeGoogleIdentityUsingCurrentGaGaSession() {
        val captured = AtomicReference<HttpRequestData?>()
        val engine = MockEngine { request ->
            captured.set(request)
            respond(
                content = """{"access_token":"updated-access","refresh_token":"updated-refresh","user":{"id":"same-gaga-user"}}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val client = HttpClient(engine) {
            expectSuccess = true
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }

        try {
            val api = SupabaseAuthApi(
                client = client,
                config = SupabaseConfig("https://example.test", "public-anon-key", "chat-media"),
            )
            val response = kotlinx.coroutines.runBlocking {
                api.linkGoogleIdentityWithIdToken(
                    idToken = "google-id-token",
                    nonce = "raw-google-nonce",
                    currentAccessToken = "current-gaga-access-token",
                )
            }

            val request = requireNotNull(captured.get())
            assertEquals("/auth/v1/token", request.url.encodedPath)
            assertEquals("id_token", request.url.parameters["grant_type"])
            assertEquals("Bearer current-gaga-access-token", request.headers[HttpHeaders.Authorization])

            val body = (request.body as TextContent).text
            val json = Json.parseToJsonElement(body).jsonObject
            assertEquals("google", json["provider"]?.jsonPrimitive?.content)
            assertEquals("google-id-token", json["id_token"]?.jsonPrimitive?.content)
            assertEquals("raw-google-nonce", json["nonce"]?.jsonPrimitive?.content)
            assertTrue(json["link_identity"]?.jsonPrimitive?.boolean == true)
            assertEquals("same-gaga-user", response.user?.id)
        } finally {
            client.close()
        }
    }
}
