package app.gagachat.feature.wallet

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gagachat.core.common.result.AppResult
import app.gagachat.core.data.repository.FriendsRepository
import app.gagachat.core.data.repository.WalletRepository
import app.gagachat.core.data.security.IntegrityDecision
import app.gagachat.core.data.security.IntegrityFeature
import app.gagachat.core.data.security.PlayIntegrityPolicy
import app.gagachat.core.data.security.PlayIntegrityRepository
import app.gagachat.core.model.Friend
import app.gagachat.core.ui.util.toUserMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SendCoinsUiState(
    val friends: List<Friend> = emptyList(),
    val selected: Friend? = null,
    val amountText: String = "",
    val note: String = "",
    val isSending: Boolean = false,
    val error: String? = null,
    /** True while the explicit "confirm this transfer" step is on screen. */
    val showConfirm: Boolean = false,
    /**
     * Live coin balance from the server-backed wallet record, or null while it
     * has not loaded. Never synthesised: if it is null the UI shows nothing
     * rather than a placeholder figure.
     */
    val availableCoins: Long? = null,
) {
    val amount: Long get() = amountText.toLongOrNull() ?: 0L
    val canSend: Boolean get() = selected != null && amount > 0 && !isSending

    /** True only when a real balance is known and the amount exceeds it. */
    val exceedsBalance: Boolean get() = availableCoins?.let { amount > it } == true
}

/** Send coins to a friend (Master Spec §C). */
@HiltViewModel
class SendCoinsViewModel @Inject constructor(
    private val walletRepository: WalletRepository,
    private val friendsRepository: FriendsRepository,
    private val integrityRepository: PlayIntegrityRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SendCoinsUiState())
    val state: StateFlow<SendCoinsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { friendsRepository.refresh() }
        viewModelScope.launch {
            friendsRepository.friends.collect { friends ->
                _state.update { it.copy(friends = friends) }
            }
        }
        // Bind the real wallet record so the sender can see what they actually
        // hold before confirming. The server remains authoritative for the
        // transfer itself.
        viewModelScope.launch { walletRepository.refresh() }
        viewModelScope.launch {
            walletRepository.wallet.collect { wallet ->
                _state.update { it.copy(availableCoins = wallet?.coins) }
            }
        }
    }

    fun select(friend: Friend) = _state.update { it.copy(selected = friend, error = null) }

    /** Selects a conversation recipient once the current friend list is available. */
    fun selectRecipient(userId: String) {
        if (userId.isBlank()) return
        _state.update { current ->
            if (current.selected != null) current
            else current.copy(selected = current.friends.firstOrNull { it.user.id == userId }, error = null)
        }
    }
    fun onAmountChange(value: String) = _state.update {
        it.copy(amountText = value.filter { c -> c.isDigit() }.take(9), error = null)
    }
    fun onNoteChange(value: String) = _state.update { it.copy(note = value, error = null) }

    /**
     * Opens the explicit confirmation step. Nothing is sent yet — the transfer
     * only leaves the device after the user confirms here, and the UI only shows
     * success once the server `wallet_transfer` RPC returns success.
     */
    fun requestConfirmation() {
        if (!_state.value.canSend) return
        _state.update { it.copy(showConfirm = true, error = null) }
    }

    fun dismissConfirmation() = _state.update { it.copy(showConfirm = false) }

    fun send(onSent: () -> Unit) {
        val snapshot = _state.value
        if (snapshot.isSending || !snapshot.showConfirm) return
        val target = snapshot.selected ?: return
        if (snapshot.amount <= 0) {
            _state.update { it.copy(showConfirm = false, error = "Enter an amount greater than zero") }
            return
        }
        // Claim the confirmed request before scheduling: queued taps must not launch another transfer.
        _state.update { it.copy(isSending = true, showConfirm = false, error = null) }
        viewModelScope.launch {
            // Server-evaluated Play Integrity gate for money movement. The
            // policy is off until the Play Integrity API is enabled and linked
            // to the Play listing, so this is a no-op in the current build.
            // When enabled it fails closed: neither a DENY nor an outage may
            // let a transfer through.
            if (PlayIntegrityPolicy.isEnforced(IntegrityFeature.WALLET_TRANSFER)) {
                when (integrityRepository.verify(IntegrityFeature.WALLET_TRANSFER)) {
                    is IntegrityDecision.Denied -> {
                        _state.update {
                            it.copy(
                                isSending = false,
                                error = "This device couldn't be verified for a transfer. " +
                                    "Use the version of GaGa installed from Google Play.",
                            )
                        }
                        return@launch
                    }
                    is IntegrityDecision.Unavailable -> {
                        _state.update {
                            it.copy(
                                isSending = false,
                                error = "Couldn't verify this device right now. " +
                                    "Check your connection and try again.",
                            )
                        }
                        return@launch
                    }
                    is IntegrityDecision.Allowed -> Unit
                }
            }
            val result = try {
                walletRepository.sendCoins(
                    toUserId = target.user.id,
                    toName = target.user.displayName,
                    amount = snapshot.amount,
                    note = snapshot.note.ifBlank { null },
                )
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update {
                    it.copy(isSending = false, error = "Transfer status couldn't be confirmed. Refresh wallet activity before retrying.")
                }
                return@launch
            }
            when (result) {
                is AppResult.Success -> {
                    _state.update { it.copy(isSending = false) }
                    onSent()
                }
                is AppResult.Failure -> _state.update {
                    it.copy(isSending = false, error = result.error.toUserMessage())
                }
                AppResult.Loading -> _state.update {
                    it.copy(
                        isSending = false,
                        error = "Transfer status is still being checked. Refresh wallet activity before retrying.",
                    )
                }
            }
        }
    }
}
