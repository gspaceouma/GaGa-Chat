package app.gagachat.feature.calls.presentation

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Headset
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gagachat.core.ui.component.GagaAvatar
import app.gagachat.core.ui.component.GagaEmptyState
import app.gagachat.core.ui.component.GagaErrorState
import app.gagachat.core.ui.component.GagaLoading
import app.gagachat.core.ui.component.GagaPrimaryButton
import app.gagachat.core.ui.theme.ErrorRed
import app.gagachat.core.ui.theme.GagaDimens
import app.gagachat.core.ui.theme.GagaGreen
import app.gagachat.core.ui.theme.GagaGreenLight
import app.gagachat.core.ui.theme.WarningAmber
import app.gagachat.core.model.Friend
import app.gagachat.feature.calls.call.AudioDeviceInfo
import app.gagachat.feature.calls.call.AudioDeviceKind
import app.gagachat.feature.calls.call.CallConnection
import app.gagachat.feature.calls.call.CallDiagnostics
import app.gagachat.feature.calls.call.CallPeer
import app.gagachat.feature.calls.call.CallReaction
import app.gagachat.feature.calls.call.ScreenShareController
import app.gagachat.feature.calls.call.CallPipController
import io.livekit.android.renderer.SurfaceViewRenderer
import io.livekit.android.room.participant.ConnectionQuality
import kotlinx.coroutines.launch
import livekit.org.webrtc.RendererCommon
import java.util.Locale

/**
 * Full-screen call surface.
 *
 * Before the LiveKit migration this route only *launched* a prebuilt call UI
 * supplied by the old SDK, which then drew the entire call experience itself.
 * LiveKit is a media SDK with no UI of its own, so this file now owns the whole
 * in-call experience: the remote video surface, the local camera preview, the
 * peer identity, the live duration and the mute / speaker / camera / hang-up
 * controls.
 *
 * Two entry points share the same machinery:
 *  * [ActiveCallRoute] \u2014 an **outgoing** call started from a chat, a profile or
 *    the call history.
 *  * [IncomingCallRoute] \u2014 an **incoming** call, reached from the full-screen call
 *    notification (FCM) or from a live Supabase Realtime invite.
 *
 * Both request the runtime permissions the SDK needs before publishing media:
 * `CAMERA` for a video call and `RECORD_AUDIO` for any call. Without them the
 * room joins with a black tile and a muted mic \u2014 the classic "calling is
 * broken" symptom \u2014 so the media hand-off is gated on the grant.
 */
@Composable
fun ActiveCallRoute(
    onCallFinished: () -> Unit,
    conversationId: String? = null,
    isVideo: Boolean = false,
    /** Opens the 1:1/group chat without ending the call (call keeps running). */
    onOpenChat: ((String) -> Unit)? = null,
    viewModel: CallViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Bumping this re-runs the launcher so "Retry" genuinely re-attempts the call
    // (e.g. after the contact registers with calling, or the network recovers).
    var attempt by remember { mutableIntStateOf(0) }

    val requiredPermissions = remember(isVideo) { callPermissions(isVideo) }

    // Reset per attempt so a Retry re-evaluates (and can re-prompt).
    var permissionsResolved by remember(conversationId, attempt) { mutableStateOf(false) }
    var permissionDenied by remember(conversationId, attempt) { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        permissionsResolved = true
        permissionDenied = result.values.any { granted -> !granted }
    }

    // Ask for anything still missing the moment the route is composed.
    LaunchedEffect(conversationId, attempt) {
        if (conversationId == null) return@LaunchedEffect
        val missing = missingPermissions(context, requiredPermissions)
        if (missing.isEmpty()) {
            permissionsResolved = true
            permissionDenied = false
        } else {
            permissionLauncher.launch(missing)
        }
    }

    // Only place the call once the permissions are resolved and granted.
    LaunchedEffect(conversationId, attempt, permissionsResolved, permissionDenied) {
        if (conversationId != null && permissionsResolved && !permissionDenied) {
            viewModel.startCallForConversation(conversationId, isVideo)
        }
    }

    // Once the call has ended cleanly we step off the back stack so the user
    // lands straight back where they started.
    LaunchedEffect(state.phase, state.error, state.isSavingHistory) {
        if (state.phase == CallPhase.ENDED && state.error == null && !state.isSavingHistory) {
            onCallFinished()
        }
    }

    BackHandler(enabled = state.phase != CallPhase.IDLE && state.phase != CallPhase.ENDED) {
        viewModel.endCall()
    }

    val error = state.error
    when {
        permissionDenied -> GagaErrorState(
            title = "Permission needed",
            description = if (isVideo) {
                "Allow camera and microphone access to make video calls. " +
                    "Open Settings \u2192 Apps \u2192 GaGa Chat \u2192 Permissions to enable them."
            } else {
                "Allow microphone access to make calls. " +
                    "Open Settings \u2192 Apps \u2192 GaGa Chat \u2192 Permissions to enable it."
            },
            onRetry = {
                viewModel.dismissEnded()
                attempt++
            },
        )

        state.phase == CallPhase.ENDED && state.isSavingHistory ->
            GagaLoading(message = "Saving call history…")

        state.phase == CallPhase.ENDED && error != null -> GagaErrorState(
            title = "Call history issue",
            description = error,
            onRetry = {
                if (state.pendingHistoryStatus != null) viewModel.retryCallHistorySave()
                else {
                    viewModel.dismissEnded()
                    onCallFinished()
                }
            },
        )

        error != null -> GagaErrorState(
            title = "Call unavailable",
            description = error,
            onRetry = {
                viewModel.dismissEnded()
                onCallFinished()
            },
        )

        conversationId == null -> GagaEmptyState(
            icon = Icons.Filled.Call,
            title = "No active call",
            description = "Start a call from a chat, a profile or the call history.",
            action = {
                GagaPrimaryButton(
                    text = "Close",
                    onClick = onCallFinished,
                    modifier = Modifier.padding(horizontal = GagaDimens.space32),
                )
            },
        )

        else -> CallSurface(
            state = state,
            viewModel = viewModel,
            onOpenChat = onOpenChat,
        )
    }
}

