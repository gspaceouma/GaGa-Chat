package app.gagachat.feature.settings.presentation

import app.gagachat.core.model.PrivacyAudience
import app.gagachat.core.data.security.AppLockTimeout
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gagachat.core.common.system.BatteryOptimization
import app.gagachat.core.common.system.NotificationPermission
import app.gagachat.core.data.preferences.AppLanguage
import app.gagachat.core.ui.i18n.LocalGagaStrings
import app.gagachat.core.data.preferences.ChatBackground
import app.gagachat.core.data.preferences.MediaDownloadPolicy
import app.gagachat.core.data.preferences.TextScale
import app.gagachat.core.data.preferences.ThemeMode
import app.gagachat.core.ui.component.GagaDivider
import app.gagachat.core.ui.component.GagaPrimaryButton
import app.gagachat.core.ui.component.GagaScaffold
import app.gagachat.core.ui.component.GagaSectionHeader
import app.gagachat.core.ui.component.GagaPasswordField
import app.gagachat.core.ui.component.GagaSettingsRow
import app.gagachat.core.ui.theme.GagaGreen
import app.gagachat.core.ui.theme.GagaPalette
import app.gagachat.core.ui.theme.previewSwatches
import app.gagachat.core.ui.theme.GagaDimens
import kotlinx.coroutines.launch

/** Notifications settings (Master Spec §C). */
@Composable
fun NotificationsSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val contextForNotifications = LocalContext.current
    // Live view of whether the OS will actually deliver notifications. On
    // Android 13+ this stays false until POST_NOTIFICATIONS is granted, and on
    // every version it is false when the user has muted GaGa in Settings.
    var notificationsAllowed by remember {
        mutableStateOf(NotificationPermission.areNotificationsEnabled(contextForNotifications))
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        notificationsAllowed = NotificationPermission.areNotificationsEnabled(contextForNotifications)
    }
    // After the first in-session request the platform either shows the dialog or
    // silently refuses (permanent denial), so later taps must go to Settings.
    var askedNotificationPermission by remember { mutableStateOf(false) }
    val openNotificationChannel: (String) -> Unit = { channelId ->
        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
        else
            Settings.ACTION_APP_NOTIFICATION_SETTINGS
        val intent = Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, contextForNotifications.packageName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intent.putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        }
        runCatching { contextForNotifications.startActivity(intent) }
    }
    // Android 14+ grants full-screen calling separately from the normal
    // notification permission. Never pretend that a settings switch can grant it.
    var fullScreenCallAllowed by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= 34) {
                contextForNotifications.getSystemService(android.app.NotificationManager::class.java)
                    ?.canUseFullScreenIntent() == true
            } else true,
        )
    }
    val callPermissionsOwner = LocalLifecycleOwner.current
    DisposableEffect(callPermissionsOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsAllowed =
                    NotificationPermission.areNotificationsEnabled(contextForNotifications)
                if (Build.VERSION.SDK_INT >= 34) {
                    fullScreenCallAllowed =
                        contextForNotifications.getSystemService(android.app.NotificationManager::class.java)
                            ?.canUseFullScreenIntent() == true
                }
            }
        }
        callPermissionsOwner.lifecycle.addObserver(observer)
        onDispose { callPermissionsOwner.lifecycle.removeObserver(observer) }
    }
    var selectingPreview by remember { mutableStateOf(false) }
    var selectingRingtone by remember { mutableStateOf(false) }
    if (selectingRingtone) {
        AlertDialog(
            onDismissRequest = { selectingRingtone = false },
            title = { Text("Call ringtone") },
            text = {
                Column {
                    app.gagachat.core.data.preferences.CallToneStyle.entries.forEach { style ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = state.callToneStyle == style,
                                    onClick = {
                                        viewModel.setCallToneStyle(style)
                                        selectingRingtone = false
                                    },
                                )
                                .padding(vertical = GagaDimens.space8),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = state.callToneStyle == style,
                                onClick = {
                                    viewModel.setCallToneStyle(style)
                                    selectingRingtone = false
                                },
                            )
                            Column(modifier = Modifier.padding(start = GagaDimens.space8)) {
                                Text(style.label, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    style.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectingRingtone = false }) { Text("Done") }
            },
        )
    }
    if (selectingPreview) AlertDialog(onDismissRequest = { selectingPreview = false }, title = { Text("Notification previews") }, text = { Column { app.gagachat.core.data.preferences.NotificationPreview.entries.forEach { value -> TextButton(onClick = { viewModel.setPreview(value); selectingPreview = false }) { Text(value.label) } } } }, confirmButton = {})
    GagaScaffold(title = "Notifications", onBack = onBack) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            if (!notificationsAllowed) {
                NotificationPermissionBanner(
                    onEnable = {
                        if (NotificationPermission.isRequired() && !askedNotificationPermission) {
                            askedNotificationPermission = true
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            NotificationPermission.openSettings(contextForNotifications)
                        }
                    },
                )
            }
            GagaSettingsRow(title = "Android notification settings", subtitle = "Manage permission, sound and vibration per channel", onClick = { runCatching { contextForNotifications.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, contextForNotifications.packageName)) } })
            GagaSettingsRow(title = "Notification previews", subtitle = state.preview.label + " • this device", onClick = { selectingPreview = true })
            GagaDivider()
            GagaSettingsRow(
                title = "GaGa notifications",
                subtitle = "Master switch for messages, calls and other alerts",
                leadingIcon = Icons.Outlined.Notifications,
                trailing = {
                    Switch(
                        checked = state.notificationsEnabled,
                        onCheckedChange = viewModel::setNotificationsEnabled,
                    )
                },
            )
            GagaDivider()
            GagaSettingsRow(
                title = "Message sounds",
                subtitle = "Play a sound for new messages",
                trailing = {
                    Switch(
                        checked = state.messageSoundsEnabled,
                        onCheckedChange = viewModel::setMessageSoundsEnabled,
                    )
                },
            )
            GagaDivider()
            GagaSettingsRow(
                title = "Preview message sound",
                subtitle = "Hear the system message tone · respects Silent and Do Not Disturb",
                leadingIcon = Icons.Outlined.NotificationsActive,
                onClick = viewModel::previewMessageSound,
            )
            GagaSettingsRow(
                title = "Direct-message channel",
                subtitle = "Choose notification tone, vibration and priority in Android",
                onClick = { openNotificationChannel("gaga_messages") },
            )
            GagaSettingsRow(
                title = "Group-message channel",
                subtitle = "Set a different group sound in Android",
                onClick = { openNotificationChannel("gaga_group_messages") },
            )
            GagaDivider()
            GagaSettingsRow(
                title = "Call sounds",
                subtitle = "Ringtone for incoming calls and ringback for outgoing",
                leadingIcon = Icons.Filled.Call,
                trailing = {
                    Switch(
                        checked = state.callSoundsEnabled,
                        onCheckedChange = viewModel::setCallSoundsEnabled,
                    )
                },
            )
            GagaDivider()
            GagaSettingsRow(
                title = "Call vibration",
                subtitle = "Vibrate when a call is ringing",
                leadingIcon = Icons.Outlined.Vibration,
                trailing = {
                    Switch(
                        checked = state.callVibrationEnabled,
                        onCheckedChange = viewModel::setCallVibrationEnabled,
                    )
                },
            )
            GagaDivider()
            GagaSettingsRow(
                title = "Preview GaGa ringtone",
                subtitle = "Hear the real incoming-call tone for 2.5 seconds",
                leadingIcon = Icons.Filled.Call,
                onClick = viewModel::previewCallRingtone,
            )
            GagaSettingsRow(
                title = "Preview outgoing ringback",
                subtitle = "Hear what GaGa plays while you call someone",
                leadingIcon = Icons.Filled.Call,
                onClick = viewModel::previewOutgoingRingback,
            )
            GagaSettingsRow(
                title = "Incoming-call ringtone",
                subtitle = "Choose the Android background-call notification sound",
                leadingIcon = Icons.Filled.Call,
                onClick = { openNotificationChannel("gaga_calls") },
            )
            if (Build.VERSION.SDK_INT >= 34) {
                GagaSettingsRow(
                    title = "Full-screen incoming calls",
                    subtitle = if (fullScreenCallAllowed)
                        "Allowed by Android — calls can open over the lock screen"
                    else "Not allowed — incoming calls may appear as heads-up alerts instead",
                    leadingIcon = Icons.Filled.Call,
                    onClick = {
                        runCatching {
                            contextForNotifications.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                                    Uri.parse("package:${contextForNotifications.packageName}"),
                                ),
                            )
                        }.onFailure {
                            runCatching {
                                contextForNotifications.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:${contextForNotifications.packageName}")),
                                )
                            }
                        }
                    },
                )
            }
            GagaSettingsRow(
                title = "Missed-call alerts",
                subtitle = "Choose whether missed calls make a sound",
                onClick = { openNotificationChannel("gaga_missed_calls") },
            )
            Text(
                text = "Android controls background notification tones and full-screen call access. GaGa's in-call ringtone and ringback use separate bundled audio. Preview tones never override Silent/Do Not Disturb for incoming calls. Check battery and notification permissions if calls arrive late.",
                modifier = Modifier.padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space8),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Privacy settings (Master Spec §C). */
