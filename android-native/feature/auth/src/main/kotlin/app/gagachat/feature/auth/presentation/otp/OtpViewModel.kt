package app.gagachat.feature.auth.presentation.otp

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gagachat.core.common.result.AppResult
import app.gagachat.core.data.repository.AuthRepository
import app.gagachat.core.ui.util.toUserMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OtpUiState(
    val code: String = "",
    val isVerifying: Boolean = false,
    val isResending: Boolean = false,
    val isSending: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val isAuthenticated: Boolean = false,
    val resendCooldownSeconds: Int = 0,
)

@HiltViewModel
class OtpViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(OtpUiState())
    val state: StateFlow<OtpUiState> = _state.asStateFlow()

    /** Guards the one-time initial send so re-entering the screen doesn't spam. */
    private var initialSendStarted = false

    fun onCodeChange(value: String) {
        val trimmed = value.trim()
        _state.update { it.copy(code = trimmed, errorMessage = null) }
        // A typed 6-digit code verifies automatically; a pasted link waits for the
        // explicit "Verify" tap (it is far longer than a code).
        if (trimmed.length == 6 && trimmed.all { it.isDigit() }) verify(trimmed)
    }

    /**
     * Sends the sign-in email the first time the screen is shown. Previously the
     * "Email me a sign-in code instead" button only navigated here without ever
     * requesting the email, so nothing was ever delivered.
     */
    fun sendInitial() {
        if (initialSendStarted) return
        initialSendStarted = true
        if (isSignupConfirmation) {
            // Signup itself already sent the confirmation email. Start the
            // resend cooldown immediately so users cannot hit Supabase's
            // confirmation-email rate limit by tapping Resend on first render.
            _state.update {
                it.copy(infoMessage = "Confirmation email sent. Open the link in your inbox to finish creating your account.")
            }
            startCooldown()
            return
        }
        _state.update { it.copy(isSending = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = authRepository.sendOtp(email = pendingEmail, phone = pendingPhone)) {
                is AppResult.Success -> {
                    val message = if (pendingPhone != null) "We sent an SMS verification code to $identifierLabel" else "We emailed a sign-in link to $identifierLabel"
                    _state.update { it.copy(isSending = false, infoMessage = message) }
                    startCooldown()
                }
                is AppResult.Failure -> _state.update {
                    it.copy(isSending = false, errorMessage = result.error.toUserMessage())
                }
                AppResult.Loading -> _state.update { it.copy(isSending = false) }
            }
        }
    }

    fun verify(proof: String = _state.value.code) {
        val value = proof.trim()
        if (_state.value.isVerifying || _state.value.isSending) return
        if (value.isEmpty()) {
            _state.update { it.copy(errorMessage = "Enter the code or paste the sign-in link") }
            return
        }
        val looksLikeLink = value.contains("://") || value.contains("token=")
        if (!looksLikeLink && value.count { it.isDigit() } < 6) {
            _state.update { it.copy(errorMessage = "Enter the 6-digit code or paste the sign-in link") }
            return
        }
        _state.update { it.copy(isVerifying = true, errorMessage = null) }
        viewModelScope.launch {
            val result = when {
                isSignupConfirmation -> pendingEmail?.let {
                    authRepository.verifySignupOtp(email = it, proof = value)
                } ?: AppResult.Failure(app.gagachat.core.common.result.AppError.Validation("Email address is missing"))
                pendingPhone != null -> authRepository.verifyOtp(email = null, phone = pendingPhone, token = value)
                else -> authRepository.verifyEmailOtp(email = pendingEmail, proof = value)
            }
            when (result) {
                is AppResult.Success -> _state.update { it.copy(isVerifying = false, isAuthenticated = true) }
                is AppResult.Failure -> _state.update {
                    it.copy(isVerifying = false, errorMessage = result.error.toUserMessage())
                }
                AppResult.Loading -> _state.update { it.copy(isVerifying = false) }
            }
        }
    }

    fun resend() {
        if (_state.value.resendCooldownSeconds > 0 || _state.value.isResending || _state.value.isSending) return
        _state.update { it.copy(isResending = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = if (isSignupConfirmation) {
                pendingEmail?.let { authRepository.resendSignupConfirmation(it) }
                    ?: AppResult.Failure(app.gagachat.core.common.result.AppError.Validation("Email address is missing"))
            } else {
                authRepository.sendOtp(email = pendingEmail, phone = pendingPhone)
            }) {
                is AppResult.Success -> {
                    val message = when {
                        isSignupConfirmation -> "A new account confirmation link was sent"
                        pendingPhone != null -> "A new SMS verification code was sent"
                        else -> "A new sign-in link was sent"
                    }
                    _state.update { it.copy(isResending = false, infoMessage = message) }
                    startCooldown()
                }
                is AppResult.Failure -> _state.update {
                    it.copy(isResending = false, errorMessage = result.error.toUserMessage())
                }
                AppResult.Loading -> _state.update { it.copy(isResending = false) }
            }
        }
    }

    private fun startCooldown() {
        viewModelScope.launch {
            for (s in 60 downTo 1) {
                _state.update { it.copy(resendCooldownSeconds = s) }
                delay(1000)
            }
            _state.update { it.copy(resendCooldownSeconds = 0) }
        }
    }

    fun consumeMessages() = _state.update { it.copy(errorMessage = null, infoMessage = null) }

    // Set by the route before verification.
    var pendingEmail: String? = null
    var pendingPhone: String? = null
    var isSignupConfirmation: Boolean = false

    private val identifierLabel: String get() = pendingEmail ?: pendingPhone ?: "your email"
}