/**
 * Incoming-call surface. Nothing is joined until the user actually accepts, so a
 * declined call never costs media time and never leaves a dangling room.
 */
@Composable
fun IncomingCallRoute(
    onCallFinished: () -> Unit,
    conversationId: String? = null,
    callId: String? = null,
    isVideo: Boolean = false,
    action: String? = null,
    viewModel: CallViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var permissionDenied by remember { mutableStateOf(false) }
    var actionHandled by rememberSaveable { mutableStateOf(false) }

    val requiredPermissions = remember(isVideo) { callPermissions(isVideo) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        if (result.values.all { granted -> granted }) {
            viewModel.acceptCall()
        } else {
            permissionDenied = true
        }
    }

    LaunchedEffect(conversationId, callId) {
        if (conversationId != null) viewModel.prepareIncomingCall(conversationId, callId, isVideo)
    }

    // Notification Accept/Decline actions arrive as an `action` query parameter.
    // They are honoured once the call has finished ringing in, so the user can
    // answer or reject straight from the notification without opening the app
    // first. Accept still respects the runtime permission flow.
    LaunchedEffect(state.phase, action) {
        if (actionHandled || state.phase != CallPhase.INCOMING_RINGING) return@LaunchedEffect
        when (action) {
            app.gagachat.feature.calls.navigation.CallRoutes.ACTION_DECLINE -> {
                actionHandled = true
                viewModel.rejectCall()
            }
            app.gagachat.feature.calls.navigation.CallRoutes.ACTION_ACCEPT -> {
                actionHandled = true
                val missing = missingPermissions(context, requiredPermissions)
                if (missing.isEmpty()) viewModel.acceptCall() else permissionLauncher.launch(missing)
            }
        }
    }

    // Declining, the caller hanging up and the ring timing out all land here.
    LaunchedEffect(state.phase, state.error, state.isSavingHistory) {
        if (state.phase == CallPhase.ENDED && state.error == null && !state.isSavingHistory) {
            onCallFinished()
        }
    }

    BackHandler(enabled = state.phase != CallPhase.ENDED) {
        viewModel.rejectCall()
    }

    when {
        conversationId == null -> GagaEmptyState(
            icon = Icons.Filled.Call,
            title = "No active call",
            description = "This call is no longer available.",
            action = {
                GagaPrimaryButton(
                    text = "Close",
                    onClick = onCallFinished,
                    modifier = Modifier.padding(horizontal = GagaDimens.space32),
                )
            },
        )

        permissionDenied -> GagaErrorState(
            title = "Permission needed",
            description = if (isVideo) {
                "Allow camera and microphone access to answer video calls. " +
                    "Open Settings \u2192 Apps \u2192 GaGa Chat \u2192 Permissions to enable them."
            } else {
                "Allow microphone access to answer calls. " +
                    "Open Settings \u2192 Apps \u2192 GaGa Chat \u2192 Permissions to enable it."
            },
            onRetry = { permissionDenied = false },
        )

        state.phase == CallPhase.ENDED && state.isSavingHistory ->
            GagaLoading(message = "Saving call history…")

        state.phase == CallPhase.ENDED && state.error != null -> GagaErrorState(
            title = "Call history issue",
            description = state.error ?: "Call ended, but its history could not be saved.",
            onRetry = {
                if (state.pendingHistoryStatus != null) viewModel.retryCallHistorySave()
                else onCallFinished()
            },
        )

        state.phase == CallPhase.INCOMING_RINGING -> IncomingCallSurface(
            state = state,
            onAccept = {
                val missing = missingPermissions(context, requiredPermissions)
                if (missing.isEmpty()) viewModel.acceptCall()
                else permissionLauncher.launch(missing)
            },
            onDecline = viewModel::rejectCall,
        )

        state.phase == CallPhase.IDLE -> GagaLoading(message = "Connecting\u2026")

        else -> CallSurface(state = state, viewModel = viewModel)
    }
}

// ---- The call surface ------------------------------------------------------

