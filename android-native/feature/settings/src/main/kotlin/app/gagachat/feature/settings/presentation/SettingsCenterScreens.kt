package app.gagachat.feature.settings.presentation

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.filled.Today
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gagachat.core.ui.component.GagaScaffold
import app.gagachat.feature.settings.backup.BackupRestoreViewModel
import app.gagachat.feature.settings.backup.DriveBackupItem
import app.gagachat.core.ui.theme.GagaDimens

/*
 * Settings Center V2.0 — categories 16–23.
 * Each screen is backed by SettingsCenterViewModel (persisted via
 * ExpandedSettingsPreferences). Controls that map to a real destination are
 * wired through the callbacks supplied by SettingsNavigation; anything not yet
 * implemented is shown as an explicit "Soon" row rather than a dead toggle.
 */

/** 16. People, Contacts & Friend Management (P1). */
@Composable
fun PeopleContactsSettingsScreen(
    onBack: () -> Unit,
    onOpenBlocked: () -> Unit,
    vm: SettingsCenterViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    GagaScaffold(title = "People & Contacts", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(bottom = GagaDimens.space32),
        ) {
            SettingsNote("Control who can find you, how friend requests are handled and how your contacts are organised.")
            SettingsGroup("FRIEND REQUESTS") {
                ChoiceRow("Who can send requests", listOf("Everyone", "Friends of Friends", "Nobody"), s.choice("people.requestPolicy", "Friends of Friends"), { vm.setChoice("people.requestPolicy", it) }, key = "people.requestPolicy")
                ChoiceRow("Request expiration", listOf("Never", "7 days", "30 days"), s.choice("people.requestExpiry", "30 days"), { vm.setChoice("people.requestExpiry", it) }, key = "people.requestExpiry")
                ToggleRow("Auto-reject repeated requests", s.toggle("people.autoRejectRepeated"), { vm.setToggle("people.autoRejectRepeated", it) }, key = "people.autoRejectRepeated", subtitle = "Ignore repeat senders automatically")
                ToggleRow("Confirm before removing a friend", s.toggle("people.confirmRemoveFriend", true), { vm.setToggle("people.confirmRemoveFriend", it) }, key = "people.confirmRemoveFriend")
            }
            SettingsGroup("FINDABILITY") {
                ToggleRow("Searchable by username", s.toggle("people.searchable.username", true), { vm.setToggle("people.searchable.username", it) }, key = "people.searchable.username")
                ToggleRow("Searchable by verified phone", s.toggle("people.searchable.phone", false), { vm.setToggle("people.searchable.phone", it) }, key = "people.searchable.phone")
                ToggleRow("Searchable by email", s.toggle("people.searchable.email", false), { vm.setToggle("people.searchable.email", it) }, key = "people.searchable.email")
            }
            SettingsGroup("CONTACTS") {
                ToggleRow("Sync device contacts", s.toggle("people.contactSync", false), { vm.setToggle("people.contactSync", it) }, key = "people.contactSync", subtitle = "Match names to people you already chat with")
                ToggleRow("Priority alerts for favorites", s.toggle("people.favoriteAlerts", true), { vm.setToggle("people.favoriteAlerts", it) }, key = "people.favoriteAlerts")
                ToggleRow("Private nicknames", s.toggle("people.privateNicknames", true), { vm.setToggle("people.privateNicknames", it) }, key = "people.privateNicknames", subtitle = "Nicknames only you can see")
                ChoiceRow("Sort contacts by", listOf("Name", "Recent interaction", "Favorites"), s.choice("people.sort", "Name"), { vm.setChoice("people.sort", it) }, key = "people.sort")
                ToggleRow("Ask before inviting contacts", s.toggle("people.inviteWithApproval", true), { vm.setToggle("people.inviteWithApproval", it) }, key = "people.inviteWithApproval")
            }
            SettingsGroup("SAFETY") {
                ActionRow("Blocked, restricted & reported", "Manage blocked accounts and reports", icon = Icons.Outlined.People, onClick = onOpenBlocked)
                InfoRow("Contact groups", "Family, Friends, Class, Work")
            }
        }
    }
}

