package app.gagachat.feature.settings.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gagachat.core.ui.component.GagaDivider
import app.gagachat.core.ui.component.GagaScaffold
import app.gagachat.core.ui.component.GagaSectionHeader
import app.gagachat.core.ui.component.GagaSettingsRow
import app.gagachat.core.ui.i18n.GagaStrings
import app.gagachat.core.ui.i18n.LocalGagaStrings
import app.gagachat.core.ui.theme.GagaDimens
import app.gagachat.core.ui.theme.GagaTheme
import app.gagachat.feature.settings.navigation.SettingsRoutes

/**
 * One navigable settings destination. The hub is data-driven so the same list
 * powers both the grouped view and the search results, and so adding a category
 * is a one-line change (spec §1 — simple main page, advanced options in
 * submenus; §3 — 30 categories).
 */
private data class SettingsEntry(
    val section: String,
    val title: String,
    val subtitle: String?,
    val icon: ImageVector,
    val route: String,
    val soon: Boolean = false,
)

private fun settingsEntries(s: GagaStrings): List<SettingsEntry> = listOf(
    SettingsEntry(s.sectionPrivacySecurity, s.securityHubTitle, s.securityHubSubtitle, Icons.Outlined.Security, SettingsRoutes.SECURITY_HUB),
    SettingsEntry(s.sectionPrivacySecurity, s.privacyTitle, s.privacySubtitle, Icons.Outlined.Lock, SettingsRoutes.PRIVACY),
    SettingsEntry(s.sectionPrivacySecurity, s.securityTitle, s.securitySubtitle, Icons.Outlined.Security, SettingsRoutes.SECURITY),
    SettingsEntry(s.sectionPrivacySecurity, s.blockedUsersTitle, s.blockedUsersSubtitle, Icons.Filled.Block, SettingsRoutes.BLOCKED),
    SettingsEntry(s.sectionPrivacySecurity, s.antiSpamTitle, s.antiSpamSubtitle, Icons.Outlined.Shield, SettingsRoutes.TRUST),
    SettingsEntry(s.sectionPrivacySecurity, s.safeTitle, s.safeSubtitle, Icons.Outlined.LocationOn, SettingsRoutes.SAFE),

    SettingsEntry(s.sectionChatsNotifications, s.notificationsTitle, s.notificationsSubtitle, Icons.Outlined.Notifications, SettingsRoutes.NOTIFICATIONS),
    SettingsEntry(s.sectionChatsNotifications, s.chatsTitle, s.chatsSubtitle, Icons.AutoMirrored.Outlined.Chat, SettingsRoutes.CHATS),
    SettingsEntry(s.sectionChatsNotifications, s.callsTitle, s.callsSubtitle, Icons.Filled.Call, SettingsRoutes.CALLS),
    SettingsEntry(s.sectionChatsNotifications, s.searchDiscoveryTitle, s.searchDiscoverySubtitle, Icons.Outlined.Search, SettingsRoutes.SEARCH),


    SettingsEntry(s.sectionPeople, s.peopleContactsTitle, s.peopleContactsSubtitle, Icons.Outlined.People, SettingsRoutes.PEOPLE_CONTACTS),

    SettingsEntry(s.sectionDeviceData, s.appearanceTitle, s.appearanceSubtitle, Icons.Outlined.DarkMode, SettingsRoutes.APPEARANCE),
    SettingsEntry(s.sectionDeviceData, s.dataStorageTitle, s.dataStorageSubtitle, Icons.Outlined.Storage, SettingsRoutes.STORAGE),
    SettingsEntry(s.sectionDeviceData, s.networkTitle, s.networkSubtitle, Icons.Outlined.NetworkCheck, SettingsRoutes.NETWORK),
    SettingsEntry(s.sectionDeviceData, s.multiDeviceTitle, s.multiDeviceSubtitle, Icons.Outlined.Devices, SettingsRoutes.DEVICES),
    SettingsEntry(s.sectionDeviceData, s.backupTitle, s.backupSubtitle, Icons.Outlined.Backup, SettingsRoutes.BACKUP),
    SettingsEntry(s.sectionDeviceData, s.widgetsTitle, s.widgetsSubtitle, Icons.Outlined.Widgets, SettingsRoutes.WIDGETS),
    SettingsEntry(s.sectionDeviceData, s.languageTitle, s.languageSubtitle, Icons.Outlined.Language, SettingsRoutes.LANGUAGE),
    SettingsEntry(s.sectionDeviceData, s.accessibilityTitle, s.accessibilitySubtitle, Icons.Outlined.Accessibility, SettingsRoutes.ACCESSIBILITY),
    SettingsEntry(s.sectionDeviceData, s.appPermissionsTitle, s.appPermissionsSubtitle, Icons.Outlined.Apps, SettingsRoutes.PERMISSIONS),

    SettingsEntry(s.sectionHelpAbout, s.gettingStartedTitle, s.gettingStartedSubtitle, Icons.Outlined.AutoAwesome, SettingsRoutes.GETTING_STARTED),
    SettingsEntry(s.sectionHelpAbout, s.helpSupportTitle, s.helpSupportSubtitle, Icons.AutoMirrored.Outlined.HelpOutline, SettingsRoutes.HELP),
    SettingsEntry(s.sectionHelpAbout, s.troubleshootingTitle, s.troubleshootingSubtitle, Icons.Outlined.Build, SettingsRoutes.TROUBLESHOOT),
    SettingsEntry(s.sectionHelpAbout, s.aboutTitle, s.aboutSubtitle, Icons.Outlined.Info, SettingsRoutes.ABOUT),

    SettingsEntry(s.sectionComingSoon, s.businessTitle, s.businessSubtitle, Icons.Outlined.Business, SettingsRoutes.BUSINESS, soon = true),
    SettingsEntry(s.sectionComingSoon, s.premiumTitle, s.premiumSubtitle, Icons.Outlined.WorkspacePremium, SettingsRoutes.PREMIUM, soon = true),
    SettingsEntry(s.sectionComingSoon, s.deliveryTitle, s.deliverySubtitle, Icons.Outlined.LocalShipping, SettingsRoutes.DELIVERY, soon = true),
)