@Composable
fun PrivacySettingsScreen(
    onOpenBlocked: () -> Unit,
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selection by remember { mutableStateOf<Triple<String, String, List<PrivacyAudience>>?>(null) }
    val audiences = listOf(PrivacyAudience.EVERYONE, PrivacyAudience.FRIENDS, PrivacyAudience.NOBODY)
    fun choose(key: String, title: String, options: List<PrivacyAudience> = audiences) {
        if (!state.privacyLoading && !state.privacySaving && state.privacyError == null) selection = Triple(key, title, options)
    }
    var showingRequests by remember { mutableStateOf(false) }
    if (showingRequests) AlertDialog(onDismissRequest = { showingRequests = false }, title = { Text("Message requests") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            state.requestError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (state.requests.isEmpty() && state.requestError == null) Text("No pending requests")
            state.requests.forEach { request ->
                Text(request.senderName, style = MaterialTheme.typography.titleMedium)
                Text(request.preview.take(500), style = MaterialTheme.typography.bodyMedium)
                Row { TextButton(onClick = { viewModel.respondToRequest(request.id, "accept") }) { Text("Accept") }
                    TextButton(onClick = { viewModel.respondToRequest(request.id, "delete") }) { Text("Delete") }
                    TextButton(onClick = { viewModel.respondToRequest(request.id, "block") }) { Text("Block") } }
                GagaDivider()
            }
        } }, confirmButton = { TextButton(onClick = viewModel::loadRequests) { Text("Refresh") } })
    GagaScaffold(title = "Privacy", onBack = onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            if (state.privacyLoading || state.privacySaving) Text(if (state.privacySaving) "Saving account privacy…" else "Loading account privacy…", Modifier.padding(16.dp))
            state.privacyError?.let { error ->
                Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { viewModel.refreshPrivacy() }) { Text("Retry") }
            }
            GagaSectionHeader("Identity and visibility")
            GagaSettingsRow(title = "Last seen", subtitle = state.privacy.lastSeen.label, onClick = { choose("last_seen", "Last seen") })
            GagaSettingsRow(title = "Online status", subtitle = state.privacy.onlineStatus.label, onClick = { choose("online_status", "Online status", listOf(PrivacyAudience.EVERYONE, PrivacyAudience.SAME_AS_LAST_SEEN, PrivacyAudience.NOBODY)) })
            GagaSettingsRow(title = "Profile photo", subtitle = state.privacy.profilePhoto.label, onClick = { choose("profile_photo", "Profile photo") })
            GagaSettingsRow(title = "Bio / About", subtitle = state.privacy.bio.label, onClick = { choose("bio", "Bio / About") })
            val privateAudiences = listOf(PrivacyAudience.EVERYONE, PrivacyAudience.FRIENDS, PrivacyAudience.ONLY_ME)
            GagaSettingsRow(title = "Friend list", subtitle = state.privacy.friendList.label, onClick = { choose("friend_list", "Friend list", privateAudiences) })
            GagaSettingsRow(title = "Phone visibility", subtitle = state.privacy.phone.label, onClick = { choose("phone", "Phone visibility", privateAudiences) })
            GagaSettingsRow(title = "Email visibility", subtitle = state.privacy.email.label, onClick = { choose("email", "Email visibility", privateAudiences) })
            GagaSectionHeader("Messages and calls")
            GagaSettingsRow(title = "Message requests", subtitle = "Review, accept, delete or block unknown senders", onClick = { showingRequests = true; viewModel.loadRequests() })
            GagaSettingsRow(title = "Who can message me", subtitle = state.privacy.messages.label, onClick = { choose("messages", "Who can message me", listOf(PrivacyAudience.EVERYONE, PrivacyAudience.FRIENDS, PrivacyAudience.REQUESTS)) })
            GagaSettingsRow(title = "Who can call me", subtitle = state.privacy.calls.label, onClick = { choose("calls", "Who can call me") })
            Text("Group invitation controls are being completed; direct messaging and calling controls apply now.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp))
            GagaSettingsRow(title = "Read receipts", subtitle = "Share read state in direct and group chats", trailing = { Switch(checked = state.privacy.readReceipts, enabled = !state.privacyLoading && !state.privacySaving && state.privacyError == null, onCheckedChange = viewModel::setReadReceiptsEnabled) })
            GagaSettingsRow(title = "Typing indicator", subtitle = "Share typing activity; indicators expire automatically", trailing = { Switch(checked = state.privacy.typingIndicator, enabled = !state.privacyLoading && !state.privacySaving && state.privacyError == null, onCheckedChange = { viewModel.savePrivacyBoolean("typing_indicator", it) }) })
            GagaSettingsRow(title = "Blocked users", subtitle = "Manage blocked accounts", leadingIcon = Icons.Outlined.Lock, onClick = onOpenBlocked)
            GagaSectionHeader("Analytics and diagnostics")
            GagaSettingsRow(
                title = "Share app usage analytics",
                subtitle = "Optional. Helps improve GaGa through app usage events. It never includes chat messages, calls or shared media. Off by default; you can change this anytime.",
                trailing = { Switch(checked = state.analyticsConsent, onCheckedChange = viewModel::setAnalyticsConsent) },
            )
            GagaSectionHeader("Discovery")
            for ((key, title, value) in listOf(Triple("discover_phone", "Find me by phone", state.privacy.discoverPhone), Triple("discover_email", "Find me by email", state.privacy.discoverEmail), Triple("discover_id", "Find me by exact GaGa ID", state.privacy.discoverId), Triple("recommendations", "Include me in people recommendations", state.privacy.recommendations))) {
                GagaSettingsRow(title = title, subtitle = "Independent of contact-detail visibility", trailing = { Switch(checked = value, enabled = !state.privacyLoading && !state.privacySaving && state.privacyError == null, onCheckedChange = { viewModel.savePrivacyBoolean(key, it) }) })
            }
            Text("These settings apply to your account across devices. A connection is required to save changes.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
    selection?.let { (key, title, options) ->
        AlertDialog(onDismissRequest = { selection = null }, title = { Text(title) }, text = {
            Column { options.forEach { audience -> TextButton(onClick = { viewModel.savePrivacyAudience(key, audience.name); selection = null }) { Text(audience.label) } } }
        }, confirmButton = { TextButton(onClick = { selection = null }) { Text("Cancel") } })
    }
}

/** Appearance settings (Master Spec §C + spec §11 completeness). */
@Composable
fun AppearanceSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    GagaScaffold(title = "Appearance", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            GagaSectionHeader("THEME")
            ThemeMode.entries.forEach { mode ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = state.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                        )
                        .padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space12),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = state.themeMode == mode,
                        onClick = { viewModel.setThemeMode(mode) },
                    )
                    Spacer(Modifier.width(GagaDimens.space8))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = mode.title(), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = mode.description(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            GagaDivider()

            GagaSectionHeader("COLOUR THEME")
            Text(
                text = "Recolours every screen, icon and button. Layout stays exactly the same.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space4),
            )
            GagaPalette.entries.forEach { palette ->
                val selected = state.themePalette == palette
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = selected,
                            onClick = { viewModel.setThemePalette(palette) },
                        )
                        .padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space12),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { viewModel.setThemePalette(palette) },
                    )
                    Spacer(Modifier.width(GagaDimens.space8))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = palette.label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        Text(
                            text = palette.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(GagaDimens.space4)) {
                        palette.previewSwatches.forEach { swatch ->
                            Box(
                                modifier = Modifier
                                    .size(GagaDimens.iconMedium)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                            )
                        }
                    }
                }
            }
            GagaDivider()

            GagaSectionHeader("CHAT WALLPAPER")
            ChatBackground.entries.forEach { background ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = state.chatBackground == background,
                            onClick = { viewModel.setChatBackground(background) },
                        )
                        .padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space12),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = state.chatBackground == background,
                        onClick = { viewModel.setChatBackground(background) },
                    )
                    Spacer(Modifier.width(GagaDimens.space8))
                    Text(
                        text = background.label,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .size(GagaDimens.iconMedium)
                            .clip(CircleShape)
                            .background(
                                background.argb?.let { Color(it.toInt()) }
                                    ?: MaterialTheme.colorScheme.surfaceVariant,
                            )
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                shape = CircleShape,
                            ),
                    )
                }
            }
            GagaDivider()
            Text(
                text = "The wallpaper applies to all chats. You can also change it from " +
                    "the menu inside any chat.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(GagaDimens.space16),
            )
            Spacer(Modifier.height(GagaDimens.space32))
        }
    }
}