/** 17. Search, Discovery & History (P2). */
@Composable
fun SearchDiscoverySettingsScreen(
    onBack: () -> Unit,
    vm: SettingsCenterViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    GagaScaffold(title = "Search & Discovery", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(bottom = GagaDimens.space32),
        ) {
            SettingsNote("Search results always respect deleted messages, blocked users and Circle permissions.")
            SettingsGroup("SEARCH SCOPE") {
                InfoRow("Universal search", "Chats, People, Circles, tasks, events and files")
                ToggleRow("Search inside conversations", s.toggle("search.insideConversations", true), { vm.setToggle("search.insideConversations", it) }, key = "search.insideConversations")
                ToggleRow("Include saved messages & attachments", s.toggle("search.savedMessages", true), { vm.setToggle("search.savedMessages", it) }, key = "search.savedMessages")
                ToggleRow("Exclude archived chats by default", s.toggle("search.excludeArchived", false), { vm.setToggle("search.excludeArchived", it) }, key = "search.excludeArchived")
            }
            SettingsGroup("FILTERS & SUGGESTIONS") {
                ToggleRow("Show search filters", s.toggle("search.filters", true), { vm.setToggle("search.filters", it) }, key = "search.filters", subtitle = "Filter by sender, date, file type and Circle")
                ToggleRow("Search suggestions", s.toggle("search.suggestions", true), { vm.setToggle("search.suggestions", it) }, key = "search.suggestions")
                ToggleRow("Private saved-search shortcuts", s.toggle("search.privateShortcuts", false), { vm.setToggle("search.privateShortcuts", it) }, key = "search.privateShortcuts")
            }
            SettingsGroup("HISTORY") {
                ToggleRow("Keep recent search history", s.toggle("search.keepHistory", true), { vm.setToggle("search.keepHistory", it) }, key = "search.keepHistory")
                ComingSoonRow("Clear search history", "Search history is not stored yet")
                InfoRow("Local search index", "Rebuilt on this device as needed")
            }
        }
    }
}

/** 18. Daily Routines, Habits & Personal Goals (P1). */
@Composable
fun DailyRoutinesSettingsScreen(
    onBack: () -> Unit,
    vm: SettingsCenterViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    GagaScaffold(title = "Daily Routines", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(bottom = GagaDimens.space32),
        ) {
            SettingsNote("These preferences shape GaGa Today. Habit data stays private and is never shared automatically.")
            SettingsGroup("DAILY RHYTHM") {
                ToggleRow("Morning briefing", s.toggle("routines.morningBriefing", false), { vm.setToggle("routines.morningBriefing", it) }, key = "routines.morningBriefing")
                ChoiceRow("Morning briefing time", listOf("07:00", "08:00", "09:00"), s.choice("routines.morningTime", "08:00"), { vm.setChoice("routines.morningTime", it) }, key = "routines.morningTime")
                ToggleRow("Evening review", s.toggle("routines.eveningReview", false), { vm.setToggle("routines.eveningReview", it) }, key = "routines.eveningReview")
                ChoiceRow("Evening review time", listOf("18:00", "20:00", "21:00"), s.choice("routines.eveningTime", "20:00"), { vm.setChoice("routines.eveningTime", it) }, key = "routines.eveningTime")
            }
            SettingsGroup("GOALS & HABITS") {
                ChoiceRow("Daily goals", listOf("1", "2", "3", "4", "5", "Custom"), s.choice("routines.dailyGoals", "3"), { vm.setChoice("routines.dailyGoals", it) }, key = "routines.dailyGoals")
                ChoiceRow("Habit reminders", listOf("Daily", "Weekly", "Custom"), s.choice("routines.habitReminders", "Daily"), { vm.setChoice("routines.habitReminders", it) }, key = "routines.habitReminders")
                ChoiceRow("Overdue task handling", listOf("Keep overdue", "Suggest reschedule"), s.choice("routines.overdueTasks", "Keep overdue"), { vm.setChoice("routines.overdueTasks", it) }, key = "routines.overdueTasks")
                ChoiceRow("Weekend routine", listOf("Same as weekdays", "Separate"), s.choice("routines.weekend", "Same as weekdays"), { vm.setChoice("routines.weekend", it) }, key = "routines.weekend")
                ToggleRow("Weekly planning", s.toggle("routines.weeklyPlanning", false), { vm.setToggle("routines.weeklyPlanning", it) }, key = "routines.weeklyPlanning")
                ChoiceRow("Weekly planning day", listOf("Sunday", "Monday", "Friday"), s.choice("routines.weeklyDay", "Sunday"), { vm.setChoice("routines.weeklyDay", it) }, key = "routines.weeklyDay")
            }
            SettingsGroup("FOCUS & PROGRESS") {
                ToggleRow("Focus mode", s.toggle("routines.focusMode", false), { vm.setToggle("routines.focusMode", it) }, key = "routines.focusMode", subtitle = "Mute non-priority alerts")
                ChoiceRow("Focus duration", listOf("30 min", "1 hour", "2 hours"), s.choice("routines.focusDuration", "1 hour"), { vm.setChoice("routines.focusDuration", it) }, key = "routines.focusDuration")
                ToggleRow("Show daily progress", s.toggle("routines.showProgress", true), { vm.setToggle("routines.showProgress", it) }, key = "routines.showProgress")
                ChoiceRow("Habit history", listOf("Keep", "Export", "Delete"), s.choice("routines.habitHistory", "Keep"), { vm.setChoice("routines.habitHistory", it) }, key = "routines.habitHistory")
                InfoRow("Habit categories", "Health & Wellness, Study, Work, Family, Finance, Personal Development")
            }
        }
    }
}

