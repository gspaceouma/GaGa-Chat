package app.gagachat.feature.auth.presentation.login

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Base64
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Deliberately OFF until Supabase Auth's Google provider, Firebase/Google OAuth
 * registration, and existing-account linking have passed the release checklist.
 * Never expose a login control backed by an unconfigured provider.
 */
object GoogleCredentialSignIn {
    const val enabled = false

    data class Proof(val idToken: String, val rawNonce: String)

    @Suppress("DiscouragedApi")
    suspend fun request(context: Context): Proof {
        val resourceId = context.resources.getIdentifier(
            "default_web_client_id", "string", context.packageName,
        )
        require(resourceId != 0) { "Google login isn't configured for this build." }
        val webClientId = context.getString(resourceId)
        require(webClientId.endsWith(".apps.googleusercontent.com")) {
            "Google OAuth web client is missing."
        }

        // Supabase expects the original nonce; Google's ID token embeds its
        // SHA-256 hash. Do not reuse a nonce, persist it, or log it.
        val random = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val rawNonce = Base64.encodeToString(
            random, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        val hashed = sha256Hex(rawNonce)
        val option = GetSignInWithGoogleOption.Builder(webClientId)
            .setNonce(hashed)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()
        // This must be called from user interaction, passing an activity
        // context to allow Play Services to show the account selection UI.
        val activity = generateSequence(context) { current ->
            (current as? ContextWrapper)?.baseContext
        }.filterIsInstance<Activity>().firstOrNull()
            ?: error("An active GaGa screen is required to link a Google account.")
        val result = CredentialManager.create(activity).getCredential(
            context = activity,
            request = request,
        )
        val credential = result.credential as? CustomCredential
            ?: error("Google did not return an ID credential.")
        require(credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            "Unexpected sign-in credential type."
        }
        val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
        require(idToken.isNotBlank()) { "Google ID token is missing." }
        return Proof(idToken = idToken, rawNonce = rawNonce)
    }
}

internal fun sha256Hex(value: String): String =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> (byte.toInt() and 0xff).toString(16).padStart(2, '0') }
