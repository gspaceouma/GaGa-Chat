package app.gagachat.core.data.repository

import app.gagachat.core.common.di.DispatcherProvider
import app.gagachat.core.common.result.AppError
import app.gagachat.core.common.result.AppResult
import app.gagachat.core.common.util.AppLogger
import app.gagachat.core.common.util.TimeProvider
import app.gagachat.core.data.preferences.OnboardingPreferences
import app.gagachat.core.network.auth.SupabaseAuthApi
import app.gagachat.core.network.auth.toSession
import app.gagachat.core.network.dto.expiryMillisOr
import app.gagachat.core.network.error.ErrorMapper
import app.gagachat.core.network.session.AuthSession
import app.gagachat.core.network.session.SessionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Authentication contract (PDF §3). Session bootstrap is deliberately split from
 * network validation so the app can render Home immediately from the local secure
 * session while refresh happens in the background.
 */
interface AuthRepository {
    val sessionFlow: StateFlow<AuthSession?>

    /**
     * Why the app dropped back to the auth graph, when it was not the user's
     * choice. The session gate swaps to Sign In the instant [sessionFlow] goes
     * null, which used to happen with no explanation at all: the user was typing
     * in a chat and then simply staring at a login form.
     */
    val sessionEndedReason: StateFlow<String?>

    /** Acknowledges [sessionEndedReason] once it has been shown. */
    fun consumeSessionEndedReason()

    /** Fast, offline-safe: returns the persisted session without any network call. */
    fun bootstrap(): AuthSession?

    /** Background validation + token refresh. Clears session on 401/revoked. */
    suspend fun validateAndRefresh(): AppResult<Unit>

    suspend fun signIn(email: String?, phone: String?, password: String): AppResult<AuthSession>
    /** Native Google Credential Manager token exchanged by Supabase Auth. */
    suspend fun signInWithGoogle(idToken: String, nonce: String): AppResult<AuthSession>
    /** Links Google to the current GaGa user without changing that user's ID. */
    suspend fun linkGoogleIdentity(idToken: String, nonce: String): AppResult<AuthSession>
    suspend fun getLinkedGoogleAccount(): AppResult<LinkedGoogleAccount?>
    suspend fun signUp(
        email: String?,
        phone: String?,
        password: String,
        displayName: String?,
    ): AppResult<AuthSession>

    suspend fun sendOtp(email: String?, phone: String?, redirectTo: String? = null): AppResult<Unit>
    suspend fun verifyOtp(email: String?, phone: String?, token: String): AppResult<AuthSession>

    /**
     * Verifies a passwordless sign-in proof: either the full magic link the email
     * contains, or a typed one-time code.
     */
    suspend fun verifyEmailOtp(email: String?, proof: String): AppResult<AuthSession>

    /** Verifies the confirmation proof for a pending new account. */
    suspend fun verifySignupOtp(email: String, proof: String): AppResult<AuthSession>

    /** Resends the signup confirmation message without invoking passwordless sign-in. */
    suspend fun resendSignupConfirmation(email: String): AppResult<Unit>

    /**
     * Establishes a session from tokens delivered by an emailed deep link
     * (`https://gagachat.app/auth-callback#access_token=...`), fetching the user
     * so the app can render Home immediately.
     */
    suspend fun adoptSession(accessToken: String, refreshToken: String, expiresInSeconds: Long): AppResult<AuthSession>

    suspend fun reauthenticate(password: String): AppResult<Unit>
    suspend fun changePassword(currentPassword: String, newPassword: String): AppResult<Unit>
    suspend fun requestRecovery(email: String, redirectTo: String? = null): AppResult<Unit>
    suspend fun completeRecovery(email: String, proof: String, password: String): AppResult<Unit>

    /** Sets a new password using the short-lived token from a recovery deep link. */
    suspend fun resetPasswordWithToken(accessToken: String, newPassword: String): AppResult<Unit>
    suspend fun signOut()

    /**
     * Permanently deletes the signed-in user's account and all owned data
     * (Play Store requirement). On success the local session is cleared so the
     * app returns to the auth graph.
     */
    suspend fun deleteAccount(): AppResult<Unit>

    fun isLoggedIn(): Boolean
}

data class LinkedGoogleAccount(val email: String?, val subject: String?)