/**
 * Full settings hub (Master Spec §C; Settings Center V2.0). An account block, a
 * searchable list of the 30 categories grouped under a small number of menus,
 * and the destructive actions pinned to the bottom. Every row leads to a working
 * screen — features that are not implemented are grouped under "Coming soon" and
 * carry an explicit badge rather than a dead toggle.
 */
@Composable
fun SettingsRoute(
    onNavigateBack: () -> Unit,
    onOpenProfile: () -> Unit,
    onNavigate: (String) -> Unit,
    onSignedOut: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val strings = LocalGagaStrings.current
    val versionLabel = remember { appVersionLabel(context) }
    var query by remember { mutableStateOf("") }
    var showPlanned by remember { mutableStateOf(false) }

    LaunchedEffect(state.signedOut) {
        if (state.signedOut) onSignedOut()
    }

    val entries = remember(strings) { settingsEntries(strings) }
    val results = remember(query, entries) {
        if (query.isBlank()) {
            entries
        } else {
            entries.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.subtitle?.contains(query, ignoreCase = true) == true ||
                    it.section.contains(query, ignoreCase = true)
            }
        }
    }

    GagaScaffold(title = strings.settingsTitle, onBack = onNavigateBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            app.gagachat.core.ui.component.GagaSearchBar(
                query = query, onQueryChange = { query = it },
                placeholder = strings.settingsSearchPlaceholder,
            )

            if (query.isBlank()) {
                GagaSectionHeader(text = strings.sectionAccount)
                GagaSettingsRow(
                    title = state.displayName ?: strings.accountMyProfile,
                    subtitle = state.email ?: state.phone,
                    leadingIcon = Icons.Outlined.AccountCircle,
                    leadingIconTint = MaterialTheme.colorScheme.primary,
                    leadingIconContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    leadingContent = {
                        app.gagachat.core.ui.component.GagaAvatar(imageUrl = state.avatar, name = state.displayName, size = 36.dp)
                    },
                    onClick = onOpenProfile,
                )
                GagaDivider()
                GagaSettingsRow(
                    title = strings.accountEditProfile,
                    subtitle = strings.accountEditProfileSubtitle,
                    leadingIcon = Icons.Outlined.Edit,
                    leadingIconTint = MaterialTheme.colorScheme.primary,
                    leadingIconContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    onClick = { onNavigate(SettingsRoutes.EDIT_PROFILE) },
                )
                GagaDivider()

                results.filterNot { it.soon }.groupBy { it.section }.forEach { (section, sectionEntries) ->
                    GagaSectionHeader(text = section.uppercase())
                    sectionEntries.forEach { entry -> SettingsEntryRow(entry, strings, onNavigate) }
                }
                TextButton(
                    onClick = { showPlanned = !showPlanned },
                    modifier = Modifier.padding(horizontal = GagaDimens.space12),
                ) {
                    Text(if (showPlanned) strings.hidePlannedFeatures else strings.viewPlannedFeatures)
                }
                if (showPlanned) {
                    GagaSectionHeader(text = strings.sectionPlannedFeatures)
                    results.filter { it.soon }.forEach { entry -> SettingsEntryRow(entry, strings, onNavigate) }
                }
            } else {
                if (results.isEmpty()) {
                    Text(
                        text = strings.settingsNoMatch(query),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(GagaDimens.space16),
                    )
                } else {
                    GagaSectionHeader(text = strings.settingsResults(results.size))
                    results.forEach { entry -> SettingsEntryRow(entry, strings, onNavigate) }
                }
            }

            Spacer(Modifier.height(GagaDimens.space16))
            GagaSettingsRow(
                title = strings.signOut,
                leadingIcon = Icons.AutoMirrored.Outlined.Logout,
                leadingIconTint = MaterialTheme.colorScheme.error,
                onClick = viewModel::signOut,
            )
            GagaDivider()
            GagaSettingsRow(
                title = strings.deleteAccount,
                subtitle = strings.deleteAccountSubtitle,
                leadingIcon = Icons.Filled.DeleteForever,
                leadingIconTint = MaterialTheme.colorScheme.error,
                onClick = { onNavigate(SettingsRoutes.DELETE_ACCOUNT) },
            )
            Spacer(Modifier.height(GagaDimens.space48))
            Text(
                text = "GaGa Chat • $versionLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = GagaDimens.space16),
            )
        }
    }
}

@Composable
private fun SettingsEntryRow(entry: SettingsEntry, strings: GagaStrings, onNavigate: (String) -> Unit) {
    val accents = GagaTheme.accents
    val tint = when (entry.route) {
        SettingsRoutes.PRIVACY, SettingsRoutes.SECURITY -> accents.ocean
        SettingsRoutes.NOTIFICATIONS_INBOX -> accents.amber
        SettingsRoutes.ACCESSIBILITY -> accents.violet
        else -> accents.brand
    }
    GagaSettingsRow(
        title = entry.title,
        subtitle = entry.subtitle,
        leadingIcon = entry.icon,
        leadingIconTint = tint,
        leadingIconContainerColor = tint.copy(alpha = 0.12f),
        onClick = { onNavigate(entry.route) },
        trailing = if (entry.soon) {
            {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(GagaDimens.space8),
                ) {
                    Text(
                        text = strings.soonBadge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = GagaDimens.space8, vertical = GagaDimens.space2),
                    )
                }
            }
        } else {
            { Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight, "Open ${entry.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        },
    )
}

// Every leading icon is tinted from the shared accent ramp (GagaTheme.accents)
// so settings matches the rest of the app; destructive rows use colorScheme.error.