/** Near-black canvas so the video and the controls always read clearly. */
private val CallBackground = Color(0xFF111111)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CallSurface(
    state: CallUiState,
    viewModel: CallViewModel,
    onOpenChat: ((String) -> Unit)? = null,
) {
    val peer = state.primaryPeer
    val remoteVideoVisible = state.isVideoCall && peer?.isCameraEnabled == true && peer.videoTrackReady
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    val inPip by CallPipController.inPip.collectAsStateWithLifecycle()

    // Register the live call with the host Activity so it can auto-minimise on the
    // Home gesture, and keep the PiP params (aspect ratio + auto-enter) current as
    // the call switches between audio and video.
    DisposableEffect(activity, state.isVideoCall) {
        CallPipController.callActive = true
        CallPipController.isVideo = state.isVideoCall
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activity?.let { act -> runCatching { act.setPictureInPictureParams(CallPipController.buildParams()) } }
        }
        onDispose { CallPipController.callActive = false }
    }

    var showAudioSheet by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var showAddParticipant by remember { mutableStateOf(false) }
    val callFriends by viewModel.friends.collectAsStateWithLifecycle()

    // The RPC is the authority, so the picker stays open while the request is in
    // flight and only closes once the server confirms the invite.
    LaunchedEffect(state.askAudioRoute) {
        if (state.askAudioRoute) {
            showAudioSheet = true
            viewModel.dismissAudioRoutePrompt()
        }
    }

    LaunchedEffect(state.participantAddCount) {
        if (state.participantAddCount > 0) showAddParticipant = false
    }
    val toggleScreenShare = rememberScreenShareLauncher(viewModel, state)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CallBackground),
    ) {
        when {
            // A remote screen share takes over the whole surface: it is the
            // thing everyone is looking at.
            state.screenSharingPeer != null -> RemoteScreenShareSurface(viewModel)

            // Three or more people: a grid instead of one big portrait.
            state.isGroupCall -> GroupCallGrid(state = state, viewModel = viewModel)

            else -> {
                if (state.isVideoCall) {
                    RemoteVideoSurface(
                        state = state,
                        viewModel = viewModel,
                        peer = peer,
                        visible = remoteVideoVisible,
                    )
                }

                if (!remoteVideoVisible) {
                    PeerPortrait(state = state, peer = peer)
                }

                if (state.isVideoCall && state.isVideoEnabled) {
                    LocalVideoPreview(state = state, viewModel = viewModel)
                }
            }
        }

        // Inside the PiP window there is no room for chrome: the media is the UI.
        if (!inPip) {
            CallHeader(state = state, modifier = Modifier.align(Alignment.TopCenter))
            ReconnectBanner(
                visible = state.isReconnecting,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 148.dp, start = GagaDimens.space16, end = GagaDimens.space16),
            )
            CallQuickActions(
                onAudioRoute = { showAudioSheet = true },
                onDiagnostics = { showDiagnostics = true },
                onOpenChat = onOpenChat?.let { open ->
                    state.conversationId?.let { id -> { open(id) } }
                },
                onAudioOnly = if (state.isVideoCall) ({ viewModel.switchToAudio() }) else null,
                // Only a live call can grow, and a locked room is closed by
                // definition — offering the action there would always fail.
                onAddParticipant = if (state.phase == CallPhase.CONNECTED && !state.isRoomLocked) {
                    { showAddParticipant = true }
                } else {
                    null
                },
                onMinimise = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        activity?.let { act ->
                            runCatching { act.enterPictureInPictureMode(CallPipController.buildParams()) }
                        }
                    }
                },
                modifier = Modifier.align(Alignment.TopEnd),
            )
            CallControls(
                state = state,
                viewModel = viewModel,
                onToggleScreenShare = toggleScreenShare,
                onOpenChat = onOpenChat?.let { open ->
                    state.conversationId?.let { id -> { open(id) } }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            ReactionOverlay(
                viewModel = viewModel,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = GagaDimens.space16),
            )
            state.moderationNotice?.let { notice ->
                ModerationBanner(
                    notice = notice,
                    onDismiss = viewModel::clearModerationNotice,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 104.dp, start = GagaDimens.space16, end = GagaDimens.space16),
                )
            }
        }
    }

    if (showAudioSheet) {
        AudioDeviceSheet(
            devices = state.audioDevices,
            current = state.currentAudioDevice,
            onSelect = { id ->
                viewModel.selectAudioDevice(id)
                showAudioSheet = false
            },
            onDismiss = { showAudioSheet = false },
        )
    }

    if (showDiagnostics) {
        DiagnosticsSheet(
            diagnostics = state.diagnostics,
            onDismiss = { showDiagnostics = false },
        )
    }

    if (showAddParticipant) {
        AddParticipantDialog(
            friends = callFriends,
            existingPeerIds = state.peers.map { it.identity }.toSet(),
            isSaving = state.isAddingParticipant,
            error = state.addParticipantError,
            onInvite = { userId -> viewModel.addParticipant(userId) },
            onDismiss = {
                viewModel.clearAddParticipantError()
                showAddParticipant = false
            },
        )
    }
}

/**
 * Friend picker for growing a live call. Friends already in the room are
 * filtered out so the list never offers a no-op invite.
 */
@Composable
private fun AddParticipantDialog(
    friends: List<Friend>,
    existingPeerIds: Set<String>,
    isSaving: Boolean,
    error: String?,
    onInvite: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val candidates = remember(friends, existingPeerIds) {
        friends.filter { it.user.id !in existingPeerIds }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to call") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(GagaDimens.space8)) {
                error?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                when {
                    isSaving -> Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(GagaDimens.space16),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }

                    candidates.isEmpty() -> Text(
                        text = "All of your friends are already in this call.",
                        style = MaterialTheme.typography.bodyMedium,
                    )

                    else -> LazyColumn(modifier = Modifier.height(280.dp)) {
                        candidates.forEach { friend ->
                          item(key = friend.user.id) {
                            ListItem(
                                headlineContent = { Text(friend.user.displayLabel) },
                                leadingContent = {
                                    GagaAvatar(
                                        imageUrl = friend.user.avatar,
                                        name = friend.user.displayLabel,
                                        size = 40.dp,
                                    )
                                },
                                modifier = Modifier.clickable(enabled = !isSaving) {
                                    onInvite(friend.user.id)
                                },
                            )
                          }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

/**
 * Small vertical stack of secondary call actions pinned to the top-right:
 * audio-route picker, live diagnostics and "minimise" (Picture-in-Picture).
 * Kept out of the primary control row so the essential controls stay uncluttered.
 */
@Composable
private fun CallQuickActions(
    onAudioRoute: () -> Unit,
    onDiagnostics: () -> Unit,
    onOpenChat: (() -> Unit)?,
    onAudioOnly: (() -> Unit)?,
    onAddParticipant: (() -> Unit)?,
    onMinimise: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(top = 52.dp, end = GagaDimens.space8),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GagaDimens.space8),
    ) {
        QuickActionButton(icon = Icons.Outlined.Headset, label = "Audio", onClick = onAudioRoute)
        // Drops the camera track but keeps the call: useful on a weak network or
        // when the user only wanted to show something briefly.
        if (onAudioOnly != null) {
            QuickActionButton(icon = Icons.Filled.PhoneInTalk, label = "Audio only", onClick = onAudioOnly)
        }
        // Sending a link or address mid-call is a normal thing to need; opening
        // the chat keeps the call running in the background.
        if (onOpenChat != null) {
            QuickActionButton(icon = Icons.Outlined.Chat, label = "Chat", onClick = onOpenChat)
        }
        // Growing a live call: only offered when the call can actually accept
        // someone, so the button never leads to a guaranteed failure.
        if (onAddParticipant != null) {
            QuickActionButton(icon = Icons.Filled.PersonAdd, label = "Add", onClick = onAddParticipant)
        }
        QuickActionButton(icon = Icons.Outlined.Info, label = "Stats", onClick = onDiagnostics)
        QuickActionButton(icon = Icons.Outlined.PictureInPictureAlt, label = "Minimise", onClick = onMinimise)
    }
}

/**
 * Honest "the network dropped, we are recovering" strip. LiveKit keeps the room
 * and re-publishes tracks, so the call is not over \u2014 ending it silently would be
 * the worst possible response.
 */
@Composable
private fun ReconnectBanner(visible: Boolean, modifier: Modifier = Modifier) {
    if (!visible) return
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = WarningAmber.copy(alpha = 0.92f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space8),
            horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.WifiOff,
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = "Reconnecting\u2026 audio may be interrupted",
                color = Color.Black,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun QuickActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(GagaDimens.iconSmall),
        )
    }
}