private fun ThemeMode.title(): String = when (this) {
    ThemeMode.SYSTEM -> "System default"
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Dark"
}

private fun ThemeMode.description(): String = when (this) {
    ThemeMode.SYSTEM -> "Match your device's light or dark setting"
    ThemeMode.LIGHT -> "Always use the light theme"
    ThemeMode.DARK -> "Always use the dark theme"
}

/** Storage & data settings (Master Spec §C). */
@Composable
fun StorageSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.notices.collect { snackbarHostState.showSnackbar(it) }
    }
    GagaScaffold(
        title = "Storage and data",
        onBack = onBack,
        snackbarHostState = snackbarHostState,
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            GagaSettingsRow(
                title = "Lite Mode",
                subtitle = "Save data: no auto-download, lighter media, throttled sync",
                leadingIcon = Icons.Outlined.BatteryAlert,
                trailing = {
                    Switch(
                        checked = state.liteModeEnabled,
                        onCheckedChange = viewModel::setLiteModeEnabled,
                    )
                },
            )
            GagaDivider()
            GagaSettingsRow(
                title = "Auto-download media",
                subtitle = if (state.liteModeEnabled) {
                    "Off while Lite Mode is on"
                } else {
                    "Automatically download photos and videos"
                },
                leadingIcon = Icons.Outlined.Storage,
                trailing = {
                    Switch(
                        checked = state.autoDownloadEnabled && !state.liteModeEnabled,
                        enabled = !state.liteModeEnabled,
                        onCheckedChange = viewModel::setAutoDownloadEnabled,
                    )
                },
            )
            GagaDivider()
            GagaSectionHeader("WHEN TO AUTO-DOWNLOAD")
            MediaDownloadPolicy.entries.forEach { policy ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = state.mediaPolicy == policy,
                            onClick = { viewModel.setMediaPolicy(policy) },
                        )
                        .padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space12),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = state.mediaPolicy == policy,
                        onClick = { viewModel.setMediaPolicy(policy) },
                    )
                    Spacer(Modifier.width(GagaDimens.space8))
                    Text(
                        text = when (policy) {
                            MediaDownloadPolicy.ALWAYS -> "Always"
                            MediaDownloadPolicy.WIFI -> "Wi-Fi only"
                            MediaDownloadPolicy.NEVER -> "Never"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            GagaDivider()
            val cacheLabel = state.cacheSizeLabel
            GagaSettingsRow(
                title = "Clear media cache",
                subtitle = if (cacheLabel != null) {
                    "Currently using $cacheLabel - tap to free up space"
                } else {
                    "Free up space used by downloaded media"
                },
                leadingIcon = Icons.Filled.DeleteSweep,
                onClick = viewModel::clearMediaCache,
            )
            GagaDivider()
        }
    }
}