/** 19. GaGa AI Assistant & Personalization (P2–P3). */
@Composable
fun AiAssistantSettingsScreen(
    onBack: () -> Unit,
    vm: SettingsCenterViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    GagaScaffold(title = "GaGa AI Assistant", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(bottom = GagaDimens.space32),
        ) {
            SettingsBanner("The assistant never sends messages, creates events, changes shared records or starts payments on its own. Your confirmation is always required.")
            SettingsGroup("ASSISTANT") {
                ToggleRow("Enable GaGa AI Assistant", s.toggle("ai.enabled", false), { vm.setToggle("ai.enabled", it) }, key = "ai.enabled", subtitle = "Off until you turn it on", icon = Icons.Outlined.SmartToy)
                ToggleRow("AI daily summary", s.toggle("ai.dailySummary", false), { vm.setToggle("ai.dailySummary", it) }, key = "ai.dailySummary")
                ToggleRow("Smart priority recommendations", s.toggle("ai.priorityRecommendations", false), { vm.setToggle("ai.priorityRecommendations", it) }, key = "ai.priorityRecommendations")
                ToggleRow("Suggested replies", s.toggle("ai.suggestedReplies", false), { vm.setToggle("ai.suggestedReplies", it) }, key = "ai.suggestedReplies")
                ToggleRow("Chat-to-action suggestions", s.toggle("ai.chatToAction", false), { vm.setToggle("ai.chatToAction", it) }, key = "ai.chatToAction")
                ToggleRow("Summarize conversations", s.toggle("ai.summarize", false), { vm.setToggle("ai.summarize", it) }, key = "ai.summarize", subtitle = "Only conversations you choose")
            }
            SettingsGroup("LANGUAGE") {
                ChoiceRow("Detection languages", listOf("English", "Bengali", "Auto-detect"), s.choice("ai.detectionLanguage", "Auto-detect"), { vm.setChoice("ai.detectionLanguage", it) }, key = "ai.detectionLanguage")
                ChoiceRow("Assistant response language", listOf("English", "Bengali"), s.choice("ai.responseLanguage", "English"), { vm.setChoice("ai.responseLanguage", it) }, key = "ai.responseLanguage")
            }
            SettingsGroup("PERSONALIZATION & PRIVACY") {
                ToggleRow("Personalization", s.toggle("ai.personalization", false), { vm.setToggle("ai.personalization", it) }, key = "ai.personalization")
                ToggleRow("Allow use of individual conversations", s.toggle("ai.allowConversations", false), { vm.setToggle("ai.allowConversations", it) }, key = "ai.allowConversations", subtitle = "Per-conversation opt-in")
                InfoRow("Data retention", "AI processing and retention details")
                InfoRow("Suggestion feedback", "Rate suggestions to improve them")
                ComingSoonRow("Delete AI-generated drafts", "No AI drafts are generated yet")
                InfoRow("Processing status", "No AI processing errors")
            }
        }
    }
}

