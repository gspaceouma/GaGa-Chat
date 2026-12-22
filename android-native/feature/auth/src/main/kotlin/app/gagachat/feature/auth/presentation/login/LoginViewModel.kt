package app.gagachat.feature.auth.presentation.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gagachat.core.common.result.AppResult
import app.gagachat.core.data.repository.AuthRepository
import app.gagachat.core.ui.util.toUserMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LoginUiState(
    /**
     * Shown as a persistent banner (not a snackbar) when the app dropped the
     * session on its own -- revoked token, expired refresh token. The user was
     * mid-chat and is now staring at a login form, so the reason has to stay on
     * screen until they dismiss it or sign in.
     */
    val sessionNotice: String? = null,
    val recoveryNotice: String? = null,
    val recoveryBusy: Boolean = false,
    val identifier: String = "",
    val phoneNumber: String = "",
    val password: String = "",
    val identifierError: String? = null,
    val passwordError: String? = null,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val isAuthenticated: Boolean = false,
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    init {
        // Pick up an involuntary sign-out that happened before this screen was
        // composed (e.g. the refresh failed during app start-up).
        _state.update { it.copy(sessionNotice = authRepository.sessionEndedReason.value) }
    }

    /** Dismisses the "your session expired" banner. */
    fun consumeSessionNotice() {
        authRepository.consumeSessionEndedReason()
        _state.update { it.copy(sessionNotice = null) }
    }

    fun onIdentifierChange(value: String) {
        _state.update { it.copy(identifier = value, identifierError = null, errorMessage = null) }
    }

    fun onPhoneNumberChange(value: String) {
        _state.update { it.copy(phoneNumber = value, errorMessage = null) }
    }

    fun continueWithPhoneOtp(onContinue: (String) -> Unit) {
        val phone = _state.value.phoneNumber.trim().replace(" ", "")
        if (_state.value.isSubmitting) return
        if (!Regex("^\\+[1-9][0-9]{7,14}$").matches(phone)) {
            _state.update { it.copy(errorMessage = "Enter a valid international number, including country code (for example +8801XXXXXXXXX).") }
            return
        }
        _state.update { it.copy(isSubmitting = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = authRepository.sendOtp(email = null, phone = phone)) {
                is AppResult.Success -> {
                    _state.update { it.copy(isSubmitting = false) }
                    onContinue(phone)
                }
                is AppResult.Failure -> _state.update { it.copy(isSubmitting = false, errorMessage = result.error.toUserMessage()) }
                AppResult.Loading -> Unit
            }
        }
    }

    fun onPasswordChange(value: String) {
        _state.update { it.copy(password = value, passwordError = null, errorMessage = null) }
    }

    fun continueWithEmailCode(onContinue: (String) -> Unit) {
        if (_state.value.isSubmitting) return
        val email = _state.value.identifier.trim()
        val error = validateIdentifier(email)
        _state.update { it.copy(identifierError = error) }
        if (error == null) onContinue(email)
    }

    fun submit() {
        val current = _state.value
        if (current.isSubmitting || current.isAuthenticated) return
        val identifierError = validateIdentifier(current.identifier)
        val passwordError = if (current.password.isBlank()) "Password is required" else null
        if (identifierError != null || passwordError != null) {
            _state.update { it.copy(identifierError = identifierError, passwordError = passwordError) }
            return
        }
        _state.update { it.copy(isSubmitting = true, errorMessage = null) }
        viewModelScope.launch {
            // Email/password is the supported credential on this backend. Phone
            // sign-in is validated out earlier so we only ever send an email here.
            val result = authRepository.signIn(
                email = current.identifier.trim(),
                phone = null,
                password = current.password,
            )
            when (result) {
                is AppResult.Success -> _state.update {
                    it.copy(isSubmitting = false, isAuthenticated = true, sessionNotice = null)
                }
                is AppResult.Failure -> _state.update {
                    it.copy(isSubmitting = false, errorMessage = result.error.toUserMessage())
                }
                AppResult.Loading -> Unit
            }
        }
    }

    /** Server validates Google ID token and links only permitted Supabase identities. */
    fun signInWithGoogle(idToken: String, nonce: String) {
        if (_state.value.isSubmitting || _state.value.isAuthenticated) return
        _state.update { it.copy(isSubmitting = true, errorMessage = null) }
        viewModelScope.launch {
            val result = authRepository.signInWithGoogle(idToken, nonce)
            when (result) {
                is AppResult.Success ->
                    _state.update {
                        it.copy(isSubmitting = false, isAuthenticated = true, sessionNotice = null)
                    }
                is AppResult.Failure ->
                    _state.update { it.copy(isSubmitting = false, errorMessage = result.error.toUserMessage()) }
                AppResult.Loading -> _state.update { it.copy(isSubmitting = false) }
            }
        }
    }

    fun googleCredentialUnavailable() {
        _state.update {
            it.copy(errorMessage = "Google sign-in is unavailable. Use email or try again later.")
        }
    }

    fun requestRecovery(email: String) {
        val invalid = validateIdentifier(email)
        if (invalid != null) { _state.update { it.copy(recoveryNotice = invalid) }; return }
        if (_state.value.recoveryBusy) return
        _state.update { it.copy(recoveryBusy = true, recoveryNotice = null) }
        viewModelScope.launch {
            val result = authRepository.requestRecovery(email.trim())
            _state.update { it.copy(recoveryBusy = false, recoveryNotice = if (result is AppResult.Failure) result.error.toUserMessage() else "If an account exists, we emailed a password-reset link. Open the email and tap the link, or copy it and paste it below.") }
        }
    }
    fun completeRecovery(email: String, proof: String, password: String, confirmation: String) {
        if (_state.value.recoveryBusy) return
        if (password.length < 8 || password != confirmation || proof.isBlank()) { _state.update { it.copy(recoveryNotice = "Paste the reset link (or code) from the email, and enter matching passwords of at least 8 characters.") }; return }
        _state.update { it.copy(recoveryBusy = true, recoveryNotice = null) }
        viewModelScope.launch {
            val result = authRepository.completeRecovery(email.trim(), proof.trim(), password)
            _state.update { it.copy(recoveryBusy = false, password = "", recoveryNotice = if (result is AppResult.Failure) "Recovery failed or the proof expired. Request a new email and retry." else "Password updated. Close this dialog and sign in with your new password.") }
        }
    }

    fun consumeError() = _state.update { it.copy(errorMessage = null) }

    /**
     * The backend currently only enables the email provider, so we validate for a
     * real email address and give phone-number typers a clear, actionable message
     * instead of letting the request fail with a cryptic provider error.
     */
    private fun validateIdentifier(value: String): String? {
        val trimmed = value.trim()
        return when {
            trimmed.isEmpty() -> "Email address is required"
            looksLikePhone(trimmed) ->
                "Phone sign-in isn't available yet — please use your email address."
            !android.util.Patterns.EMAIL_ADDRESS.matcher(trimmed).matches() ->
                "Enter a valid email address"
            else -> null
        }
    }

    private fun looksLikePhone(value: String): Boolean {
        if (value.contains("@")) return false
        val digits = value.count { it.isDigit() }
        val others = value.count { it == '+' || it == '-' || it == ' ' || it == '(' || it == ')' }
        return digits >= 7 && (digits + others) == value.length
    }
}