/** About screen (Master Spec §C + spec §11 completeness). */
@Composable
fun AboutSettingsScreen(onBack: () -> Unit, onOpenUpdate: () -> Unit = {}) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val versionLabel = remember { appVersionLabel(context) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showLicenses by remember { mutableStateOf(false) }

    GagaScaffold(title = "About", onBack = onBack, snackbarHostState = snackbar) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(GagaDimens.space16),
        ) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(GagaDimens.space12))
            Text(text = "GaGa Chat", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(GagaDimens.space4))
            Text(
                text = "Version $versionLabel",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(GagaDimens.space16))
            Text(
                text = "GaGa Chat is a fast, private messenger. Messages sync across " +
                    "your devices, media is cached locally for instant loading, and " +
                    "calls use end-to-end encrypted WebRTC.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(GagaDimens.space16))
            GagaSettingsRow(
                title = "App update",
                subtitle = "Check for and install the latest version",
                leadingIcon = Icons.Outlined.SystemUpdate,
                leadingIconTint = MaterialTheme.colorScheme.primary,
                    leadingIconContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                onClick = onOpenUpdate,
            )
            GagaDivider()
            GagaSettingsRow(
                title = "Get the latest GaGa",
                subtitle = "Open the official download page",
                leadingIcon = Icons.Filled.Star,
                leadingIconTint = MaterialTheme.colorScheme.primary,
                    leadingIconContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                onClick = { openDownloadPage(context) },
            )
            GagaDivider()
            GagaSettingsRow(
                title = "Contact support",
                subtitle = SUPPORT_EMAIL,
                leadingIcon = Icons.Outlined.Email,
                leadingIconTint = MaterialTheme.colorScheme.primary,
                    leadingIconContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                onClick = { emailSupport(context) },
            )
            GagaDivider()
            GagaSettingsRow(
                title = "Open-source licences",
                subtitle = "Libraries used in this app",
                leadingIcon = Icons.Outlined.Description,
                leadingIconTint = MaterialTheme.colorScheme.primary,
                    leadingIconContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                onClick = { showLicenses = true },
            )
            GagaDivider()
            GagaSettingsRow(
                title = "Terms of service",
                leadingIcon = Icons.Filled.Check,
                leadingIconTint = MaterialTheme.colorScheme.primary,
                    leadingIconContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                onClick = { runCatching { uriHandler.openUri(TERMS_URL) } },
            )
            GagaDivider()
            GagaSettingsRow(
                title = "Privacy policy",
                leadingIcon = Icons.Outlined.Lock,
                leadingIconTint = MaterialTheme.colorScheme.primary,
                    leadingIconContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                onClick = { runCatching { uriHandler.openUri(PRIVACY_URL) } },
            )
            GagaDivider()
            GagaSettingsRow(
                title = "Copy version info",
                subtitle = "Version $versionLabel",
                leadingIcon = Icons.Outlined.ContentCopy,
                leadingIconTint = MaterialTheme.colorScheme.primary,
                    leadingIconContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                onClick = {
                    copyToClipboard(context, "GaGa Chat version", versionLabel)
                    scope.launch { snackbar.showSnackbar("Version copied") }
                },
            )
            GagaDivider()
            Spacer(Modifier.height(GagaDimens.space32))
        }
    }

    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            title = { Text("Open-source licences") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(text = LICENSES_TEXT, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicenses = false }) { Text("Close") }
            },
        )
    }
}