/**
 * Bottom sheet listing every audio output the SDK currently exposes, with the
 * active route ticked. The list is live: plugging in a headset mid-call makes it
 * appear here without leaving the call.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioDeviceSheet(
    devices: List<AudioDeviceInfo>,
    current: AudioDeviceInfo?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Text(
            text = "Audio output",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = GagaDimens.space20, end = GagaDimens.space20, bottom = GagaDimens.space8),
        )
        if (devices.isEmpty()) {
            Text(
                text = "No audio outputs available yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = GagaDimens.space20, vertical = GagaDimens.space12),
            )
        } else {
            devices.forEach { device ->
                val selected = device.id == current?.id
                ListItem(
                    headlineContent = { Text(device.label) },
                    supportingContent = { Text(deviceKindLabel(device.kind)) },
                    leadingContent = {
                        Icon(
                            imageVector = deviceKindIcon(device.kind),
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailingContent = {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(GagaDimens.iconSmall),
                            )
                        }
                    },
                    colors = ListItemDefaults.colors(
                        containerColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent,
                    ),
                    modifier = Modifier.clickable {
                        scope.launch { runCatching { sheetState.hide() } }.invokeOnCompletion { onSelect(device.id) }
                    },
                )
                HorizontalDivider()
            }
        }
        Spacer(Modifier.height(GagaDimens.space16))
        Spacer(Modifier.navigationBarsPadding())
    }
}

/**
 * Live, read-only view of the media session: the room, the negotiated features
 * (adaptive stream / dynacast), the peer count, reconnect count, link quality and
 * the active audio route. Everything shown is read straight off the LiveKit SDK.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiagnosticsSheet(
    diagnostics: CallDiagnostics,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Text(
            text = "Call diagnostics",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = GagaDimens.space20, end = GagaDimens.space20, bottom = GagaDimens.space8),
        )
        Column(modifier = Modifier.padding(horizontal = GagaDimens.space20)) {
            DiagnosticRow("Type", if (diagnostics.isVideo) "Video call" else "Voice call")
            DiagnosticRow("Quality", diagnostics.connectionQuality.name.lowercase().replaceFirstChar { it.uppercase() })
            DiagnosticRow("Participants", diagnostics.peerCount.toString())
            DiagnosticRow("Reconnects", diagnostics.reconnectCount.toString())
            DiagnosticRow("Adaptive stream", if (diagnostics.adaptiveStream) "On" else "Off")
            DiagnosticRow("Dynacast", if (diagnostics.dynacast) "On" else "Off")
            diagnostics.audioDeviceLabel?.let { DiagnosticRow("Audio output", it) }
            diagnostics.roomName?.let { DiagnosticRow("Room", it) }
        }
        Spacer(Modifier.height(GagaDimens.space16))
        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = GagaDimens.space8),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun deviceKindIcon(kind: AudioDeviceKind): ImageVector = when (kind) {
    AudioDeviceKind.SPEAKER -> Icons.AutoMirrored.Filled.VolumeUp
    AudioDeviceKind.EARPIECE -> Icons.Filled.PhoneInTalk
    AudioDeviceKind.BLUETOOTH -> Icons.Outlined.Bluetooth
    AudioDeviceKind.WIRED -> Icons.Outlined.Headset
    AudioDeviceKind.OTHER -> Icons.AutoMirrored.Filled.VolumeUp
}

private fun deviceKindLabel(kind: AudioDeviceKind): String = when (kind) {
    AudioDeviceKind.SPEAKER -> "Loudspeaker"
    AudioDeviceKind.EARPIECE -> "Phone earpiece"
    AudioDeviceKind.BLUETOOTH -> "Bluetooth"
    AudioDeviceKind.WIRED -> "Wired headset"
    AudioDeviceKind.OTHER -> "Audio device"
}

/**
 * The remote participant's camera, rendered full-bleed. The renderer is always
 * composed for a video call (even before the peer's track arrives) so it is
 * initialised against the room's EGL context exactly once; the avatar overlay
 * covers it until frames actually flow.
 */
/**
 * Wraps the system `MediaProjection` consent dialog. Approving it starts a
 * LiveKit screen-share publication; tapping again while sharing stops it.
 */
@Composable
private fun rememberScreenShareLauncher(
    viewModel: CallViewModel,
    state: CallUiState,
): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val params = ScreenShareController.buildParams(context, data) {
                viewModel.setScreenSharing(false)
            }
            viewModel.setScreenSharing(true, params)
        }
    }
    val sharing = state.isScreenSharing
    return remember(launcher, sharing) {
        {
            if (sharing) {
                viewModel.setScreenSharing(false)
            } else {
                val manager = context.getSystemService(MediaProjectionManager::class.java)
                val intent = manager?.createScreenCaptureIntent()
                if (intent != null) launcher.launch(intent)
            }
        }
    }
}