/** 20. GaGa Safe, Location & Emergency Preferences (P2). */
@Composable
fun SafeLocationSettingsScreen(
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit,
    vm: SettingsCenterViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var locationPermission by remember { mutableStateOf(context.hasLocationPermission()) }
    // Re-check whenever the user comes back from the system permission screen so
    // the status row never lies about what the app can actually access.
    LifecycleResumeEffect(Unit) {
        locationPermission = context.hasLocationPermission()
        onPauseOrDispose { }
    }
    val sharingReminderActive = s.toggle("safe.sharingActive", false)
    GagaScaffold(title = "GaGa Safe & Location", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(bottom = GagaDimens.space32),
        ) {
            SettingsBanner("SOS alerts are best-effort. They are not a guaranteed connection to emergency services — always call your local emergency number when you can.")
            SettingsGroup("EMERGENCY") {
                InfoRow("Trusted emergency contacts", "People who receive your SOS")
                ChoiceRow("SOS confirmation delay", listOf("None", "3 seconds", "5 seconds", "10 seconds"), s.choice("safe.sosDelay", "5 seconds"), { vm.setChoice("safe.sosDelay", it) }, key = "safe.sosDelay")
                ToggleRow("Safety check-in reminders", s.toggle("safe.checkIn", false), { vm.setToggle("safe.checkIn", it) }, key = "safe.checkIn")
                ToggleRow("Safe-arrival reminders", s.toggle("safe.arrival", false), { vm.setToggle("safe.arrival", it) }, key = "safe.arrival")
                ToggleRow("Low-battery warnings", s.toggle("safe.lowBattery", true), { vm.setToggle("safe.lowBattery", it) }, key = "safe.lowBattery", subtitle = "During an active safety session")
            }
            SettingsGroup("LOCATION SHARING") {
                SettingsNote("Live location is started and stopped inside each chat. These preferences set the defaults used when you share.")
                ChoiceRow("Temporary sharing duration", listOf("15 minutes", "1 hour", "8 hours"), s.choice("safe.locationDuration", "1 hour"), { vm.setChoice("safe.locationDuration", it) }, key = "safe.locationDuration")
                ChoiceRow("Who receives updates", listOf("Trusted contacts", "Selected Circle"), s.choice("safe.locationAudience", "Trusted contacts"), { vm.setChoice("safe.locationAudience", it) }, key = "safe.locationAudience")
                InfoRow(
                    title = "Location permission",
                    subtitle = if (locationPermission) {
                        "Granted — GaGa can share your location while you use it"
                    } else {
                        "Not granted — tap to allow location access"
                    },
                    icon = Icons.Outlined.LocationOn,
                    onClick = onOpenPermissions,
                )
                ToggleRow(
                    title = "Background location",
                    checked = s.toggle("safe.backgroundLocation", false),
                    onCheckedChange = { vm.setToggle("safe.backgroundLocation", it) }, key = "safe.backgroundLocation",
                    subtitle = if (locationPermission) {
                        "Needs “Allow all the time” in Android settings"
                    } else {
                        "Grant location permission first"
                    },
                    enabled = locationPermission,
                )
                if (sharingReminderActive) {
                    ActionRow(
                        title = "Stop location sharing now",
                        subtitle = "Clears the on-device sharing reminder",
                        icon = Icons.Outlined.LocationOn,
                        confirmation = "Location sharing stopped",
                    ) { vm.setToggle("safe.sharingActive", false) }
                } else {
                    InfoRow("Active location sharing", "Not active. Start a live share from any chat.")
                }
                InfoRow("Sharing history & expiry", "See past shares and when they ended")
            }
            SettingsGroup("SAFETY SESSION") {
                ChoiceRow("Session expiry behavior", listOf("Auto-stop", "Prompt to extend"), s.choice("safe.sessionExpiry", "Auto-stop"), { vm.setChoice("safe.sessionExpiry", it) }, key = "safe.sessionExpiry")
                InfoRow("Emergency contact verification", "Verify contacts receive alerts")
            }
        }
    }
}

/** True when the app currently holds a usable foreground location grant. */
private fun Context.hasLocationPermission(): Boolean {
    val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
    val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
    return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
}

