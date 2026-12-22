package app.gagachat.core.network.dto

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignupWithoutSessionTest {
    @Test
    fun decodesEmailConfirmationSignupResponseWithoutSessionTokens() {
        val response = Json { ignoreUnknownKeys = true }.decodeFromString<TokenResponse>(
            """{"id":"not-used","user":{"id":"user-123","email":"person@example.com","email_confirmed_at":null}}""",
        )

        assertEquals("user-123", response.user?.id)
        assertTrue(response.accessToken.isEmpty())
        assertTrue(response.refreshToken.isEmpty())

        val session = response.toSession()
        assertEquals("user-123", session.userId)
        assertTrue(session.accessToken.isEmpty())
        assertTrue(session.refreshToken.isEmpty())
    }
}