/** Full-bleed renderer for a remote participant's screen-share track. */
@Composable
private fun RemoteScreenShareSurface(viewModel: CallViewModel) {
    val renderer = remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    AndroidView(
        factory = { context ->
            SurfaceViewRenderer(context).apply {
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
                setEnableHardwareScaler(true)
                renderer.value = this
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    )
    LaunchedEffect(renderer.value) {
        val view = renderer.value ?: return@LaunchedEffect
        viewModel.initVideoRenderer(view)
        viewModel.attachRemoteScreenShare(view)
    }
    DisposableEffect(Unit) {
        onDispose {
            renderer.value?.let { view ->
                viewModel.detachRenderer(view)
                runCatching { view.release() }
            }
        }
    }
}

/** Adaptive participant grid for calls with three or more people. */
@Composable
private fun GroupCallGrid(state: CallUiState, viewModel: CallViewModel) {
    val peers = state.peers
    // A pinned participant is promoted to a full-width 16:9 tile at the top of
    // the grid and removed from the mosaic below, so "pin" behaves the way it
    // does in Meet/Teams instead of merely reordering the tiles.
    val pinned = state.pinnedPeer
    val rest = peers.filter { it.identity != pinned?.identity }
    val columns = when {
        rest.size <= 1 -> 1
        rest.size <= 4 -> 2
        else -> 3
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 140.dp, bottom = 148.dp, start = GagaDimens.space8, end = GagaDimens.space8),
        horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8),
        verticalArrangement = Arrangement.spacedBy(GagaDimens.space8),
    ) {
        if (pinned != null) {
            item(key = "pinned-${pinned.identity}", span = { GridItemSpan(maxLineSpan) }) {
                GroupCallTile(peer = pinned, viewModel = viewModel, pinned = true)
            }
        }
        items(rest, key = { it.identity }) { peer ->
            GroupCallTile(peer = peer, viewModel = viewModel)
        }
    }
}