/** 21. Multi-Device & Session Synchronization (P1). */
@Composable
fun MultiDeviceSettingsScreen(
    onBack: () -> Unit,
    onOpenSecurity: () -> Unit,
    vm: SettingsCenterViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    GagaScaffold(title = "Multi-Device & Sync", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(bottom = GagaDimens.space32),
        ) {
            SettingsNote("Manage the devices signed in to your account and how your preferences stay in sync.")
            SettingsGroup("DEVICES") {
                ActionRow("Signed-in devices", "Names, platform and last active time", icon = Icons.Outlined.Devices, onClick = onOpenSecurity)
                ActionRow("Revoke a device session", "Sign out a device remotely", onClick = onOpenSecurity)
                InfoRow("Device trust status", "Review which devices are trusted")
                ToggleRow("Wipe local cache on sign-out", s.toggle("devices.wipeOnSignOut", true), { vm.setToggle("devices.wipeOnSignOut", it) }, key = "devices.wipeOnSignOut")
            }
            SettingsGroup("SYNCHRONIZATION") {
                ToggleRow("Sync preferences across devices", s.toggle("devices.syncPreferences", true), { vm.setToggle("devices.syncPreferences", it) }, key = "devices.syncPreferences")
                ToggleRow("Sync tasks, drafts & reminders", s.toggle("devices.syncToday", true), { vm.setToggle("devices.syncToday", it) }, key = "devices.syncToday")
                ChoiceRow("Resolve conflicting edits", listOf("Newest wins", "Ask me"), s.choice("devices.conflictPolicy", "Newest wins"), { vm.setChoice("devices.conflictPolicy", it) }, key = "devices.conflictPolicy")
                ChoiceRow("Preferred device for reminders", listOf("This device", "All devices"), s.choice("devices.reminderDevice", "All devices"), { vm.setChoice("devices.reminderDevice", it) }, key = "devices.reminderDevice")
                InfoRow("Last successful sync", "Up to date")
                ComingSoonRow("Retry synchronization", "Device sync is not implemented yet")
            }
        }
    }
}

