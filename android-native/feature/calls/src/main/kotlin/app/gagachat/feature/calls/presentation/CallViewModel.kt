package app.gagachat.feature.calls.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.gagachat.core.common.result.AppResult
import app.gagachat.core.data.call.CallSignalingCoordinator
import app.gagachat.core.data.repository.AuthRepository
import app.gagachat.core.data.repository.CallRepository
import app.gagachat.core.data.repository.ConversationRepository
import app.gagachat.core.data.repository.FriendsRepository
import app.gagachat.core.model.CallSession
import app.gagachat.core.model.CallSignal
import app.gagachat.core.model.CallSignalKind
import app.gagachat.core.model.CallStatus
import app.gagachat.core.model.CallType
import app.gagachat.core.model.Friend
import app.gagachat.core.ui.util.toUserMessage
import app.gagachat.feature.calls.call.AudioDeviceInfo
import app.gagachat.feature.calls.call.CallConnection
import app.gagachat.feature.calls.call.CallDiagnostics
import app.gagachat.feature.calls.call.CallEndedInfo
import app.gagachat.feature.calls.call.AddParticipantBlock
import app.gagachat.feature.calls.call.CallParticipantPolicy
import app.gagachat.feature.calls.call.CallPeer
import app.gagachat.feature.calls.call.CallPreferences
import app.gagachat.feature.calls.call.CallSoundPlayer
import app.gagachat.feature.calls.call.LiveKitCallManager
import dagger.hilt.android.lifecycle.HiltViewModel
import io.livekit.android.renderer.SurfaceViewRenderer
import io.livekit.android.room.participant.ConnectionQuality
import io.livekit.android.room.track.screencapture.ScreenCaptureParams
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject

/**
 * High-level call lifecycle used by the UI (PDF \u00a78).
 *
 * After the LiveKit migration the responsibilities are split as follows:
 *  * **Media** \u2014 [LiveKitCallManager] owns the WebRTC room (join/leave, tracks,
 *    audio routing, remote participants).
 *  * **Signalling** \u2014 [CallSignalingCoordinator] owns the Supabase Realtime
 *    broadcast channel that carries ring / accept / reject / hang-up. LiveKit has
 *    no notion of "ringing", so the invite handshake is ours.
 *  * **Durability** \u2014 this ViewModel owns call history, the CALL_EVENT chat item
 *    and the final status/duration, so the ephemeral media session and the
 *    permanent record stay cleanly separated.
 */
enum class CallPhase {
    IDLE,
    OUTGOING_RINGING,
    INCOMING_RINGING,
    CONNECTING,
    CONNECTED,
    ENDED,
}

data class CallUiState(
    val history: List<CallSession> = emptyList(),
    val isLoading: Boolean = true,
    val mediaNotice: String? = null,
    val error: String? = null,
    /** True while the terminal call record is being persisted. */
    val isSavingHistory: Boolean = false,
    /** Final status retained so a failed history write can be retried safely. */
    val pendingHistoryStatus: CallStatus? = null,
    /** Duration retained with the pending terminal record for an idempotent retry. */
    val pendingHistoryDurationMs: Long? = null,
    val phase: CallPhase = CallPhase.IDLE,
    val activeCall: CallSession? = null,
    /** Server call id of the in-flight call, if one exists. */
    val callId: String? = null,
    val conversationId: String? = null,
    val peerId: String? = null,
    val peerName: String? = null,
    val peerAvatar: String? = null,
    /** True when this call carries video in either direction. */
    val isVideoCall: Boolean = false,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isVideoEnabled: Boolean = false,
    val elapsedSeconds: Long = 0L,
    /** True once the LiveKit room has been joined for this call. */
    val callLaunched: Boolean = false,
    /** True while the LiveKit room is connected and calls can flow. */
    val callingReady: Boolean = false,
    /**
     * True once the peer actually joined the room (i.e. the call was answered).
     * This is the durable "was connected" signal: unlike [elapsedSeconds] it
     * survives a peer hanging up within the first second, so a short but answered
     * call is not misclassified as MISSED.
     */
    val hasConnected: Boolean = false,
    /** Remote participants currently in the room. */
    val peers: List<CallPeer> = emptyList(),
    val connectionQuality: ConnectionQuality = ConnectionQuality.UNKNOWN,
    /**
     * True while connectivity was lost mid-call and the room has not recovered.
     * Distinct from [connection]: the call is not over, the radio is just
     * catching up, so the surface says "Reconnecting…" instead of "Call ended".
     */
    val networkRecovering: Boolean = false,
    /** Low-level transport state, used to surface a "Reconnecting…" banner. */
    val connection: CallConnection = CallConnection.IDLE,
    /** Audio outputs the call can be routed through right now (live). */
    val audioDevices: List<AudioDeviceInfo> = emptyList(),
    /** The audio output call audio is currently playing through. */
    val currentAudioDevice: AudioDeviceInfo? = null,
    /** Live media diagnostics for the in-call stats panel. */
    val diagnostics: CallDiagnostics = CallDiagnostics(),
    /** True while this device is publishing its screen. */
    val isScreenSharing: Boolean = false,
    /** True when the room negotiated end-to-end encryption. */
    val isEncrypted: Boolean = false,
    /** True when more than one remote participant is in the room. */
    val isGroupCall: Boolean = false,
    /** A remote participant currently sharing their screen, if any. */
    val screenSharingPeer: CallPeer? = null,
    /** True when the local participant has raised their hand. */
    val isHandRaised: Boolean = false,
    /** Identities with a raised hand, including the local participant. */
    val raisedHands: Set<String> = emptySet(),
    /** True when the host locked the room against new joiners. */
    val isRoomLocked: Boolean = false,
    /** Latest moderation message from the host, if any. */
    val moderationNotice: String? = null,
    /** Settings → Calls → Network quality warnings. Hides the quality pill. */
    val showQualityWarnings: Boolean = true,
    /** Settings → Calls → Mirror self-view. Initial state of the local preview. */
    val mirrorSelfView: Boolean = true,
    /** Settings → Calls → Low-data mode (360p camera, audio-first). */
    val lowDataMode: Boolean = false,
    /** Settings → Calls → Call waiting. When off, a second call is rejected busy. */
    val callWaitingEnabled: Boolean = true,
    /** Settings → Calls → Default speaker ("Automatic" follows the call type). */
    val defaultSpeaker: String = CallPreferences.AUTOMATIC,
    /** Bluetooth policy selected in Settings → Calls. */
    val bluetoothBehaviour: String = CallPreferences.BLUETOOTH_AUTOMATIC,
    /** Opens the output picker once after joining when Ask each call is selected. */
    val askAudioRoute: Boolean = false,
    /** Identity of the participant promoted to the full-width pinned tile. */
    val pinnedPeerId: String? = null,
    /** True while an "add participant" invite is in flight. */
    val isAddingParticipant: Boolean = false,
    /** User-facing error from the last invite attempt; cleared on dismiss. */
    val addParticipantError: String? = null,
    /** Monotonic count of successful invites; the picker closes when it grows. */
    val participantAddCount: Int = 0,
) {
    /** The remote participant the call surface should render, if any. */
    val primaryPeer: CallPeer? get() = peers.firstOrNull()

    /** True when any participant (local or remote) is sharing a screen. */
    val anyScreenShare: Boolean get() = isScreenSharing || screenSharingPeer != null

    /**
     * True while the SDK is trying to recover a dropped media connection. The
     * call is still alive, so the UI must say "reconnecting" instead of ending.
     */
    val isReconnecting: Boolean get() = connection == CallConnection.RECONNECTING

    /** True when the call is answered and media is flowing normally. */
    val isLive: Boolean get() = phase == CallPhase.CONNECTED && !isReconnecting

    /** The pinned participant, if they are still in the call. */
    val pinnedPeer: CallPeer? get() = pinnedPeerId?.let { id -> peers.firstOrNull { it.identity == id } }
}