@Singleton
class DefaultAuthRepository @Inject constructor(
    private val authApi: SupabaseAuthApi,
    private val restApi: app.gagachat.core.network.rest.SupabaseRestApi,
    private val sessionStore: SessionStore,
    private val onboardingPreferences: OnboardingPreferences,
    private val timeProvider: TimeProvider,
    private val dispatchers: DispatcherProvider,
    private val logger: AppLogger,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val database: app.gagachat.core.database.GagaDatabase,
    private val config: app.gagachat.core.network.config.SupabaseConfig,
    private val draftStore: app.gagachat.core.data.preferences.DraftStore,
) : AuthRepository {

    private val _sessionFlow = MutableStateFlow(sessionStore.load())
    override val sessionFlow: StateFlow<AuthSession?> = _sessionFlow.asStateFlow()

    private val _sessionEndedReason = MutableStateFlow<String?>(null)
    override val sessionEndedReason: StateFlow<String?> = _sessionEndedReason.asStateFlow()

    override fun consumeSessionEndedReason() {
        _sessionEndedReason.value = null
    }

    override fun bootstrap(): AuthSession? = sessionStore.load().also { _sessionFlow.value = it }

    override suspend fun validateAndRefresh(): AppResult<Unit> = withContext(dispatchers.io) {
        val session = sessionStore.load() ?: return@withContext AppResult.Success(Unit)
        try {
            if (!restApi.isSessionActive()) {
                _sessionEndedReason.value = SESSION_EXPIRED_MESSAGE
                clearLocalSession()
                return@withContext AppResult.Failure(AppError.Unauthorized("This session was revoked. Sign in again."))
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return@withContext AppResult.Failure(ErrorMapper.map(e))
        }
        if (!session.needsRefresh(timeProvider.nowMillis())) return@withContext AppResult.Success(Unit)
        try {
            val tokens = authApi.refresh(session.refreshToken)
            sessionStore.updateTokens(
                accessToken = tokens.accessToken,
                refreshToken = tokens.refreshToken,
                expiresAtMillis = tokens.expiryMillisOr(timeProvider.nowMillis()),
            )
            _sessionFlow.value = sessionStore.load()
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            val error = ErrorMapper.map(t)
            if (error is AppError.Unauthorized) {
                // Expired/revoked session → clear protected session (PDF §3).
                logger.i(TAG, "Session revoked; clearing local session")
                _sessionEndedReason.value = SESSION_EXPIRED_MESSAGE
                clearLocalSession()
            }
            AppResult.Failure(error)
        }
    }

    override suspend fun signIn(
        email: String?,
        phone: String?,
        password: String,
    ): AppResult<AuthSession> = withContext(dispatchers.io) {
        // Password login ⇒ an existing account. Profile setup must NOT run again.
        runAuth(newAccount = false) { authApi.signInWithPassword(email, phone, password).toSession() }
    }

    /**
     * Don't infer new-account status from an OAuth login: GoTrue can automatically
     * link a verified Google email to a pre-existing Supabase identity. Let the
     * onboarding gate inspect the persisted GaGa profile for this user ID.
     */
    override suspend fun signInWithGoogle(idToken: String, nonce: String): AppResult<AuthSession> =
        withContext(dispatchers.io) {
            runAuth(newAccount = null) {
                authApi.signInWithGoogleIdToken(idToken, nonce).toSession()
            }
        }

    /**
     * Adds a Google identity to the currently authenticated GaGa user. The
     * current user ID is checked before the refreshed session is persisted, so
     * a provider response can never silently switch the account on this device.
     */
    override suspend fun linkGoogleIdentity(
        idToken: String,
        nonce: String,
    ): AppResult<AuthSession> = withContext(dispatchers.io) {
        val beforeRefresh = sessionStore.load()
            ?: return@withContext AppResult.Failure(AppError.Unauthorized("Sign in before linking Google."))
        when (val refreshed = validateAndRefresh()) {
            is AppResult.Failure -> return@withContext refreshed
            is AppResult.Success -> Unit
            AppResult.Loading -> Unit
        }
        val current = sessionStore.load()
            ?: return@withContext AppResult.Failure(AppError.Unauthorized("Your GaGa session has ended."))
        if (current.userId != beforeRefresh.userId) {
            return@withContext AppResult.Failure(AppError.Unauthorized("GaGa account changed. Sign in again."))
        }
        try {
            val linked = authApi.linkGoogleIdentityWithIdToken(
                idToken = idToken,
                nonce = nonce,
                currentAccessToken = current.accessToken,
            ).toSession()
            if (linked.userId.isBlank() || linked.userId != current.userId) {
                return@withContext AppResult.Failure(
                    AppError.Unauthorized("Google could not be linked to this GaGa account."),
                )
            }
            sessionStore.save(linked)
            _sessionFlow.value = linked
            AppResult.Success(linked)
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            AppResult.Failure(ErrorMapper.map(t))
        }
    }

    override suspend fun getLinkedGoogleAccount(): AppResult<LinkedGoogleAccount?> = withContext(dispatchers.io) {
        when (val refreshed = validateAndRefresh()) {
            is AppResult.Failure -> return@withContext refreshed
            is AppResult.Success -> Unit
            AppResult.Loading -> Unit
        }
        val current = sessionStore.load()
            ?: return@withContext AppResult.Failure(AppError.Unauthorized("Sign in to check linked accounts."))
        try {
            val user = authApi.fetchUser(current.accessToken)
            if (user.id != current.userId) {
                return@withContext AppResult.Failure(AppError.Unauthorized("GaGa account verification failed."))
            }
            val identity = user.identities
                ?.firstOrNull { it.provider.equals("google", ignoreCase = true) }
            AppResult.Success(identity?.let {
                LinkedGoogleAccount(
                    email = it.identityData?.get("email")?.jsonPrimitive?.contentOrNull,
                    subject = it.identityData?.get("sub")?.jsonPrimitive?.contentOrNull,
                )
            })
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            AppResult.Failure(ErrorMapper.map(t))
        }
    }

    override suspend fun signUp(
        email: String?,
        phone: String?,
        password: String,
        displayName: String?,
    ): AppResult<AuthSession> = withContext(dispatchers.io) {
        // Supabase email confirmation may return a user without issuing a session.
        // Never persist an empty-token "session" or mark that account authenticated.
        try {
            val session = authApi.signUpWithPassword(email, phone, password, displayName, config.authRedirectUrl).toSession()
            if (session.userId.isBlank() || session.accessToken.isBlank() || session.refreshToken.isBlank()) {
                return@withContext AppResult.Success(session)
            }
            sessionStore.save(session)
            onboardingPreferences.markPending(session.userId)
            _sessionEndedReason.value = null
            _sessionFlow.value = session
            AppResult.Success(session)
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            AppResult.Failure(ErrorMapper.map(t))
        }
    }

    override suspend fun sendOtp(email: String?, phone: String?, redirectTo: String?): AppResult<Unit> =
        withContext(dispatchers.io) {
            try {
                // Default the emailed link back into the app so a tap can sign in.
                authApi.sendOtp(email, phone, redirectTo ?: config.authRedirectUrl)
                AppResult.Success(Unit)
            } catch (t: Throwable) {
                AppResult.Failure(ErrorMapper.map(t))
            }
        }

    override suspend fun verifyOtp(
        email: String?,
        phone: String?,
        token: String,
    ): AppResult<AuthSession> = withContext(dispatchers.io) {
        // OTP can be either a new sign-up confirmation or a passwordless login,
        // so leave the onboarding status unresolved (null) and let the gate
        // decide from the account's actual profile.
        runAuth(newAccount = null) { authApi.verifyOtp(email, phone, token).toSession() }
    }

    override suspend fun verifyEmailOtp(
        email: String?,
        proof: String,
    ): AppResult<AuthSession> = withContext(dispatchers.io) {
        // Accepts either the emailed magic link or a typed code; onboarding stays
        // unresolved so the gate decides from the account's real profile.
        runAuth(newAccount = null) { authApi.verifyEmailOtp(email, proof).toSession() }
    }

    override suspend fun verifySignupOtp(email: String, proof: String): AppResult<AuthSession> =
        withContext(dispatchers.io) {
            runAuth(newAccount = true) { authApi.verifySignupOtp(email, proof).toSession() }
        }

    override suspend fun resendSignupConfirmation(email: String): AppResult<Unit> =
        withContext(dispatchers.io) {
            try {
                authApi.resendSignupConfirmation(email, config.authRedirectUrl)
                AppResult.Success(Unit)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                AppResult.Failure(ErrorMapper.map(t))
            }
        }

    override suspend fun adoptSession(
        accessToken: String,
        refreshToken: String,
        expiresInSeconds: Long,
    ): AppResult<AuthSession> = withContext(dispatchers.io) {
        try {
            val user = authApi.fetchUser(accessToken)
            val session = AuthSession(
                userId = user.id,
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtMillis = timeProvider.nowMillis() + expiresInSeconds.coerceAtLeast(60L) * 1000L,
                email = user.email,
                phone = user.phone,
                displayName = user.userMetadata?.get("display_name"),
            )
            sessionStore.save(session)
            _sessionFlow.value = session
            AppResult.Success(session)
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            AppResult.Failure(ErrorMapper.map(t))
        }
    }

    override suspend fun reauthenticate(password: String): AppResult<Unit> = withContext(dispatchers.io) {
        val session = sessionStore.load() ?: return@withContext AppResult.Failure(AppError.Unauthorized())
        try {
            val fresh = authApi.signInWithPassword(session.email, session.phone.takeIf { session.email == null }, password).toSession()
            if (fresh.userId != session.userId) return@withContext AppResult.Failure(AppError.Unauthorized())
            sessionStore.save(fresh); _sessionFlow.value = fresh
            AppResult.Success(Unit)
        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; AppResult.Failure(ErrorMapper.map(e)) }
    }
    override suspend fun changePassword(currentPassword: String, newPassword: String): AppResult<Unit> = withContext(dispatchers.io) {
        if (newPassword.length < 8) return@withContext AppResult.Failure(AppError.Validation("Use at least 8 characters"))
        when (val verified = reauthenticate(currentPassword)) {
            is AppResult.Failure -> verified
            else -> try { authApi.updatePassword(sessionStore.accessToken() ?: error("Sign in again"), newPassword); AppResult.Success(Unit) }
                catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; AppResult.Failure(ErrorMapper.map(e)) }
        }
    }
    override suspend fun requestRecovery(email: String, redirectTo: String?): AppResult<Unit> = withContext(dispatchers.io) {
        try { authApi.requestRecovery(email, redirectTo ?: config.authRedirectUrl); AppResult.Success(Unit) }
        catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; AppResult.Failure(ErrorMapper.map(e)) }
    }
    override suspend fun completeRecovery(email: String, proof: String, password: String): AppResult<Unit> = withContext(dispatchers.io) {
        if (password.length < 8) return@withContext AppResult.Failure(AppError.Validation("Use at least 8 characters"))
        try {
            val verified = authApi.verifyRecovery(email, proof).toSession()
            authApi.updatePassword(verified.accessToken, password)
            runCatching { authApi.signOut(verified.accessToken, "global") }
            AppResult.Success(Unit)
        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; AppResult.Failure(ErrorMapper.map(e)) }
    }

    override suspend fun resetPasswordWithToken(accessToken: String, newPassword: String): AppResult<Unit> = withContext(dispatchers.io) {
        if (newPassword.length < 8) return@withContext AppResult.Failure(AppError.Validation("Use at least 8 characters"))
        try {
            authApi.updatePassword(accessToken, newPassword)
            runCatching { authApi.signOut(accessToken, "global") }
            AppResult.Success(Unit)
        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; AppResult.Failure(ErrorMapper.map(e)) }
    }

    override suspend fun signOut() {
        withContext(dispatchers.io) {
            val token = sessionStore.accessToken()
            runCatching { restApi.unregisterCurrentDevice(android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: "unknown-device") }
            if (token != null) runCatching { authApi.signOut(token) }
            // Signing out is deliberate: no "session ended" notice afterwards.
            _sessionEndedReason.value = null
            clearLocalSession()
        }
    }

    override suspend fun deleteAccount(): AppResult<Unit> = withContext(dispatchers.io) {
        try {
            val uid = sessionStore.userId()
            restApi.deleteMyAccount()
            if (uid != null) onboardingPreferences.clear(uid)
            clearLocalSession()
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            AppResult.Failure(ErrorMapper.map(t))
        }
    }

    override fun isLoggedIn(): Boolean = sessionStore.load() != null

    /**
     * Persists the session and records the onboarding intent for the account:
     *  - [newAccount] `true`  → brand-new sign-up; force profile setup once.
     *  - [newAccount] `false` → existing login; skip profile setup.
     *  - [newAccount] `null`  → unresolved (e.g. OTP); let the gate decide from
     *    the account's actual profile.
     */
    private suspend fun runAuth(
        newAccount: Boolean?,
        block: suspend () -> AuthSession,
    ): AppResult<AuthSession> {
        return try {
        val session = block()
        // Every successful sign-in/verification must yield a complete Supabase
        // session. Never persist a partial response as an authenticated user.
        if (session.userId.isBlank() || session.accessToken.isBlank() || session.refreshToken.isBlank()) {
            return AppResult.Failure(
                AppError.Unauthorized("GaGa could not establish a secure session. Please try signing in again."),
            )
        }
        sessionStore.save(session)
        // A fresh sign-in supersedes any "your session expired" notice.
        _sessionEndedReason.value = null
        when (newAccount) {
            true -> onboardingPreferences.markPending(session.userId)
            false -> onboardingPreferences.markCompleted(session.userId)
            null -> Unit
        }
        _sessionFlow.value = session
        AppResult.Success(session)
    } catch (t: Throwable) {
        if (t is kotlinx.coroutines.CancellationException) throw t
        AppResult.Failure(ErrorMapper.map(t))
        }
    }

    private fun clearLocalSession() {
        androidx.work.WorkManager.getInstance(context).cancelAllWork()
        database.clearAllTables()
        // Drafts are keyed by conversation id, and conversation ids survive a
        // sign-out, so an unsent draft could reappear in the composer for the
        // next account that signs in on this device. They are the user's own
        // words and must go with the session.
        draftStore.clearAll()
        context.cacheDir.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
        sessionStore.clear()
        _sessionFlow.value = null
    }

    private companion object {
        const val TAG = "AuthRepository"

        /** Shown on the sign-in screen after an involuntary sign-out. */
        const val SESSION_EXPIRED_MESSAGE =
            "Your session expired, so GaGa signed you out. Sign in again to continue."
    }
}