/** Copies [text] to the system clipboard under [label]. */
private fun copyToClipboard(context: Context, label: String, text: String) {
    runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

/**
 * Opens the official GaGa download page.
 *
 * This used to launch the Play Store listing, which does not exist, so the row
 * silently did nothing. The Firebase Hosting download page is the real install
 * surface and always carries the newest verified build.
 */
private fun openDownloadPage(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://oumaga-chat-app.web.app/download"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/**
 * App permissions (spec §1 P0 / §6). Every row shows a *readable* state — Allowed,
 * Not allowed, Selected photos only, or Managed by Android — as text plus an icon,
 * never colour alone. States refresh whenever the screen resumes so returning from
 * a system dialog is reflected immediately. Background reliability is presented
 * separately as a troubleshooting row: it is a battery-settings grant, not a
 * runtime permission, and it cannot guarantee that calls will ring.
 */
@Composable
fun AppPermissionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var refreshTick by remember { mutableStateOf(0) }
    val rows = remember {
        listOf(
            PermRow(
                label = "Notifications",
                description = "Message and call alerts",
                permissions = notificationPermissions(),
                icon = Icons.Outlined.NotificationsActive,
                // Before Android 13 notifications are an OS setting, not a prompt.
                managed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU,
            ),
            PermRow(
                label = "Camera",
                description = "Video calls and QR scanning",
                permissions = listOf(Manifest.permission.CAMERA),
                icon = Icons.Outlined.CameraAlt,
            ),
            PermRow(
                label = "Microphone",
                description = "Voice messages and calls",
                permissions = listOf(Manifest.permission.RECORD_AUDIO),
                icon = Icons.Filled.Mic,
            ),
            PermRow(
                label = "Contacts",
                description = "Optional — you can also add people by GaGa ID or QR",
                permissions = listOf(Manifest.permission.READ_CONTACTS),
                icon = Icons.Outlined.Contacts,
            ),
            PermRow(
                label = "Photos & media",
                description = "Android's file picker grants access only to photos or files you select.",
                permissions = emptyList(),
                icon = Icons.Outlined.PhotoLibrary,
                managed = true,
            ),
            PermRow(
                label = "Location",
                description = "Share your location in chats",
                permissions = listOf(Manifest.permission.ACCESS_FINE_LOCATION),
                icon = Icons.Outlined.LocationOn,
            ),
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { refreshTick++ }

    // Battery-optimization exemption is a settings grant, not a runtime
    // permission. Re-read it (and every permission row) on resume so returning
    // from the system dialog reflects the new state.
    var batteryExempt by remember { mutableStateOf(BatteryOptimization.isIgnoring(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryExempt = BatteryOptimization.isIgnoring(context)
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    GagaScaffold(title = "App permissions", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = GagaDimens.space32),
        ) {
            Text(
                text = "Control what GaGa Chat can access. Every permission is optional — " +
                    "text chat keeps working without them. Tap a row to change it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(GagaDimens.space16),
            )
            rows.forEach { row ->
                // Reading refreshTick forces recomposition after a request/resume.
                val state = refreshTick.let { row.state(context) }
                PermissionStatusRow(
                    row = row,
                    state = state,
                    onRequest = {
                        if (row.permissions.isNotEmpty()) {
                            launcher.launch(row.permissions.toTypedArray())
                        }
                    },
                )
                GagaDivider()
            }

            GagaSectionHeader("TROUBLESHOOTING")
            // Background reliability is deliberately NOT a permission row: it is a
            // battery-optimisation setting, and it cannot guarantee ringing.
            GagaSettingsRow(
                title = "Background reliability",
                subtitle = if (batteryExempt) {
                    "Allowed. Calls can ring while the app is idle. Some device makers " +
                        "still delay background apps."
                } else {
                    "Not allowed. Android may delay calls when the app is idle. Tap to open " +
                        "battery settings and let GaGa run in the background."
                },
                leadingIcon = Icons.Outlined.BatteryAlert,
                leadingIconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = { BatteryOptimization.request(context) },
                trailing = {
                    Icon(
                        imageVector = if (batteryExempt) Icons.Filled.CheckCircle else Icons.Outlined.Info,
                        contentDescription = if (batteryExempt) "Allowed" else "Action needed",
                        tint = if (batteryExempt) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
            GagaDivider()
            Text(
                text = "Background reliability depends on your device's battery settings and " +
                    "cannot be guaranteed by any app. If calls don't ring when GaGa is closed, " +
                    "open your device settings and disable battery optimisation for GaGa Chat.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(GagaDimens.space16),
            )

            Spacer(Modifier.height(GagaDimens.space16))
            GagaPrimaryButton(
                text = "Open app settings",
                onClick = {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(intent) }
                },
                leadingIcon = Icons.AutoMirrored.Outlined.OpenInNew,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = GagaDimens.space16),
            )
            Spacer(Modifier.height(GagaDimens.space32))
        }
    }
}

/** Human-readable permission state — never conveyed by colour alone (spec §6). */
private enum class PermState { ALLOWED, PARTIAL, DENIED, MANAGED }

private fun PermState.label(): String = when (this) {
    PermState.ALLOWED -> "Allowed"
    PermState.PARTIAL -> "Selected photos only"
    PermState.DENIED -> "Not allowed"
    PermState.MANAGED -> "Managed by Android"
}

private data class PermRow(
    val label: String,
    val description: String,
    val permissions: List<String>,
    val icon: ImageVector,
    /** True when the OS owns this capability and there is no runtime prompt. */
    val managed: Boolean = false,
    /** Android 14+ partial-access permission ("Selected photos only"). */
    val partialPermission: String? = null,
) {
    fun state(context: Context): PermState {
        if (managed || permissions.isEmpty()) return PermState.MANAGED
        val allGranted = permissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (allGranted) return PermState.ALLOWED
        if (partialPermission != null &&
            ContextCompat.checkSelfPermission(context, partialPermission) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return PermState.PARTIAL
        }
        return PermState.DENIED
    }
}

/**
 * A permission row that shows its state as text + icon (never colour alone).
 * Denied rows are tappable to re-request; granted / managed rows are informational.
 */
@Composable
private fun PermissionStatusRow(
    row: PermRow,
    state: PermState,
    onRequest: () -> Unit,
) {
    val statusColor = when (state) {
        PermState.ALLOWED -> MaterialTheme.colorScheme.primary
        PermState.PARTIAL -> MaterialTheme.colorScheme.tertiary
        PermState.DENIED -> MaterialTheme.colorScheme.error
        PermState.MANAGED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusIcon = when (state) {
        PermState.ALLOWED -> Icons.Filled.CheckCircle
        PermState.PARTIAL -> Icons.Outlined.PhotoLibrary
        PermState.DENIED -> Icons.Filled.Close
        PermState.MANAGED -> Icons.Outlined.Info
    }
    GagaSettingsRow(
        title = row.label,
        subtitle = row.description,
        leadingIcon = row.icon,
        onClick = if (state == PermState.DENIED) onRequest else null,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = statusIcon,
                    contentDescription = null,
                    tint = statusColor,
                )
                Spacer(Modifier.width(GagaDimens.space4))
                Text(
                    text = state.label(),
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor,
                )
            }
        },
    )
}

/**
 * Prominent, theme-aware warning shown at the top of Notifications settings when
 * the OS will not deliver GaGa notifications. Uses `errorContainer` so it reads
 * as actionable without relying on colour alone (it also carries an icon and
 * explicit copy).
 */
@Composable
private fun NotificationPermissionBanner(onEnable: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space8)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(GagaDimens.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.NotificationsActive,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(GagaDimens.space12))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Notifications are turned off",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                text = "You will not get messages or incoming calls until you allow notifications.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
        Spacer(Modifier.width(GagaDimens.space8))
        TextButton(onClick = onEnable) {
            Text("Enable", color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

private fun notificationPermissions(): List<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        listOf(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        emptyList()
    }

/** Security settings (Master Spec §C). */
@Composable
fun SecuritySettingsScreen(
    onOpenBlocked: () -> Unit,
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val secureDevice = (context.getSystemService(android.content.Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager)?.isDeviceSecure == true
    var passwordVisible by remember { mutableStateOf(false) }
    var sessionsVisible by remember { mutableStateOf(false) }
    var timeoutVisible by remember { mutableStateOf(false) }
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    if (passwordVisible) AlertDialog(onDismissRequest = { if (!state.securityBusy) { passwordVisible = false; currentPassword = ""; newPassword = ""; confirmation = "" } }, title = { Text("Change password") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            GagaPasswordField(currentPassword, { currentPassword = it }, "Current password", enabled = !state.securityBusy)
            GagaPasswordField(newPassword, { newPassword = it }, "New password", enabled = !state.securityBusy)
            GagaPasswordField(confirmation, { confirmation = it }, "Confirm new password", enabled = !state.securityBusy)
            state.securityNotice?.let { Text(it) }
        } }, confirmButton = { TextButton(onClick = { viewModel.changePassword(currentPassword, newPassword, confirmation); currentPassword = ""; newPassword = ""; confirmation = "" }, enabled = !state.securityBusy) { Text(if (state.securityBusy) "Saving…" else "Save") } }, dismissButton = { TextButton(onClick = { passwordVisible = false; currentPassword = ""; newPassword = ""; confirmation = "" }, enabled = !state.securityBusy) { Text("Close") } })
    if (sessionsVisible) AlertDialog(onDismissRequest = { if (!state.securityBusy) { sessionsVisible = false; currentPassword = "" } }, title = { Text("Active sessions") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Enter your password to revoke sessions. Revocation blocks subsequent GaGa data requests. Media already connected may continue until the device checks its session.")
            GagaPasswordField(currentPassword, { currentPassword = it }, "Password", enabled = !state.securityBusy)
            state.securityNotice?.let { Text(it) }
            if (state.sessionsLoading) {
                Text("Loading active sessions…")
            } else if (state.sessions.isEmpty()) {
                Text("No active sessions were returned.")
            } else {
                state.sessions.forEach { session ->
                    Text(if (session.isCurrent) "This session" else session.userAgent?.take(160) ?: "Unknown device", style = MaterialTheme.typography.titleSmall)
                    Text("Last activity: " + (session.lastActivity ?: "Unavailable"), style = MaterialTheme.typography.bodySmall)
                    if (!session.isCurrent) TextButton(onClick = { viewModel.revokeSession(session.id, currentPassword); currentPassword = "" }, enabled = !state.securityBusy) { Text("Revoke") }
                }
            }
        } }, confirmButton = { TextButton(onClick = { viewModel.revokeSession(null, currentPassword); currentPassword = "" }, enabled = !state.securityBusy && !state.sessionsLoading) { Text("Sign out others") } }, dismissButton = { TextButton(onClick = viewModel::loadSessions, enabled = !state.securityBusy && !state.sessionsLoading) { Text("Refresh") } })
    if (timeoutVisible) {
        AlertDialog(
            onDismissRequest = { timeoutVisible = false },
            title = { Text("Lock after") },
            text = {
                Column {
                    Text(
                        "How long GaGa can stay in the background before it asks for your device unlock again.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    AppLockTimeout.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = state.appLockTimeout == option,
                                    onClick = {
                                        viewModel.setAppLockTimeout(option)
                                        timeoutVisible = false
                                    },
                                )
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = state.appLockTimeout == option,
                                onClick = {
                                    viewModel.setAppLockTimeout(option)
                                    timeoutVisible = false
                                },
                            )
                            Text(option.settingsLabel(), modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { timeoutVisible = false }) { Text("Close") } },
        )
    }
    GagaScaffold(title = "Security", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            GagaSettingsRow(
                title = "App lock",
                subtitle = if (secureDevice) "Require device unlock to open GaGa Chat" else "Set a device PIN, pattern or password first",
                onClick = { if (!secureDevice) context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) },
                leadingIcon = Icons.Outlined.Lock,
                trailing = {
                    Switch(
                        checked = state.appLockEnabled,
                        enabled = secureDevice,
                        onCheckedChange = viewModel::setAppLockEnabled,
                    )
                },
            )
            if (state.appLockEnabled) {
                GagaSettingsRow(
                    title = "Lock after",
                    subtitle = state.appLockTimeout.settingsLabel(),
                    onClick = { timeoutVisible = true },
                    leadingIcon = Icons.Outlined.Schedule,
                )
                GagaDivider()
                val recentsSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                GagaSettingsRow(
                    title = "Hide preview in Recents",
                    subtitle = if (recentsSupported) {
                        "Blanks the task-switcher thumbnail so your last chat is not visible"
                    } else {
                        "Requires Android 13 or newer. This device cannot hide it without blocking screenshots everywhere."
                    },
                    leadingIcon = Icons.Outlined.VisibilityOff,
                    trailing = {
                        Switch(
                            checked = state.appLockHideRecents && recentsSupported,
                            enabled = recentsSupported,
                            onCheckedChange = viewModel::setAppLockHideRecents,
                        )
                    },
                )
                GagaDivider()
            }
            GagaDivider()
            GagaSettingsRow(title = "Change password", subtitle = "Verify your current password before changing it", onClick = { passwordVisible = true })
            GagaSettingsRow(title = "Active sessions", subtitle = "Review devices and sign out other sessions", onClick = { sessionsVisible = true; viewModel.loadSessions() })
            // NOTE: Blocked users lives under Privacy (single source of truth).
            // Security focuses on device/app protection only, so the two screens
            // no longer duplicate the same entry (spec §1 de-duplication).
            Text(
                text = "App lock protects access on this device. It does not revoke other sessions. Network encryption does not guarantee end-to-end encryption.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(GagaDimens.space16),
            )
        }
    }
}

/** Accessibility settings (Master Spec §C). */
@Composable
fun AccessibilitySettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    GagaScaffold(title = "Accessibility", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            GagaSectionHeader("SCREEN LAYOUT SIZE")
            Text(
                "Change header, search and navigation sizes independently of font size. Large text can increase control height to stay readable.",
                modifier = Modifier.padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space8),
                style = MaterialTheme.typography.bodySmall,
            )
            app.gagachat.core.model.LayoutSize.entries.forEach { size ->
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .selectable(selected = state.layoutSize == size, onClick = { viewModel.setLayoutSize(size) })
                        .padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space8),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = state.layoutSize == size, onClick = null)
                    Spacer(Modifier.width(GagaDimens.space8))
                    Text(size.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
            GagaDivider()
            GagaSectionHeader("TEXT SIZE")
            TextScale.entries.forEach { scale ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = state.textScale == scale,
                            onClick = { viewModel.setTextScale(scale) },
                        )
                        .padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space12),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = state.textScale == scale,
                        onClick = { viewModel.setTextScale(scale) },
                    )
                    Spacer(Modifier.width(GagaDimens.space8))
                    Text(text = scale.label(), style = MaterialTheme.typography.bodyLarge)
                }
            }
            GagaDivider()
            Spacer(Modifier.height(GagaDimens.space16))
            GagaPrimaryButton(
                text = "Open system accessibility settings",
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                },
                leadingIcon = Icons.Outlined.Accessibility,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = GagaDimens.space16),
            )
            Spacer(Modifier.height(GagaDimens.space32))
        }
    }
}