/** One participant tile: live video when their camera is on, else an avatar. */
@Composable
private fun GroupCallTile(
    peer: CallPeer,
    viewModel: CallViewModel,
    pinned: Boolean = false,
) {
    val renderer = remember(peer.identity) { mutableStateOf<SurfaceViewRenderer?>(null) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(if (pinned) 16f / 9f else 0.80f)
            .clip(RoundedCornerShape(GagaDimens.space16))
            .background(Color(0xFF202020))
            // Tap a tile to pin it; tap the pinned tile to return to the mosaic.
            .clickable { viewModel.togglePin(peer.identity) },
    ) {
        if (peer.videoTrackReady) {
            AndroidView(
                factory = { context ->
                    SurfaceViewRenderer(context).apply {
                        setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                        setEnableHardwareScaler(true)
                        renderer.value = this
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            LaunchedEffect(renderer.value, peer.identity, peer.videoTrackReady) {
                val view = renderer.value ?: return@LaunchedEffect
                viewModel.initVideoRenderer(view)
                viewModel.detachRenderer(view)
                if (peer.videoTrackReady && peer.isCameraEnabled) {
                    viewModel.attachRemoteVideo(view, peer.identity)
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                GagaAvatar(imageUrl = null, name = peer.name, size = 56.dp)
            }
        }

        // Name plate + mute indicator.
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(GagaDimens.space8),
            horizontalArrangement = Arrangement.spacedBy(GagaDimens.space4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = peer.name,
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (!peer.isMicrophoneEnabled) {
                Icon(
                    imageVector = Icons.Filled.MicOff,
                    contentDescription = "Muted",
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        // Pinned badge, so it is obvious which tile is the promoted one.
        if (pinned) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(GagaDimens.space8)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(GagaDimens.space4),
            ) {
                Icon(
                    imageVector = Icons.Filled.PushPin,
                    contentDescription = "Pinned participant",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        // Raised-hand badge.
        if (peer.isHandRaised) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(GagaDimens.space8)
                    .clip(CircleShape)
                    .background(WarningAmber)
                    .padding(horizontal = GagaDimens.space8, vertical = GagaDimens.space4),
            ) {
                Text(
                    text = "\u270B",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.Black,
                )
            }
        }

        // Speaking ring.
        if (peer.isSpeaking) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(2.dp, GagaGreenLight, RoundedCornerShape(GagaDimens.space16)),
            )
        }
    }

    // Camera-off transitions remove the AndroidView before the participant
    // tile itself leaves composition. Keying on readiness releases that
    // renderer immediately instead of retaining a detached SurfaceView.
    DisposableEffect(peer.identity, peer.videoTrackReady) {
        onDispose {
            renderer.value?.let { view ->
                viewModel.detachRenderer(view)
                runCatching { view.release() }
                renderer.value = null
            }
        }
    }
}

@Composable
private fun RemoteVideoSurface(
    state: CallUiState,
    viewModel: CallViewModel,
    peer: CallPeer?,
    visible: Boolean,
) {
    val renderer = remember { mutableStateOf<SurfaceViewRenderer?>(null) }

    AndroidView(
        factory = { context ->
            SurfaceViewRenderer(context).apply {
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setEnableHardwareScaler(true)
                renderer.value = this
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .alpha(if (visible) 1f else 0f),
    )

    // Keyed on the renderer instance so the attach happens as soon as the view
    // exists, and again whenever the peer or their camera track changes.
    LaunchedEffect(renderer.value, state.callLaunched, peer?.identity, peer?.isCameraEnabled, peer?.videoTrackReady, visible) {
        val view = renderer.value ?: return@LaunchedEffect
        viewModel.initVideoRenderer(view)
        viewModel.detachRenderer(view)
        if (visible && peer?.isCameraEnabled == true && peer.videoTrackReady) {
            peer.identity.let { identity -> viewModel.attachRemoteVideo(view, identity) }
        }
    }

    DisposableEffect(Unit) {
        onDispose { renderer.value?.let { view -> viewModel.detachRenderer(view); runCatching { view.release() } } }
    }
}

/** Small mirrored self-view, pinned to the top-right corner. */
@Composable
private fun LocalVideoPreview(
    state: CallUiState,
    viewModel: CallViewModel,
) {
    val renderer = remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    // Mirroring is a preference, not a law: some people hate seeing themselves
    // flipped, and a rear-camera preview should never be mirrored at all.
    var mirrored by rememberSaveable(state.mirrorSelfView) { mutableStateOf(state.mirrorSelfView) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 132.dp, end = GagaDimens.space16),
        contentAlignment = Alignment.TopEnd,
    ) {
        Box {
            AndroidView(
                factory = { context ->
                    SurfaceViewRenderer(context).apply {
                        setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                        setMirror(mirrored)
                        setEnableHardwareScaler(true)
                        renderer.value = this
                    }
                },
                modifier = Modifier
                    .width(112.dp)
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(GagaDimens.space12))
                    .background(Color.Black),
            )
            // Tap the self-view to flip it. Small, out of the way, but reachable.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable { mirrored = !mirrored },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.SwapHoriz,
                    contentDescription = if (mirrored) "Turn off mirroring" else "Mirror self-view",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }

    LaunchedEffect(renderer.value, mirrored) {
        renderer.value?.setMirror(mirrored)
    }

    LaunchedEffect(renderer.value, state.callLaunched, state.isVideoEnabled) {
        val view = renderer.value ?: return@LaunchedEffect
        viewModel.initVideoRenderer(view)
        viewModel.detachRenderer(view)
        if (state.isVideoEnabled) viewModel.attachLocalVideo(view)
    }

    DisposableEffect(Unit) {
        onDispose { renderer.value?.let { view -> viewModel.detachRenderer(view); runCatching { view.release() } } }
    }
}

/** Avatar + name, shown for audio calls and whenever the peer's camera is off. */
@Composable
private fun PeerPortrait(state: CallUiState, peer: CallPeer?) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        GagaAvatar(
            imageUrl = state.peerAvatar,
            name = state.peerName,
            size = 140.dp,
        )
        Spacer(Modifier.height(GagaDimens.space20))
        Text(
            text = state.peerName ?: "GaGa User",
            color = Color.White,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (peer?.isSpeaking == true) {
            Spacer(Modifier.height(GagaDimens.space6))
            Text(
                text = "Speaking",
                color = GagaGreenLight,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun CallHeader(state: CallUiState, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth(0.88f)
            .padding(top = 56.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.075f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(24.dp))
            .padding(horizontal = GagaDimens.space20, vertical = GagaDimens.space16),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = state.peerName ?: "GaGa call",
            color = Color.White,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(GagaDimens.space6))
        Surface(
            color = Color.White.copy(alpha = 0.10f),
            contentColor = Color.White,
            shape = RoundedCornerShape(50),
        ) {
            Text(
                text = statusText(state),
                modifier = Modifier.padding(horizontal = GagaDimens.space12, vertical = GagaDimens.space6),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
            )
        }
        if (state.isEncrypted || state.isGroupCall) {
            Spacer(Modifier.height(GagaDimens.space4))
            Row(
                horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.isEncrypted) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = "End-to-end encrypted",
                        tint = GagaGreenLight,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "End-to-end encrypted",
                        color = GagaGreenLight,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (state.isGroupCall) {
                    Icon(
                        imageVector = Icons.Filled.People,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "${state.peers.size + 1} in call",
                        color = Color.White.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
        state.mediaNotice?.let { Text(it, color = WarningAmber, style = MaterialTheme.typography.bodySmall) }
        // Hidden when the user turns off "Network quality warnings"; a
        // "Connection lost" state is always shown because it is not a warning,
        // it is the truth about the call.
        if (state.showQualityWarnings || state.connectionQuality == ConnectionQuality.LOST) {
            ConnectionQualityPill(quality = state.connectionQuality)
        }
    }
}

/**
 * Always-on network indicator (\u00a71, \u00a711): a small dot plus an honest word.
 * UNKNOWN is deliberately silent rather than claiming a quality we cannot see.
 */
@Composable
private fun ConnectionQualityPill(quality: ConnectionQuality) {
    val label = when (quality) {
        ConnectionQuality.EXCELLENT -> "Excellent connection"
        ConnectionQuality.GOOD -> "Good connection"
        ConnectionQuality.POOR -> "Poor connection"
        ConnectionQuality.LOST -> "Connection lost"
        else -> null
    } ?: return
    val tint = when (quality) {
        ConnectionQuality.EXCELLENT, ConnectionQuality.GOOD -> GagaGreenLight
        else -> WarningAmber
    }
    Spacer(Modifier.height(GagaDimens.space6))
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.10f))
            .padding(horizontal = GagaDimens.space8, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(GagaDimens.space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (quality == ConnectionQuality.LOST) Icons.Filled.WifiOff else Icons.Filled.SignalCellularAlt,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = label,
            color = tint,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

@Composable
private fun CallControls(
    state: CallUiState,
    viewModel: CallViewModel,
    onToggleScreenShare: () -> Unit,
    onOpenChat: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var showReactions by remember { mutableStateOf(false) }
    var showParticipants by remember { mutableStateOf(false) }
    var confirmEnd by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()

    Column(modifier = modifier.fillMaxWidth()) {
        if (showReactions) {
            ReactionBar(
                onPick = { emoji ->
                    viewModel.sendReaction(emoji)
                    showReactions = false
                },
                onDismiss = { showReactions = false },
            )
        }

        if (state.isGroupCall) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space4),
                horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GroupPill(
                    icon = Icons.Filled.PanTool,
                    label = if (state.isHandRaised) "Lower hand" else "Raise hand",
                    active = state.isHandRaised,
                    onClick = { viewModel.setHandRaised(!state.isHandRaised) },
                )
                GroupPill(
                    icon = Icons.Filled.EmojiEmotions,
                    label = "React",
                    active = showReactions,
                    onClick = { showReactions = !showReactions },
                )
                GroupPill(
                    icon = Icons.Filled.People,
                    label = "${state.peers.size + 1}",
                    active = false,
                    onClick = { showParticipants = true },
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scroll)
                .navigationBarsPadding()
                .padding(bottom = 24.dp, start = GagaDimens.space12, end = GagaDimens.space12),
            horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CallControlButton(
                icon = if (state.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                label = if (state.isMuted) "Unmute" else "Mute",
                active = state.isMuted,
                onClick = viewModel::toggleMute,
            )
            CallControlButton(
                icon = if (state.isSpeakerOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                label = "Speaker",
                active = state.isSpeakerOn,
                onClick = viewModel::toggleSpeaker,
            )
            if (state.isVideoCall) {
                CallControlButton(
                    icon = if (state.isVideoEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                    label = "Camera",
                    active = !state.isVideoEnabled,
                    onClick = viewModel::toggleVideo,
                )
                CallControlButton(
                    icon = Icons.Outlined.Cameraswitch,
                    label = "Flip",
                    onClick = viewModel::switchCamera,
                )
            } else {
                // Audio \u2192 video without dropping the call (\u00a71 "audio/video switch").
                CallControlButton(
                    icon = Icons.Filled.Videocam,
                    label = "Video",
                    onClick = viewModel::switchToVideo,
                )
            }
            CallControlButton(
                icon = if (state.isScreenSharing) Icons.Filled.StopScreenShare else Icons.Filled.ScreenShare,
                label = if (state.isScreenSharing) "Stop" else "Share",
                active = state.isScreenSharing,
                onClick = onToggleScreenShare,
            )
            if (onOpenChat != null) {
                CallControlButton(
                    icon = Icons.Outlined.Chat,
                    label = "Chat",
                    onClick = onOpenChat,
                )
            }
            // Hang-up is the single destructive primary action, so it is a wide
            // labelled pill rather than one more equal-weight circle: it reads
            // instantly and is a bigger target for a stressed, one-handed tap.
            // Group calls ask first: leaving by accident drops you out of a
            // multi-person conversation that others are still in.
            CallEndPill(
                onClick = {
                    if (state.isGroupCall) confirmEnd = true else viewModel.endCall()
                },
            )
        }
    }

    if (showParticipants) {
        ParticipantSheet(
            state = state,
            viewModel = viewModel,
            onDismiss = { showParticipants = false },
        )
    }

    if (confirmEnd) {
        AlertDialog(
            onDismissRequest = { confirmEnd = false },
            title = { Text("Leave this call?") },
            text = {
                Text(
                    "You will leave the call with " +
                        "${state.peers.size + 1} people. The others can keep talking.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmEnd = false
                        viewModel.endCall()
                    },
                ) { Text("Leave call", color = ErrorRed, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmEnd = false }) { Text("Stay") }
            },
        )
    }
}

/** Small pill used for the group-call action strip above the main controls. */
@Composable
private fun GroupPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (active) GagaGreen.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.10f)
    val tint = if (active) GagaGreenLight else Color.White
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = GagaDimens.space12, vertical = GagaDimens.space8),
        horizontalArrangement = Arrangement.spacedBy(GagaDimens.space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(16.dp))
        Text(label, color = tint, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/** Emoji picker shown above the controls for quick reactions. */
@Composable
private fun ReactionBar(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val emojis = listOf("\uD83D\uDC4D", "\u2764\uFE0F", "\uD83D\uDE02", "\uD83D\uDE2E", "\uD83D\uDC4F", "\uD83C\uDF89")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space4)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.10f))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = GagaDimens.space8, vertical = GagaDimens.space4),
        horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        emojis.forEach { emoji ->
            Text(
                text = emoji,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onPick(emoji) }
                    .padding(GagaDimens.space8),
            )
        }
        Text(
            text = "Close",
            color = Color.White.copy(alpha = 0.7f),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onDismiss)
                .padding(horizontal = GagaDimens.space8, vertical = GagaDimens.space4),
        )
    }
}

/**
 * Participant roster for group calls: per-person playback volume plus the host
 * moderation actions (mute one, remove, mute all, lock room).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ParticipantSheet(
    state: CallUiState,
    viewModel: CallViewModel,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = GagaDimens.space16)
                .padding(bottom = GagaDimens.space24),
            verticalArrangement = Arrangement.spacedBy(GagaDimens.space8),
        ) {
            Text(
                text = "In this call",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "You",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()

            state.peers.forEach { peer ->
                ParticipantRow(peer = peer, viewModel = viewModel)
            }

            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8),
            ) {
                GroupPill(
                    icon = Icons.Filled.MicOff,
                    label = "Mute all",
                    active = false,
                    onClick = { viewModel.requestMuteAll() },
                )
                GroupPill(
                    icon = if (state.isRoomLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                    label = if (state.isRoomLocked) "Unlock room" else "Lock room",
                    active = state.isRoomLocked,
                    onClick = { viewModel.setRoomLocked(!state.isRoomLocked) },
                )
            }
        }
    }
}

@Composable
private fun ParticipantRow(peer: CallPeer, viewModel: CallViewModel) {
    var volume by remember(peer.identity) { mutableStateOf(viewModel.remoteAudioVolume(peer.identity)) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8),
        ) {
            GagaAvatar(imageUrl = null, name = peer.name, size = 32.dp)
            Text(
                text = peer.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (peer.isHandRaised) {
                Text(text = "\u270B", style = MaterialTheme.typography.bodyMedium)
            }
            IconButton(onClick = { viewModel.requestMuteParticipant(peer.identity) }) {
                Icon(
                    imageVector = Icons.Filled.MicOff,
                    contentDescription = "Ask ${peer.name} to mute",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { viewModel.removeParticipant(peer.identity) }) {
                Icon(
                    imageVector = Icons.Filled.PersonRemove,
                    contentDescription = "Remove ${peer.name}",
                    tint = ErrorRed,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Slider(
                value = volume,
                onValueChange = { volume = it },
                onValueChangeFinished = { viewModel.setRemoteAudioVolume(peer.identity, volume) },
                valueRange = 0f..2f,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${(volume * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun IncomingCallSurface(
    state: CallUiState,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CallBackground),
    ) {
        PeerPortrait(state = state, peer = state.primaryPeer)

        // Call-type pill: states plainly whether this is a voice or video call
        // so the answer decision is unambiguous before accepting.
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 56.dp),
            shape = RoundedCornerShape(50),
            color = Color.White.copy(alpha = 0.12f),
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = GagaDimens.space16,
                    vertical = GagaDimens.space8,
                ),
                horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (state.isVideoCall) Icons.Filled.Videocam else Icons.Filled.Call,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (state.isVideoCall) "Incoming video call" else "Incoming voice call",
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Only shown when the call layer actually reports encryption; we
            // never assert protection that has not been negotiated.
            if (state.isEncrypted) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(GagaDimens.space6),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = GagaGreenLight,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "End-to-end encrypted",
                        color = GagaGreenLight,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Spacer(Modifier.height(GagaDimens.space20))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = GagaDimens.space32, end = GagaDimens.space32),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CallControlButton(
                    icon = Icons.Filled.CallEnd,
                    label = "Decline",
                    danger = true,
                    onClick = onDecline,
                )
                CallAnswerPill(onClick = onAccept)
            }
        }
    }
}

/**
 * Circular control with a caption. [active] marks a control that is in its
 * non-default state (muted, camera off, speaker on) so the engaged state is
 * obvious at a glance; [danger] is hang-up red and [accept] is brand green.
 */
@Composable
private fun CallControlButton(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    danger: Boolean = false,
    accept: Boolean = false,
    onClick: () -> Unit,
) {
    val background = when {
        danger -> ErrorRed
        accept -> GagaGreen
        active -> Color.White
        else -> Color.White.copy(alpha = 0.18f)
    }
    val tint = if (active && !danger && !accept) CallBackground else Color.White

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(background)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(GagaDimens.iconMedium),
            )
        }
        Spacer(Modifier.height(GagaDimens.space6))
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

// ---- Helpers ---------------------------------------------------------------

/**
 * Wide, labelled hang-up pill used in the active call. Kept separate from
 * [CallControlButton] so the destructive primary action has a distinct size,
 * shape and label instead of matching the equal-weight toggles beside it.
 */
@Composable
private fun CallEndPill(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(60.dp)
            .clip(RoundedCornerShape(50))
            .background(ErrorRed)
            .clickable(onClick = onClick)
            .padding(horizontal = GagaDimens.space24),
        horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.CallEnd,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(GagaDimens.iconMedium),
        )
        Text(
            text = "End call",
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/**
 * Wide accept pill for the incoming-call screen. Answering is the positive
 * primary action, so it is labelled and larger than the decline circle.
 */
@Composable
private fun CallAnswerPill(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(60.dp)
            .clip(RoundedCornerShape(50))
            .background(GagaGreen)
            .clickable(onClick = onClick)
            .padding(horizontal = GagaDimens.space24),
        horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.Call,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(GagaDimens.iconMedium),
        )
        Text(
            text = "Accept",
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

private fun callPermissions(isVideo: Boolean): Array<String> =
    if (isVideo) {
        arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
    } else {
        arrayOf(Manifest.permission.RECORD_AUDIO)
    }

private fun missingPermissions(
    context: android.content.Context,
    required: Array<String>,
): Array<String> = required
    .filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    .toTypedArray()

/** Unwraps the host [Activity] from a Compose [Context] (needed for PiP calls). */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * The one-line state under the peer's name. "Ringing\u2026" is honest about the fact
 * that LiveKit has no ring concept \u2014 we are in the room, waiting for the other
 * party to accept.
 */
private fun statusText(state: CallUiState): String {
    // A mid-call network drop is recoverable: LiveKit reconnects on its own, so
    // say so instead of leaving the timer running as if nothing happened.
    if (state.networkRecovering || state.isReconnecting) return "Reconnecting\u2026"
    return when (state.phase) {
        CallPhase.IDLE -> "Connecting\u2026"
        CallPhase.OUTGOING_RINGING -> "Ringing\u2026"
        CallPhase.INCOMING_RINGING ->
            if (state.isVideoCall) "Incoming video call" else "Incoming voice call"

        CallPhase.CONNECTING ->
            if (state.callingReady) "Waiting for the other person\u2026" else "Connecting\u2026"

        CallPhase.CONNECTED ->
            if (state.elapsedSeconds > 0L) formatDuration(state.elapsedSeconds) else "Connected"

        CallPhase.ENDED -> "Call ended"
    }
}

private fun formatDuration(seconds: Long): String {
    val total = seconds.coerceAtLeast(0L)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val secs = total % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, secs)
    }
}

/** Floating emoji reactions that drift up the side of the call surface. */
@Composable
private fun ReactionOverlay(viewModel: CallViewModel, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf<List<Pair<Long, CallReaction>>>(emptyList()) }
    LaunchedEffect(Unit) {
        viewModel.reactions.collect { reaction ->
            val entry = System.currentTimeMillis() to reaction
            visible = visible + entry
            kotlinx.coroutines.delay(2_500L)
            visible = visible.filterNot { it.first == entry.first }
        }
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(GagaDimens.space4),
    ) {
        visible.takeLast(4).forEach { (_, reaction) ->
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = GagaDimens.space8, vertical = GagaDimens.space4),
                horizontalArrangement = Arrangement.spacedBy(GagaDimens.space4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = reaction.emoji, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = reaction.name,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Banner shown when the host mutes, removes or locks the call. */
@Composable
private fun ModerationBanner(
    notice: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GagaDimens.space12))
            .background(WarningAmber.copy(alpha = 0.95f))
            .clickable(onClick = onDismiss)
            .padding(horizontal = GagaDimens.space12, vertical = GagaDimens.space8),
        horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = null,
            tint = Color.Black,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = notice,
            color = Color.Black,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "Dismiss",
            color = Color.Black,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
