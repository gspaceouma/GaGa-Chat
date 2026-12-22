package app.gagachat.feature.settings.backup

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gagachat.core.common.result.AppResult
import app.gagachat.core.data.repository.AuthRepository
import app.gagachat.core.data.repository.LinkedGoogleAccount
import app.gagachat.feature.auth.presentation.login.GoogleCredentialSignIn
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BackupRestoreUiState(
    val isLoading: Boolean = true,
    val isLinking: Boolean = false,
    val googleAccount: LinkedGoogleAccount? = null,
    val message: String? = null,
)

@HiltViewModel
class BackupRestoreViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(BackupRestoreUiState())
    val state = _state.asStateFlow()

    init {
        refreshGoogleAccount()
    }

    fun refreshGoogleAccount() {
        if (_state.value.isLinking) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, message = null)
            when (val result = authRepository.getLinkedGoogleAccount()) {
                is AppResult.Success -> _state.value = _state.value.copy(
                    isLoading = false,
                    googleAccount = result.data,
                    message = null,
                )
                is AppResult.Failure -> _state.value = _state.value.copy(
                    isLoading = false,
                    message = "GaGa could not verify the linked Google account. Try again.",
                )
                AppResult.Loading -> Unit
            }
        }
    }

    fun linkGoogleAccount(activityContext: Context) {
        if (_state.value.isLinking || _state.value.googleAccount != null) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isLinking = true, message = null)
            try {
                val proof = GoogleCredentialSignIn.request(activityContext)
                when (val result = authRepository.linkGoogleIdentity(proof.idToken, proof.rawNonce)) {
                    is AppResult.Success -> {
                        when (val status = authRepository.getLinkedGoogleAccount()) {
                            is AppResult.Success -> _state.value = _state.value.copy(
                                isLoading = false,
                                googleAccount = status.data,
                                message = if (status.data == null) {
                                    "Google verification completed, but Supabase did not return a linked identity. Backup remains disabled."
                                } else {
                                    "Google account verified and linked to this GaGa account."
                                },
                            )
                            is AppResult.Failure -> _state.value = _state.value.copy(
                                message = "Google was linked, but GaGa could not reload its identity status. Reopen this screen to verify.",
                            )
                            AppResult.Loading -> Unit
                        }
                    }
                    is AppResult.Failure -> _state.value = _state.value.copy(
                        message = "Google could not be linked. Confirm Google Auth and manual identity linking are enabled in the GaGa Supabase project, then try again.",
                    )
                    AppResult.Loading -> Unit
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                _state.value = _state.value.copy(
                    message = "Google account selection or verification failed. No backup data was uploaded.",
                )
            } finally {
                _state.value = _state.value.copy(isLinking = false, isLoading = false)
            }
        }
    }
}