@HiltViewModel
class CallViewModel @Inject constructor(
    private val callRepository: CallRepository,
    private val authRepository: AuthRepository,
    private val conversationRepository: ConversationRepository,
    private val friendsRepository: FriendsRepository,
    private val liveKitCallManager: LiveKitCallManager,
    private val callSignalingCoordinator: CallSignalingCoordinator,
    private val callSoundPlayer: CallSoundPlayer,
    private val callPreferences: CallPreferences,
) : ViewModel() {

    private val _state = MutableStateFlow(CallUiState())
    val state: StateFlow<CallUiState> = _state.asStateFlow()

    /** Friends the host can invite into the live call. */
    val friends: StateFlow<List<Friend>> = friendsRepository.friends

    /** The server call id of the in-flight call, persisted when it finishes. */
    private var activeCallId: String? = null
    private var setupJob: Job? = null

    /**
     * Fires when an outgoing call is never answered. LiveKit is a pure media
     * transport and has no notion of "ringing", so the ring timeout is ours to
     * enforce; without it an unanswered call would ring forever and leave a
     * durable server row stuck in `ringing`.
     */
    private var ringTimeoutJob: Job? = null

    /**
     * Fires when an incoming call is never answered and the caller never
     * withdraws the invite (e.g. their process died). Mirrors [ringTimeoutJob]
     * for the callee so a stale invite cannot ring forever.
     */
    private var incomingTimeoutJob: Job? = null
    private var connectionTimeoutJob: Job? = null

    init {
        observeHistory()
        refreshHistory()
        observeCallManager()
        observeSignaling()
        observeCallPreferences()
        // The add-participant picker needs the friend list, which may not have
        // been loaded yet in a cold start straight into a call. Best-effort:
        // a failure just leaves the picker showing whatever is cached.
        viewModelScope.launch { runCatching { friendsRepository.refresh() } }
    }

    // ---- Observation -------------------------------------------------------

    /**
     * Mirrors the LiveKit room state into the immutable UI state. Every flow the
     * call surface renders is derived from the SDK here, so the composables stay
     * free of SDK types (apart from the video renderer itself).
     */
    private fun observeCallManager() {
        viewModelScope.launch {
            liveKitCallManager.durationSeconds.collect { seconds ->
                if (activeCallId != null) {
                    _state.update { it.copy(elapsedSeconds = seconds) }
                }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.connection.collect { connection ->
                _state.update {
                    it.copy(
                        callingReady = connection == CallConnection.CONNECTED,
                        connection = connection,
                    )
                }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.peers.collect { peers ->
                _state.update { current ->
                    // The call is only really "connected" once the other party is
                    // in the room \u2014 joining the SFU alone is not an answered call,
                    // and counting ring time as talk time produced the misleading
                    // "0m 0s" history rows the old implementation suffered from.
                    val nextPhase = when {
                        peers.isEmpty() || activeCallId == null -> current.phase
                        current.phase == CallPhase.ENDED -> current.phase
                        else -> {
                            // The other party is in the room, so the ring is over
                            // and the "no answer" timer must not fire mid-call.
                            cancelRingTimeout()
                            cancelIncomingTimeout()
                            cancelConnectionTimeout()
                            if (current.phase != CallPhase.CONNECTED) {
                                activeCallId?.let { callId ->
                                    viewModelScope.launch {
                                        try {
                                            callRepository.markConnected(callId)
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            // LiveKit room membership is authoritative; history sync can reconcile this marker.
                                        }
                                    }
                                }
                            }
                            // Conversation audio is about to begin: the ringtone /
                            // ringback must stop before the first word is spoken.
                            callSoundPlayer.stop()
                            CallPhase.CONNECTED
                        }
                    }
                    current.copy(
                        peers = peers,
                        isGroupCall = peers.size > 1,
                        screenSharingPeer = peers.firstOrNull { it.isScreenSharing },
                        phase = nextPhase,
                        // Latched once the peer joins; never cleared mid-call so a
                        // brief connection still counts as an answered call.
                        hasConnected = current.hasConnected || nextPhase == CallPhase.CONNECTED,
                        connectionQuality = peers.firstOrNull()?.connectionQuality
                            ?: current.connectionQuality,
                    )
                }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.isMicrophoneEnabled.collect { enabled ->
                _state.update { it.copy(isMuted = !enabled) }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.isCameraEnabled.collect { enabled ->
                _state.update { it.copy(isVideoEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.isSpeakerOn.collect { enabled ->
                _state.update { it.copy(isSpeakerOn = enabled) }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.audioDevices.collect { devices ->
                _state.update { it.copy(audioDevices = devices) }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.currentAudioDevice.collect { device ->
                _state.update { it.copy(currentAudioDevice = device) }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.diagnostics.collect { diagnostics ->
                _state.update { it.copy(diagnostics = diagnostics) }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.isScreenSharing.collect { sharing ->
                _state.update { it.copy(isScreenSharing = sharing) }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.isEncrypted.collect { encrypted ->
                _state.update { it.copy(isEncrypted = encrypted) }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.isHandRaised.collect { raised ->
                _state.update { it.copy(isHandRaised = raised) }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.raisedHands.collect { hands ->
                _state.update { it.copy(raisedHands = hands) }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.isRoomLocked.collect { locked ->
                _state.update { it.copy(isRoomLocked = locked) }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.moderationNotice.collect { notice ->
                _state.update { it.copy(moderationNotice = notice) }
            }
        }
        viewModelScope.launch {
            liveKitCallManager.callEnded.collect { info -> onCallEnded(info) }
        }
    }

    /**
     * Reacts to the peer's signalling. A hang-up, reject or busy answer from the
     * other side has to end the call locally too, otherwise the room would stay
     * open until the SDK's own timeout.
     */
    /**
     * Mirrors the Settings → Calls preferences into both the UI state and the
     * call manager. These are the controls users actually expect to change
     * behaviour (default speaker, low-data mode, quality warnings and mirroring).
     * Call waiting remains planned until the signalling layer can send and
     * process an explicit busy response.
     */
    private fun observeCallPreferences() {
        viewModelScope.launch {
            callPreferences.defaultSpeaker.collect { value ->
                _state.update { it.copy(defaultSpeaker = value) }
                liveKitCallManager.defaultAudioRoute = if (value == CallPreferences.BLUETOOTH) "bluetooth" else null
                liveKitCallManager.defaultSpeakerOn = when (value) {
                    CallPreferences.SPEAKER -> true
                    CallPreferences.EARPIECE -> false
                    // Automatic follows the call type; Bluetooth is applied explicitly by LiveKitCallManager.
                    else -> null
                }
            }
        }
        viewModelScope.launch {
            callPreferences.bluetoothBehaviour.collect { value ->
                _state.update { it.copy(bluetoothBehaviour = value) }
                liveKitCallManager.bluetoothBehaviour = value
            }
        }
        viewModelScope.launch {
            callPreferences.qualityWarningsEnabled.collect { enabled ->
                _state.update { it.copy(showQualityWarnings = enabled) }
            }
        }
        viewModelScope.launch {
            callPreferences.mirrorSelfView.collect { enabled ->
                _state.update { it.copy(mirrorSelfView = enabled) }
            }
        }
        viewModelScope.launch {
            callPreferences.lowDataMode.collect { enabled ->
                _state.update { it.copy(lowDataMode = enabled) }
                liveKitCallManager.lowDataMode = enabled
            }
        }
        viewModelScope.launch {
            callPreferences.callWaitingEnabled.collect { enabled ->
                _state.update { it.copy(callWaitingEnabled = enabled) }
            }
        }
    }

    private fun observeSignaling() {
        viewModelScope.launch {
            callSignalingCoordinator.signals.collect { signal -> onSignal(signal) }
        }
    }

    private fun onSignal(signal: CallSignal) {
        val selfId = authRepository.sessionFlow.value?.userId ?: return
        if (signal.fromUserId == selfId) return
        val callId = activeCallId ?: return
        if (signal.callId != callId || signal.toUserId != selfId) return
        if (signal.fromUserId != _state.value.peerId) return
        when (signal.kind) {
            CallSignalKind.ACCEPT -> {
                if (_state.value.phase == CallPhase.OUTGOING_RINGING) {
                    cancelRingTimeout()
                    callSoundPlayer.stop()
                    _state.update { it.copy(phase = CallPhase.CONNECTING) }
                    startConnectionTimeout()
                }
            }
            CallSignalKind.REJECT -> {
                liveKitCallManager.disconnect()
                finalizeCall(CallStatus.REJECTED)
            }
            CallSignalKind.BUSY -> {
                liveKitCallManager.disconnect()
                finalizeCall(CallStatus.BUSY)
            }
            CallSignalKind.HANGUP -> {
                liveKitCallManager.disconnect()
                finalizeCall(CallStatus.ENDED)
            }

            else -> Unit
        }
    }

    private fun observeHistory() {
        viewModelScope.launch {
            callRepository.observeHistory().collect { calls ->
                _state.update { it.copy(history = calls, isLoading = false) }
            }
        }
    }

    fun refreshHistory() {
        viewModelScope.launch {
            _state.update { it.copy(error = null) }
            try {
                callRepository.syncHistory()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Avoid exposing backend URLs, project identifiers, or raw response bodies.
                val message = callHistorySyncFailureMessage(
                    hasCachedHistory = _state.value.history.isNotEmpty(),
                )
                _state.update { it.copy(error = message, isLoading = false) }
            }
        }
    }

    /** Removes a single entry from the call history list. */
    fun deleteCall(callId: String) {
        viewModelScope.launch {
            try {
                callRepository.deleteCall(callId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(error = "Couldn't remove the call record. Try again.") }
            }
        }
    }

    /** Clears the entire call history list. */
    fun clearHistory() {
        viewModelScope.launch {
            try {
                callRepository.clearHistory()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(error = "Couldn't clear call history. Try again.") }
            }
        }
    }

    // ---- Outgoing ----------------------------------------------------------

    /**
     * Resolves the peer from the conversation, records the call session, rings the
     * callee over Supabase Realtime and joins the LiveKit room.
     *
     * The caller joins the room immediately so that the callee can start
     * publishing the moment they accept; the UI keeps showing "Ringing\u2026" until a
     * remote participant actually appears.
     */
    fun startCallForConversation(conversationId: String, isVideo: Boolean) {
        val session = authRepository.sessionFlow.value ?: return
        val currentUserId = session.userId
        if (_state.value.phase in setOf(CallPhase.CONNECTING, CallPhase.OUTGOING_RINGING, CallPhase.INCOMING_RINGING, CallPhase.CONNECTED)) return
        _state.update {
            it.copy(
                phase = CallPhase.CONNECTING,
                activeCall = null,
                callId = null,
                peerId = null,
                peerName = null,
                peerAvatar = null,
                peers = emptyList(),
                elapsedSeconds = 0L,
                hasConnected = false,
                conversationId = conversationId,
                isVideoCall = isVideo,
                isVideoEnabled = isVideo,
                error = null,
            )
        }
        setupJob = viewModelScope.launch {
            try {
                liveKitCallManager.ensureInitialized()
                val conversation = withTimeout(10_000L) {
                    conversationRepository.observeConversation(conversationId).filterNotNull().first()
                }
                val peer = conversation?.otherMember(currentUserId)
                val peerId = peer?.userId ?: error("This conversation has no callable peer.")
                val peerName = peer?.displayName?.takeIf { it.isNotBlank() }
                    ?: conversation?.displayTitle(currentUserId) ?: "GaGa User"
                val peerAvatar = peer?.avatar
                _state.update { it.copy(peerId = peerId, peerName = peerName, peerAvatar = peerAvatar) }
                val type = if (isVideo) CallType.VIDEO else CallType.AUDIO

                when (
                    val result = withTimeout(15_000L) { callRepository.startCall(
                        conversationId = conversationId,
                        initiatorId = currentUserId,
                        peerId = peerId,
                        peerName = peerName,
                        peerAvatar = peerAvatar,
                        type = type,
                    ) }
                ) {
                    is AppResult.Success -> {
                        val callId = result.data.id
                        activeCallId = callId
                        _state.update {
                            it.copy(
                                phase = CallPhase.OUTGOING_RINGING,
                                activeCall = result.data,
                                callId = callId,
                                peerId = peerId,
                                peerName = peerName,
                                peerAvatar = peerAvatar,
                                isVideoCall = isVideo,
                                isVideoEnabled = isVideo,
                                elapsedSeconds = 0L,
                                hasConnected = false,
                            )
                        }
                        startRingTimeout()
                        // Ring the callee's personal inbox, then join the per-call
                        // topic so both sides hear accept/reject/hang-up.
                        callSignalingCoordinator.joinCall(callId)
                        callSignalingCoordinator.ring(
                            toUserId = peerId,
                            signal = CallSignalingCoordinator.invite(
                                callId = callId,
                                conversationId = conversationId,
                                fromUserId = currentUserId,
                                toUserId = peerId,
                                payload = buildJsonObject {
                                    put("name", session.displayName ?: "GaGa User")
                                    put("video", isVideo)
                                    put("conversationId", conversationId)
                                },
                            ),
                        )
                        val joined = liveKitCallManager.connect(
                            callId = callId,
                            userId = currentUserId,
                            userName = session.displayName ?: "GaGa User",
                            isVideo = isVideo,
                            conversationId = conversationId,
                            peerUserId = peerId,
                            isOutgoing = true,
                        )
                        if (joined) {
                            _state.update { it.copy(
                                callLaunched = true,
                                mediaNotice = liveKitCallManager.lastError,
                                askAudioRoute = (callPreferences.bluetoothBehaviour.firstOrNull()
                                    ?: _state.value.bluetoothBehaviour) == CallPreferences.BLUETOOTH_ASK,
                            ) }
                            // Let the SDK acquire audio first so it cannot immediately
                            // interrupt ringback with its initial focus request.
                            if (_state.value.phase == CallPhase.OUTGOING_RINGING) {
                                callSoundPlayer.startOutgoing()
                            }
                        } else {
                            liveKitCallManager.disconnect()
                            finalizeCall(CallStatus.FAILED, liveKitCallManager.lastError
                                ?: "Could not start the call. Please try again.")
                        }
                    }

                    is AppResult.Failure ->
                        _state.update { it.copy(phase = CallPhase.ENDED, error = result.error.toUserMessage()) }

                    AppResult.Loading -> Unit
                }
            } catch (timeout: TimeoutCancellationException) {
                liveKitCallManager.disconnect()
                finalizeCall(CallStatus.FAILED, "Call setup timed out. Please try again.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                liveKitCallManager.disconnect()
                finalizeCall(CallStatus.FAILED, "Could not start the call. Please try again.")
            }
        }
    }

    // ---- Incoming ----------------------------------------------------------

    /**
     * Prepares the incoming-call surface. Called from the incoming-call route,
     * which is reached either from the full-screen call notification or from a
     * live Realtime invite while the app is in the foreground.
     *
     * Only signalling is joined here: the callee enters the LiveKit room when they
     * actually accept, so a declined call never costs media time.
     */
    fun prepareIncomingCall(conversationId: String, callId: String?, isVideo: Boolean) {
        val session = authRepository.sessionFlow.value ?: return
        val currentUserId = session.userId
        if (_state.value.phase == CallPhase.CONNECTED ||
            _state.value.phase == CallPhase.CONNECTING ||
            _state.value.phase == CallPhase.OUTGOING_RINGING
        ) {
            return
        }
        if (callId.isNullOrBlank()) return
        if (_state.value.phase == CallPhase.INCOMING_RINGING) return
        activeCallId = callId
        callSignalingCoordinator.joinCall(callId)
        _state.update {
            it.copy(
                phase = CallPhase.INCOMING_RINGING,
                callId = callId,
                conversationId = conversationId,
                isVideoCall = isVideo,
                isVideoEnabled = false,
                elapsedSeconds = 0L,
                hasConnected = false,
                error = null,
            )
        }
        startIncomingTimeout()
        // Ring the device: this is the sound that was missing. It loops until the
        // call is accepted, rejected, cancelled, times out or otherwise ends.
        callSoundPlayer.startIncoming(conversationId)
        viewModelScope.launch {
            val conversation = withTimeoutOrNull(10_000L) {
                conversationRepository.observeConversation(conversationId).filterNotNull().first()
            }
            if (activeCallId != callId) return@launch
            val peer = conversation?.otherMember(currentUserId)
            _state.update {
                it.copy(
                    peerId = peer?.userId,
                    peerName = peer?.displayName?.takeIf { name -> name.isNotBlank() }
                        ?: conversation?.displayTitle(currentUserId) ?: "GaGa User",
                    peerAvatar = peer?.avatar,
                )
            }
        }
    }

    /** Accepts an incoming call: joins the room and tells the caller we're in. */
    fun acceptCall() {
        if (_state.value.phase != CallPhase.INCOMING_RINGING) return
        cancelIncomingTimeout()
        val callId = activeCallId ?: _state.value.callId
        if (callId == null) {
            _state.update {
                it.copy(phase = CallPhase.ENDED, error = "This call is no longer available.")
            }
            return
        }
        val session = authRepository.sessionFlow.value ?: return
        // The user answered: the ringtone must stop immediately, before the room
        // is even joined.
        callSoundPlayer.stop()
        _state.update { it.copy(phase = CallPhase.CONNECTING, error = null) }
        startConnectionTimeout()
        setupJob = viewModelScope.launch {
            try {
                liveKitCallManager.ensureInitialized()
                callSignalingCoordinator.joinCall(callId)
                broadcastSignal(CallSignalKind.ACCEPT)
                val joined = liveKitCallManager.connect(
                    callId = callId,
                    userId = session.userId,
                    userName = session.displayName ?: "GaGa User",
                    isVideo = _state.value.isVideoCall,
                    conversationId = _state.value.conversationId.orEmpty(),
                    peerUserId = _state.value.peerId,
                    isOutgoing = false,
                )
                if (joined) {
                    _state.update { it.copy(
                        callLaunched = true,
                        mediaNotice = liveKitCallManager.lastError,
                        askAudioRoute = callPreferences.bluetoothBehaviour.firstOrNull()
                            ?.let { it == CallPreferences.BLUETOOTH_ASK } ?: false,
                    ) }
                } else {
                    liveKitCallManager.disconnect()
                    finalizeCall(CallStatus.FAILED, liveKitCallManager.lastError ?: "Could not join the call.")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                liveKitCallManager.disconnect()
                finalizeCall(CallStatus.FAILED, "Could not join the call. Please try again.")
            }
        }
    }

    // ---- In-call controls --------------------------------------------------

    /** Ends the active call for both parties. */
    fun endCall() {
        // Cancelling before the callee answers is a distinct case: the callee is
        // still subscribed only to its personal inbox (it joins the per-call
        // topic when it accepts), so a plain per-call hang-up would never reach
        // it and its phone would keep ringing. Route it through the inbox too.
        if (_state.value.phase == CallPhase.OUTGOING_RINGING) {
            cancelOutgoingRing(error = null)
            return
        }
        broadcastSignal(CallSignalKind.HANGUP)
        liveKitCallManager.disconnect()
        finalizeCall(CallStatus.ENDED)
    }

    /** Declines an incoming call. */
    fun rejectCall() {
        broadcastSignal(CallSignalKind.REJECT)
        liveKitCallManager.disconnect()
        finalizeCall(CallStatus.REJECTED)
    }

    private val mediaControlMutex = Mutex()

    fun toggleMute() {
        viewModelScope.launch {
            mediaControlMutex.withLock {
                val enabled = !liveKitCallManager.isMicrophoneEnabled.value
                val changed = liveKitCallManager.setMicrophoneEnabled(enabled)
                _state.update { it.copy(
                    isMuted = !liveKitCallManager.isMicrophoneEnabled.value,
                    mediaNotice = if (changed) null else "Could not change microphone. Check microphone permission and try again.",
                ) }
            }
        }
    }

    fun toggleSpeaker() {
        val changed = liveKitCallManager.setSpeakerOn(!liveKitCallManager.isSpeakerOn.value)
        _state.update { it.copy(
            isSpeakerOn = liveKitCallManager.isSpeakerOn.value,
            mediaNotice = if (changed) null else "That audio output is unavailable. Check your connected headset or speaker.",
        ) }
    }

    fun toggleVideo() {
        viewModelScope.launch {
            mediaControlMutex.withLock {
                val enabled = !liveKitCallManager.isCameraEnabled.value
                val changed = liveKitCallManager.setCameraEnabled(enabled)
                _state.update { it.copy(
                    isVideoEnabled = liveKitCallManager.isCameraEnabled.value,
                    mediaNotice = if (changed) null else "Could not change camera. Check camera permission and try again.",
                ) }
            }
        }
    }

    fun switchCamera() {
        liveKitCallManager.switchCamera()
    }

    /**
     * Upgrades an audio call to video without dropping the call. The camera track
     * is published into the existing room, and the surface switches from the
     * portrait to the video layout. Safe to call twice.
     */
    fun switchToVideo() {
        if (_state.value.isVideoCall && _state.value.isVideoEnabled) return
        _state.update { it.copy(isVideoCall = true) }
        viewModelScope.launch {
            mediaControlMutex.withLock {
                val changed = liveKitCallManager.setCameraEnabled(true)
                _state.update {
                    it.copy(
                        isVideoEnabled = liveKitCallManager.isCameraEnabled.value,
                        isVideoCall = true,
                        mediaNotice = if (changed) null else "Could not start the camera. Check camera permission and try again.",
                    )
                }
            }
        }
    }

    /**
     * Downgrades a video call to audio: the camera track is unpublished but the
     * call, the room and the audio continue untouched.
     */
    fun switchToAudio() {
        viewModelScope.launch {
            mediaControlMutex.withLock {
                val changed = liveKitCallManager.setCameraEnabled(false)
                _state.update {
                    it.copy(
                        isVideoCall = false,
                        isVideoEnabled = liveKitCallManager.isCameraEnabled.value,
                        mediaNotice = if (changed) null else "Could not stop the camera.",
                    )
                }
            }
        }
    }

    /**
     * Starts or stops sharing this device's screen. [params] carries the
     * `MediaProjection` consent result and the foreground notification; it is
     * required when starting and ignored when stopping.
     */
    fun setScreenSharing(enabled: Boolean, params: ScreenCaptureParams? = null) {
        viewModelScope.launch {
            mediaControlMutex.withLock {
                val ok = liveKitCallManager.setScreenShareEnabled(enabled, params)
                _state.update {
                    it.copy(
                        isScreenSharing = liveKitCallManager.isScreenSharing.value,
                        mediaNotice = if (ok) null else "Screen sharing could not start on this device.",
                    )
                }
            }
        }
    }

    /**
     * Routes call audio to a specific output (Bluetooth, wired headset, speaker,
     * earpiece). Driven by the in-call audio-device picker.
     */
    fun dismissAudioRoutePrompt() {
        _state.update { it.copy(askAudioRoute = false) }
    }

    fun selectAudioDevice(id: String) {
        dismissAudioRoutePrompt()
        val changed = liveKitCallManager.selectAudioDevice(id)
        _state.update {
            it.copy(
                isSpeakerOn = liveKitCallManager.isSpeakerOn.value,
                currentAudioDevice = liveKitCallManager.currentAudioDevice.value,
                mediaNotice = if (changed) null else "That audio output is unavailable.",
            )
        }
    }

    // ---- Video renderers ---------------------------------------------------

    /** Binds the local camera preview to [renderer]. */
    fun attachLocalVideo(renderer: SurfaceViewRenderer) {
        liveKitCallManager.attachLocalVideo(renderer)
    }

    /** Binds the remote participant's camera to [renderer]. */
    fun attachRemoteVideo(renderer: SurfaceViewRenderer, identity: String) {
        liveKitCallManager.attachRemoteVideo(renderer, identity)
    }

    /** Binds a remote participant's screen-share track to [renderer]. */
    fun attachRemoteScreenShare(renderer: SurfaceViewRenderer) {
        liveKitCallManager.attachRemoteScreenShare(renderer)
    }

    // ---- Group call controls ----------------------------------------------

    /** Raises or lowers the local participant's hand. */
    fun setHandRaised(raised: Boolean) = liveKitCallManager.setHandRaised(raised)

    /** Sends a transient emoji reaction to everyone in the call. */
    fun sendReaction(emoji: String) = liveKitCallManager.sendReaction(emoji)

    /**
     * Pins a participant to the large tile, or unpins them if they are already
     * pinned. Purely local: pinning changes what *this* device looks at, so it
     * is never broadcast to the room.
     */
    fun togglePin(identity: String) {
        _state.update { current ->
            current.copy(pinnedPeerId = if (current.pinnedPeerId == identity) null else identity)
        }
    }

    /** Host action: ask everyone to mute. */
    fun requestMuteAll() = liveKitCallManager.requestMuteAll()

    /** Host action: ask one participant to mute. */
    fun requestMuteParticipant(identity: String) =
        liveKitCallManager.requestMuteParticipant(identity)

    /** Host action: ask one participant to leave. */
    fun removeParticipant(identity: String) = liveKitCallManager.removeParticipant(identity)

    /** Host action: lock or unlock the room for new joiners. */
    fun setRoomLocked(locked: Boolean) = liveKitCallManager.setRoomLocked(locked)

    /**
     * Invites a friend into the live call. The server re-checks that this device
     * is a participant, the call is still live and the invitee is in the same
     * chat, so the client only has to surface the outcome.
     */
    fun addParticipant(userId: String) {
        val callId = activeCallId ?: _state.value.callId
        if (callId.isNullOrBlank()) {
            _state.update { it.copy(addParticipantError = "This call is no longer active.") }
            return
        }
        if (_state.value.isAddingParticipant) return
        // Mirror of the server's rules. Chat membership and blocks are only
        // knowable server-side, so those two are passed optimistically; the RPC
        // remains the authority and reports them as failures.
        val current = _state.value
        val block = CallParticipantPolicy.check(
            callLive = current.phase == CallPhase.CONNECTED,
            callerIsParticipant = true,
            inviteeInCall = current.peers.any { it.identity == userId },
            inviteeInChat = true,
            blocked = false,
        )
        if (block != null) {
            val message = when (block) {
                AddParticipantBlock.CALL_NOT_LIVE -> "This call is no longer active."
                AddParticipantBlock.ALREADY_IN_CALL -> "That person is already in this call."
                AddParticipantBlock.NOT_A_PARTICIPANT -> "You're not part of this call anymore."
                AddParticipantBlock.NOT_IN_CHAT -> "That person isn't in this chat."
                AddParticipantBlock.BLOCKED -> "You can't add this person to the call."
            }
            _state.update { it.copy(addParticipantError = message) }
            return
        }
        _state.update { it.copy(isAddingParticipant = true, addParticipantError = null) }
        viewModelScope.launch {
            try {
                when (val result = callRepository.addParticipant(callId, userId)) {
                    is AppResult.Success ->
                        _state.update {
                            it.copy(
                                isAddingParticipant = false,
                                mediaNotice = "Participant added to the call.",
                                participantAddCount = it.participantAddCount + 1,
                            )
                        }
                    is AppResult.Failure ->
                        _state.update {
                            it.copy(
                                isAddingParticipant = false,
                                addParticipantError = result.error.toUserMessage(),
                            )
                        }
                    AppResult.Loading -> Unit
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update {
                    it.copy(
                        isAddingParticipant = false,
                        addParticipantError = "Couldn't add that participant. Check your connection and retry.",
                    )
                }
            } finally {
                _state.update { current ->
                    if (current.isAddingParticipant) current.copy(isAddingParticipant = false) else current
                }
            }
        }
    }

    /** Dismisses the add-participant error banner. */
    fun clearAddParticipantError() = _state.update { it.copy(addParticipantError = null) }

    /** Sets one remote participant's playback volume on this device. */
    fun setRemoteAudioVolume(identity: String, volume: Float) =
        liveKitCallManager.setRemoteAudioVolume(identity, volume)

    /** The locally chosen volume for [identity]. */
    fun remoteAudioVolume(identity: String): Float =
        liveKitCallManager.remoteAudioVolume(identity)

    /** Dismisses the host moderation banner. */
    fun clearModerationNotice() = liveKitCallManager.clearModerationNotice()

    /** Emoji reactions arriving from other participants. */
    val reactions = liveKitCallManager.reactions

    /** Detaches [renderer] from whatever track is currently feeding it. */
    fun detachRenderer(renderer: SurfaceViewRenderer) {
        liveKitCallManager.detachRenderer(renderer)
    }

    /**
     * Initialises [renderer] against the room's EGL context. LiveKit requires this
     * before a renderer can accept frames \u2014 without it the video surface stays
     * black. Safe to call repeatedly; the SDK ignores a second init.
     */
    fun initVideoRenderer(renderer: SurfaceViewRenderer) {
        runCatching { liveKitCallManager.room?.initVideoRenderer(renderer) }
    }

    fun dismissEnded() {
        _state.update {
            it.copy(
                phase = CallPhase.IDLE,
                activeCall = null,
                callId = null,
                elapsedSeconds = 0L,
                hasConnected = false,
                callLaunched = false,
                error = null,
                pendingHistoryStatus = null,
                pendingHistoryDurationMs = null,
                isSavingHistory = false,
            )
        }
    }

    /** Retries the terminal history write without reconnecting or recreating the call. */
    fun retryCallHistorySave() {
        val current = _state.value
        val callId = current.callId ?: return
        val status = current.pendingHistoryStatus ?: return
        val durationMs = current.pendingHistoryDurationMs ?: return
        if (current.isSavingHistory) return
        _state.update { it.copy(isSavingHistory = true, error = null) }
        viewModelScope.launch {
            try {
                // endCall is an update keyed by the stable call id; retrying after
                // a timeout cannot create a second call-history row.
                callRepository.endCall(callId, status, durationMs)
                _state.update {
                    it.copy(
                        error = null,
                        pendingHistoryStatus = null,
                        pendingHistoryDurationMs = null,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _state.update {
                    it.copy(error = failure.message ?: "Call ended, but its history could not be saved.")
                }
            } finally {
                _state.update { it.copy(isSavingHistory = false) }
            }
        }
    }

    // ---- Internals ---------------------------------------------------------

    private fun onCallEnded(info: CallEndedInfo) {
        if (activeCallId == null || info.initiatedLocally) return
        // `endCall()` / `rejectCall()` already finalised the call synchronously, so
        // this only has work to do when the room died on its own (peer hung up,
        // network dropped, SFU failure).
        val status = when {
            info.error != null -> CallStatus.FAILED
            // A call that actually connected (the peer joined the room) is ENDED
            // even if it lasted under a second; only a call that never connected
            // is MISSED. Using elapsedSeconds here misread short calls.
            _state.value.hasConnected -> CallStatus.ENDED
            else -> CallStatus.MISSED
        }
        finalizeCall(status, error = info.error)
    }

    /** Publishes a signalling message for the in-flight call. Best effort. */
    private fun broadcastSignal(kind: CallSignalKind) {
        val callId = activeCallId ?: return
        val session = authRepository.sessionFlow.value ?: return
        val peerId = _state.value.peerId ?: return
        callSignalingCoordinator.send(
            CallSignal(
                callId = callId,
                conversationId = _state.value.conversationId.orEmpty(),
                fromUserId = session.userId,
                toUserId = peerId,
                kind = kind,
                payload = null,
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    /**
     * Cancels an outgoing call that has not been answered yet. The hang-up is
     * published on the per-call topic (for any client that already joined) *and*
     * on the callee's personal inbox, because a still-ringing callee has not
     * joined the per-call topic and would otherwise keep ringing. The call is
     * recorded as MISSED, matching what the user actually experienced.
     */
    private fun cancelOutgoingRing(error: String?) {
        val session = authRepository.sessionFlow.value
        val peerId = _state.value.peerId
        val callId = activeCallId
        if (session != null && peerId != null && callId != null) {
            callSignalingCoordinator.ring(
                toUserId = peerId,
                signal = CallSignal(
                    callId = callId,
                    conversationId = _state.value.conversationId.orEmpty(),
                    fromUserId = session.userId,
                    toUserId = peerId,
                    kind = CallSignalKind.HANGUP,
                    payload = null,
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }
        broadcastSignal(CallSignalKind.HANGUP)
        liveKitCallManager.disconnect()
        finalizeCall(CallStatus.MISSED, error = error)
    }

    /**
     * Arms the "no answer" timer for an outgoing call. Fires once after
     * [RING_TIMEOUT_MS]; if the call is still ringing by then it is cancelled.
     */
    private fun startRingTimeout() {
        cancelRingTimeout()
        ringTimeoutJob = viewModelScope.launch {
            delay(RING_TIMEOUT_MS)
            if (_state.value.phase == CallPhase.OUTGOING_RINGING) {
                // Null the handle first so finalizeCall()'s cancel is a no-op and
                // cannot cancel this coroutine out from under itself.
                ringTimeoutJob = null
                cancelOutgoingRing(error = "No answer")
            }
        }
    }

    private fun cancelRingTimeout() {
        ringTimeoutJob?.cancel()
        ringTimeoutJob = null
    }

    /**
     * Arms the timer that stops an incoming call ringing forever when the caller
     * never withdraws the invite (e.g. their process died). Fires once after
     * [RING_TIMEOUT_MS].
     */
    private fun startIncomingTimeout() {
        cancelIncomingTimeout()
        incomingTimeoutJob = viewModelScope.launch {
            delay(RING_TIMEOUT_MS)
            if (_state.value.phase == CallPhase.INCOMING_RINGING) {
                incomingTimeoutJob = null
                finalizeCall(CallStatus.MISSED)
            }
        }
    }

    private fun cancelIncomingTimeout() {
        incomingTimeoutJob?.cancel()
        incomingTimeoutJob = null
    }

    /** A joined SFU room without the peer is not an answered call. */
    private fun startConnectionTimeout() {
        cancelConnectionTimeout()
        val callId = activeCallId ?: return
        connectionTimeoutJob = viewModelScope.launch {
            delay(CONNECTION_TIMEOUT_MS)
            if (activeCallId == callId && _state.value.phase == CallPhase.CONNECTING) {
                connectionTimeoutJob = null
                broadcastSignal(CallSignalKind.HANGUP)
                liveKitCallManager.disconnect()
                finalizeCall(CallStatus.FAILED, "The other person could not connect. Please try again.")
            }
        }
    }

    private fun cancelConnectionTimeout() {
        connectionTimeoutJob?.cancel()
        connectionTimeoutJob = null
    }

    /** Persists the final status + duration and resets the UI to the ended state. */
    private fun finalizeCall(status: CallStatus, error: String? = null) {
        setupJob?.cancel()
        setupJob = null
        cancelRingTimeout()
        cancelIncomingTimeout()
        cancelConnectionTimeout()
        // Single choke point for every terminal path (reject, cancel, hang-up,
        // busy, timeout, failure): the ring can never outlive its call.
        callSoundPlayer.stop()
        val callId = activeCallId
        activeCallId = null
        if (callId != null) callSignalingCoordinator.leaveCall(callId)

        val durationMs = _state.value.elapsedSeconds * 1000L
        // A call that never connected (the peer never joined the room) is not a
        // completed call. Recording it as ENDED produced the misleading
        // "Voice call · 0m 0s" bubble; classifying it as MISSED is what the user
        // actually experienced. The durable [CallUiState.hasConnected] latch is the
        // signal — a connected call that dropped quickly is still ENDED.
        val effectiveStatus =
            if (status == CallStatus.ENDED && !_state.value.hasConnected) CallStatus.MISSED else status

        // Flip the UI to "ended" synchronously so the call surface closes without
        // waiting on the network write; persistence happens in the background.
        _state.update {
            it.copy(
                phase = CallPhase.ENDED,
                activeCall = null,
                callLaunched = false,
                callingReady = false,
                peers = emptyList(),
                error = error,
                isSavingHistory = callId != null,
                pendingHistoryStatus = effectiveStatus.takeIf { callId != null },
                pendingHistoryDurationMs = durationMs.takeIf { callId != null },
            )
        }

        if (callId == null) return
        viewModelScope.launch {
            try {
                callRepository.endCall(callId, effectiveStatus, durationMs)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                // Keep the call surface available until the failed write is acknowledged.
                _state.update {
                    it.copy(error = t.message ?: "Call ended, but its history could not be saved.")
                }
            } finally {
                _state.update { it.copy(isSavingHistory = false) }
            }
        }
    }

    override fun onCleared() {
        // The ViewModel scope is cancelled for us, but the ringtone lives in a
        // singleton and would otherwise keep playing after the screen is gone.
        callSoundPlayer.stop()
        super.onCleared()
    }

    private companion object {
        /**
         * How long an outgoing call rings before it is treated as unanswered, and
         * how long an incoming invite may ring before it is auto-dismissed. 45s
         * matches the platform dialer's default and is long enough for a callee
         * to reach their phone.
         */
        const val RING_TIMEOUT_MS = 45_000L
        const val CONNECTION_TIMEOUT_MS = 45_000L
    }
}