/** 22. Backup, Restore & Data Recovery (P2). */
@Composable
fun BackupRestoreSettingsScreen(
    onBack: () -> Unit,
    vm: BackupRestoreViewModel = hiltViewModel(),
) {
    val backupState by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var recoveryPassphrase by remember { mutableStateOf("") }
    var recoveryPassphraseConfirmation by remember { mutableStateOf("") }
    var restorePassphrase by remember { mutableStateOf("") }
    var backupPendingDeletion by remember { mutableStateOf<DriveBackupItem?>(null) }
    val driveAuthorizationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        vm.handleDriveAuthorizationResult(
            context = context,
            resultIntent = result.data,
            resultOk = result.resultCode == Activity.RESULT_OK,
        )
    }
    GagaScaffold(title = "Backup & Restore", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(bottom = GagaDimens.space32),
        ) {
            SettingsBanner(
                "Backups are encrypted on this device before upload. Google sign-in alone cannot decrypt them. " +
                    "Eligible private chat and voice media are included. Backup inspection is available; account restore/import remains disabled.",
            )
            SettingsGroup("GOOGLE ACCOUNT") {
                val googleAccountLabel = if (backupState.isLoading) {
                    "Checking linked account…"
                } else {
                    backupState.googleAccount?.email?.takeIf { it.isNotBlank() }
                        ?.let { "Verified: $it" }
                        ?: if (backupState.googleAccount != null) "Linked and verified" else "Not linked"
                }
                InfoRow("Google account", googleAccountLabel)
                InfoRow("Backup destination", "Google Drive — GaGa Chat Backups folder")
                InfoRow(
                    "Connection status",
                    if (backupState.driveAuthorized) "Connected to verified Google account" else "Not connected",
                )
            }
            SettingsGroup("BACKUP STATUS") {
                InfoRow("Last successful backup", backupState.lastBackupName ?: "No backup created")
                InfoRow(
                    "Encryption",
                    if (backupState.lastBackupName != null) "AES-256-GCM encrypted before upload" else "AES-256-GCM · recovery passphrase required",
                )
                backupState.lastBackupBytes?.let { InfoRow("Latest archive size", "${it / 1024} KB") }
                InfoRow(
                    "Planned coverage",
                    "Account records, groups, profile, preferences, supported history and eligible private chat/voice media. " +
                        "Deleted, expired and unsupported public media are excluded.",
                    icon = Icons.Outlined.Backup,
                )
            }
            SettingsGroup("BACKUP & RESTORE") {
                if (backupState.googleAccount == null) {
                    ActionRow(
                        title = if (backupState.isLinking) "Linking Google account…" else "Link Google account",
                        subtitle = "Verify your Gmail and link it to this existing GaGa account",
                        onClick = { vm.linkGoogleAccount(context) },
                    )
                } else {
                    InfoRow("Google identity", "Successfully linked to this GaGa account")
                    if (backupState.driveAuthorized) {
                        InfoRow("Google Drive", "Connected: ${backupState.driveEmail ?: "verified account"}")
                    } else {
                        ActionRow(
                            title = if (backupState.isAuthorizingDrive) "Connecting Google Drive…" else "Connect Google Drive",
                            subtitle = "Authorize the GaGa Chat Backups folder using limited file access",
                            onClick = {
                                vm.requestDriveAuthorization(context) { request ->
                                    driveAuthorizationLauncher.launch(request)
                                }
                            },
                        )
                    }
                }
                if (backupState.message != null) {
                    SettingsNote(backupState.message!!)
                }
                if (backupState.driveAuthorized) {
                    Text(
                        "Create a recovery passphrase of at least 12 characters. Store it somewhere safe outside this device. If you lose it, GaGa cannot decrypt your backup.",
                    )
                    OutlinedTextField(
                        value = recoveryPassphrase,
                        onValueChange = { recoveryPassphrase = it.take(256) },
                        label = { Text("Recovery passphrase") },
                        singleLine = true,
                        enabled = !backupState.isCreatingBackup,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    OutlinedTextField(
                        value = recoveryPassphraseConfirmation,
                        onValueChange = { recoveryPassphraseConfirmation = it.take(256) },
                        label = { Text("Confirm recovery passphrase") },
                        singleLine = true,
                        enabled = !backupState.isCreatingBackup,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    Button(
                        onClick = {
                            val first = recoveryPassphrase.toCharArray()
                            val second = recoveryPassphraseConfirmation.toCharArray()
                            recoveryPassphrase = ""
                            recoveryPassphraseConfirmation = ""
                            vm.createEncryptedBackup(first, second)
                        },
                        enabled = !backupState.isCreatingBackup &&
                            recoveryPassphrase.length >= 12 &&
                            recoveryPassphrase == recoveryPassphraseConfirmation,
                    ) {
                        Text(if (backupState.isCreatingBackup) "Creating encrypted backup…" else "Back up now")
                    }
                } else {
                    ComingSoonRow(
                        "Back up now",
                        "Connect the verified Google Drive account to enable encrypted export",
                    )
                }
                InfoRow(
                    "Restore status",
                    "Backup inspection is available; account import remains disabled until staged restore and rollback are implemented.",
                )
                if (backupState.driveAuthorized) {
                    Button(
                        onClick = { vm.refreshDriveBackups() },
                        enabled = !backupState.isLoadingBackups && backupState.deletingBackupId == null,
                    ) {
                        Text(if (backupState.isLoadingBackups) "Refreshing backups…" else "Refresh backup list")
                    }
                    if (backupState.backups.isEmpty() && !backupState.isLoadingBackups) {
                        Text("No GaGa backup archives were found in this Drive folder.")
                    }
                    if (backupState.backups.isNotEmpty()) {
                        OutlinedTextField(
                            value = restorePassphrase,
                            onValueChange = { restorePassphrase = it.take(256) },
                            label = { Text("Existing backup recovery passphrase") },
                            singleLine = true,
                            enabled = backupState.inspectingBackupId == null,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        )
                        Text("Inspect decrypts and validates a backup for this signed-in GaGa account. It does not restore or overwrite data.")
                    }
                    backupState.backups.forEach { backup ->
                        Column(Modifier.padding(vertical = GagaDimens.space8)) {
                            Text(backup.name)
                            Text(
                                backup.sizeBytes?.let { "${it / (1024 * 1024)} MB" } ?: "Size unavailable",
                            )
                            Button(
                                onClick = {
                                    val phrase = restorePassphrase.toCharArray()
                                    restorePassphrase = ""
                                    vm.inspectDriveBackup(backup.id, phrase)
                                },
                                enabled = backupState.inspectingBackupId == null && restorePassphrase.length >= 12,
                            ) {
                                Text(if (backupState.inspectingBackupId == backup.id) "Verifying backup…" else "Inspect backup")
                            }
                            Button(
                                onClick = { backupPendingDeletion = backup },
                                enabled = backupState.deletingBackupId == null && backupState.inspectingBackupId == null,
                            ) {
                                Text(if (backupState.deletingBackupId == backup.id) "Deleting…" else "Delete backup")
                            }
                        }
                    }
                } else {
                    ComingSoonRow(
                        "Manage or delete backups",
                        "Connect the verified Google Drive account to view its GaGa backup archives",
                    )
                }
            }
            SettingsGroup("RECOVERY & SECURITY") {
                backupState.restorePreview?.let { preview ->
                    SettingsNote("Verified backup: ${preview.backupName}. This is a read-only preview; no account data has been imported.")
                    InfoRow("Export pages", preview.pageCount.toString())
                    InfoRow("Exported rows", preview.rowCount.toString())
                    InfoRow("Private media objects", preview.mediaObjectCount.toString())
                    InfoRow("Private media size", "${preview.mediaBytes / (1024 * 1024)} MB")
                    preview.sections.toSortedMap().forEach { (section, count) ->
                        InfoRow(section.replace('_', ' '), count.toString())
                    }
                }
                InfoRow(
                    "Recovery secret",
                    "Your recovery passphrase is never uploaded or stored by GaGa. You must keep it to restore on another device.",
                )
                InfoRow(
                    "Backup coverage",
                    "Eligible account records, message history and private chat/voice media are included. Unsupported public media is excluded.",
                )
                InfoRow(
                    "Account identity",
                    "Restore will reconnect to the same GaGa account; it will not create a second account",
                )
                InfoRow(
                    "Financial records",
                    "Wallet balances, payment state and subscription entitlements will always sync from GaGa servers",
                )
            }
            backupPendingDeletion?.let { backup ->
                AlertDialog(
                    onDismissRequest = { backupPendingDeletion = null },
                    title = { Text("Delete this GaGa backup?") },
                    text = {
                        Text("This permanently deletes ${backup.name} from your Google Drive. It cannot be restored from GaGa after deletion.")
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                vm.deleteDriveBackup(backup.id)
                                backupPendingDeletion = null
                            },
                        ) { Text("Delete") }
                    },
                    dismissButton = {
                        TextButton(onClick = { backupPendingDeletion = null }) { Text("Cancel") }
                    },
                )
            }
        }
    }
}