private fun TextScale.label(): String = when (this) {
    TextScale.SMALL -> "Small"
    TextScale.DEFAULT -> "Default"
    TextScale.LARGE -> "Large"
}

/** Language settings (Master Spec §C). */
@Composable
fun LanguageSettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val strings = LocalGagaStrings.current
    GagaScaffold(title = strings.languageTitle, onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            GagaSectionHeader(strings.languageScreenSectionHeader)
            AppLanguage.entries.forEach { language ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = state.language == language,
                            onClick = { viewModel.setLanguage(language) },
                        )
                        .padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space12),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = state.language == language,
                        onClick = { viewModel.setLanguage(language) },
                    )
                    Spacer(Modifier.width(GagaDimens.space8))
                    Text(text = language.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
            GagaDivider()
            Text(
                text = strings.languageSavedNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(GagaDimens.space16),
            )
        }
    }
}

/**
 * Delete Account (Master Spec §C / Item 40 — Play Store requirement).
 *
 * A destructive, irreversible action guarded by an explicit confirmation dialog.
 * On success the repository clears the session and [onDeleted] returns the app to
 * the auth graph.
 */
@Composable
fun DeleteAccountSettingsScreen(
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmVisible by remember { mutableStateOf(false) }
    var deletionPassword by remember { mutableStateOf("") }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.accountDeleted) {
        if (state.accountDeleted) onDeleted()
    }
    LaunchedEffect(Unit) {
        viewModel.notices.collect { snackbar.showSnackbar(it) }
    }

    GagaScaffold(title = "Delete account", onBack = onBack, snackbarHostState = snackbar) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = "Deleting your account is permanent. This removes your profile, " +
                    "owned account records and authentication access. Previously shared copies " +
                    "may remain on other devices. This action cannot be undone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(GagaDimens.space16),
            )
            GagaDivider()
            GagaPrimaryButton(
                text = "Delete my account",
                onClick = { confirmVisible = true },
                enabled = !state.isDeletingAccount,
                loading = state.isDeletingAccount,
                leadingIcon = Icons.Filled.DeleteSweep,
                modifier = Modifier.padding(GagaDimens.space16),
            )
        }
    }

    if (confirmVisible) {
        AlertDialog(
            onDismissRequest = { if (!state.isDeletingAccount) confirmVisible = false },
            icon = { Icon(Icons.Filled.DeleteSweep, contentDescription = null) },
            title = { Text("Delete account?") },
            text = {
                Column {
                    Text("Verify your password to permanently delete the account. Previously shared copies may remain on other devices.")
                    GagaPasswordField(deletionPassword, { deletionPassword = it }, "Password", enabled = !state.isDeletingAccount)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.deleteAccount(deletionPassword) },
                    enabled = !state.isDeletingAccount,
                ) {
                    Text(
                        text = if (state.isDeletingAccount) "Deleting…" else "Delete",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmVisible = false },
                    enabled = !state.isDeletingAccount,
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

/** Hosted legal pages for GaGa Chat (same host used by the app's deep links). */
private const val TERMS_URL = "https://oumaga-chat-app.web.app/terms"
private const val PRIVACY_URL = "https://oumaga-chat-app.web.app/privacy"

// Single brand green for non-destructive leading icons (spec §1).
private val AboutGreen = GagaGreen

/**
 * The principal open-source components that make up GaGa Chat. Full licence
 * texts ship with each project; this is a human-readable acknowledgement.
 */
private const val LICENSES_TEXT =
    "GaGa Chat is built on open-source software. It includes:\n\n" +
        "• Jetpack Compose & AndroidX — Apache License 2.0\n" +
        "• Kotlin & Kotlin Coroutines — Apache License 2.0\n" +
        "• Ktor — Apache License 2.0\n" +
        "• kotlinx.serialization — Apache License 2.0\n" +
        "• Hilt / Dagger — Apache License 2.0\n" +
        "• Room — Apache License 2.0\n" +
        "• Coil — Apache License 2.0\n" +
        "• OkHttp — Apache License 2.0\n" +
        "• LiveKit Android SDK — Apache License 2.0\n" +
        "• WebRTC (io.github.webrtc-sdk) — BSD 3-Clause License\n\n" +
        "Full licence texts are available from each project's repository. " +
        "Thank you to the maintainers of these projects."


/** Human-readable App Lock grace period for the Security screen. */
private fun AppLockTimeout.settingsLabel(): String = when (this) {
    AppLockTimeout.IMMEDIATELY -> "Immediately"
    AppLockTimeout.THIRTY_SECONDS -> "After 30 seconds"
    AppLockTimeout.ONE_MINUTE -> "After 1 minute"
    AppLockTimeout.FIVE_MINUTES -> "After 5 minutes"
}