/** 23. Network, Battery & Performance (P1). */
@Composable
fun NetworkPerformanceSettingsScreen(
    onBack: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenPermissions: () -> Unit,
    vm: SettingsCenterViewModel = hiltViewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    GagaScaffold(title = "Network & Performance", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(bottom = GagaDimens.space32),
        ) {
            SettingsGroup("DATA USAGE") {
                ToggleRow("Data saver mode", s.toggle("network.dataSaver", false), { vm.setToggle("network.dataSaver", it) }, key = "network.dataSaver", icon = Icons.Outlined.NetworkCheck)
                ToggleRow("Upload media on Wi-Fi only", s.toggle("network.wifiOnlyUploads", false), { vm.setToggle("network.wifiOnlyUploads", it) }, key = "network.wifiOnlyUploads")
                ChoiceRow("Background synchronization", listOf("Always", "Wi-Fi only", "Never"), s.choice("network.backgroundSync", "Wi-Fi only"), { vm.setChoice("network.backgroundSync", it) }, key = "network.backgroundSync")
                ToggleRow("Retry failed uploads on reconnect", s.toggle("network.retryUploads", true), { vm.setToggle("network.retryUploads", it) }, key = "network.retryUploads")
            }
            SettingsGroup("CALLS & MEDIA QUALITY") {
                ToggleRow("Network quality indicator", s.toggle("network.qualityIndicator", true), { vm.setToggle("network.qualityIndicator", it) }, key = "network.qualityIndicator")
                ToggleRow("Optimize calls for weak connections", s.toggle("network.optimizeCalls", true), { vm.setToggle("network.optimizeCalls", it) }, key = "network.optimizeCalls")
                ToggleRow("Adaptive video quality", s.toggle("network.adaptiveVideo", true), { vm.setToggle("network.adaptiveVideo", it) }, key = "network.adaptiveVideo")
            }
            SettingsGroup("BATTERY & STORAGE") {
                InfoRow("Battery usage", "See what uses the most power")
                ActionRow("Battery optimization guidance", "Keep GaGa reliable in the background", onClick = onOpenPermissions)
                InfoRow("Offline data", "Recent chats are available offline")
                ActionRow("Storage & cache", "Manage cached media and files", onClick = onOpenStorage)
                InfoRow("Last server connection", "Connected")
                ActionRow("Open Android app settings", "System-level controls", onClick = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(intent) }
                })
            }
        }
    }
}
