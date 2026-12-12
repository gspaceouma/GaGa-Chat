package app.gagachat.feature.people

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gagachat.core.model.FriendRequest
import app.gagachat.core.model.User
import app.gagachat.core.ui.component.GagaAvatar
import app.gagachat.core.ui.share.GagaShare
import app.gagachat.core.ui.component.GagaEmptyState
import app.gagachat.core.ui.component.GagaListRow
import app.gagachat.core.ui.component.GagaLoading
import app.gagachat.core.ui.component.GagaScaffold
import app.gagachat.core.ui.component.GagaSearchBar
import app.gagachat.core.ui.component.GagaSecondaryButton
import app.gagachat.core.ui.component.GagaSectionHeader
import app.gagachat.core.ui.component.GagaTextField
import app.gagachat.core.ui.state.GagaStateHost
import app.gagachat.core.ui.state.ScreenState
import app.gagachat.core.ui.theme.GagaDimens
import app.gagachat.core.ui.theme.GagaGreen
import app.gagachat.core.ui.theme.GagaGreenContainer
import kotlinx.coroutines.launch

/**
 * "Add Friends" (reference screenshot 173620). Mirrors the previous web app:
 * Search + Requests, QR scanning, shareable profile links and real directory
 * lookups. Suggestions and Nearby are intentionally not advertised until
 * privacy-safe backend functionality exists.
 */
@Composable
fun DiscoverScreen(
    onOpenProfile: (String) -> Unit,
    onBack: () -> Unit,
    onOpenAddByCode: () -> Unit = {},
    onOpenMyQr: () -> Unit = {},
    viewModel: DiscoverViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selectedContactName by remember { mutableStateOf<String?>(null) }
    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) {
            val name = runCatching {
                context.contentResolver.query(
                    uri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY), null, null, null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull()
            selectedContactName = name?.takeIf { it.isNotBlank() } ?: "this contact"
        }
    }
    LaunchedEffect(state.notice) {
        state.notice?.let { snackbarHostState.showSnackbar(it); viewModel.consumeNotice() }
    }

    fun copy(label: String, value: String, message: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    fun shareLink() {
        val link = state.profileLink
        if (link.isBlank()) {
            scope.launch { snackbarHostState.showSnackbar("Your profile link is unavailable. Sign in and retry.") }
            return
        }
        GagaShare.shareProfile(context, null, link, chooserTitle = "Share your GaGa profile")
    }

    val tabs = listOf("Find Friends", "Requests" + if (state.incoming.isNotEmpty()) " (${state.incoming.size})" else "")

    GagaScaffold(
        title = "Add Friends",
        onBack = onBack,
        snackbarHostState = snackbarHostState,
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = GagaDimens.space8) {
                tabs.forEachIndexed { index, label ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(label) },
                    )
                }
            }

            when (selectedTab) {
                0 -> SearchTab(
                    state = state,
                    onQueryChange = viewModel::onQueryChange,
                    onOpenMyQr = onOpenMyQr,
                    onOpenAddByCode = onOpenAddByCode,
                    onShare = ::shareLink,
                    onInviteContact = {
                        if (state.profileLink.isBlank()) {
                            scope.launch { snackbarHostState.showSnackbar("Sign in to share your profile link.") }
                        } else {
                            pickContact.launch(null)
                        }
                    },
                    onCopyLink = {
                        if (state.profileLink.isNotBlank()) copy("GaGa profile", state.profileLink, "Profile link copied")
                        else scope.launch { snackbarHostState.showSnackbar("Profile link unavailable.") }
                    },
                    onOpenProfile = onOpenProfile,
                    onAdd = viewModel::sendRequest,
                )
                else -> RequestsTab(
                    incoming = state.incoming,
                    onAccept = viewModel::accept,
                    onDecline = viewModel::decline,
                    onOpenProfile = onOpenProfile,
                    processingIds = state.processingIds,
                )
            }
        }
    }

    selectedContactName?.let { contact ->
        AlertDialog(
            onDismissRequest = { selectedContactName = null },
            title = { Text("Invite $contact?") },
            text = { Text("GaGa will open Android's share sheet with your profile link. Your contacts are not uploaded to GaGa.") },
            confirmButton = {
                TextButton(onClick = { selectedContactName = null; shareLink() }) { Text("Share invitation") }
            },
            dismissButton = {
                TextButton(onClick = { selectedContactName = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SearchTab(
    state: DiscoverUiState,
    onQueryChange: (String) -> Unit,
    onOpenMyQr: () -> Unit,
    onOpenAddByCode: () -> Unit,
    onShare: () -> Unit,
    onInviteContact: () -> Unit,
    onCopyLink: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onAdd: (User) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // QR action buttons ------------------------------------------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space12),
            horizontalArrangement = Arrangement.spacedBy(GagaDimens.space12),
        ) {
            QrAction(Icons.Outlined.QrCode2, "My QR", Modifier.weight(1f), onOpenMyQr)
            QrAction(Icons.Outlined.QrCodeScanner, "Scan QR", Modifier.weight(1f), onOpenAddByCode)
            QrAction(Icons.Outlined.Share, "Share", Modifier.weight(1f), onShare)
        }

        // Your Profile Link ------------------------------------------------
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = GagaDimens.space16)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(GagaDimens.space12),
        ) {
            Text(
                text = "Your Profile Link",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(GagaDimens.space4))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = state.profileLink.ifBlank { "https://gagachat.app/profile/…" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onCopyLink) {
                    Icon(
                        Icons.Outlined.ContentCopy,
                        contentDescription = "Copy profile link",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(GagaDimens.space12))

        GagaSearchBar(
            query = state.query,
            onQueryChange = onQueryChange,
            placeholder = "Search GaGa username or name",
        )

        GagaSecondaryButton(
            text = "Invite a Phone Contact",
            onClick = onInviteContact,
            leadingIcon = Icons.Outlined.PersonAdd,
            modifier = Modifier.fillMaxWidth().padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space8),
        )
        GagaSecondaryButton(
            text = "Find someone by QR or profile link",
            onClick = onOpenAddByCode,
            leadingIcon = Icons.Outlined.QrCodeScanner,
            modifier = Modifier.fillMaxWidth().padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space8),
        )
        Spacer(Modifier.height(GagaDimens.space8))

        // Results ----------------------------------------------------------
        when {
            state.query.trim().length < 2 -> GagaStateHost(
                state = ScreenState.Empty,
                emptyIcon = Icons.Outlined.Search,
                emptyTitle = "Search GaGa",
                emptyDescription = "Type at least 2 characters to find people.",
            ) { }

            state.isSearching -> GagaLoading()

            state.error != null -> GagaStateHost(
                state = ScreenState.Error(state.error.orEmpty(), retryable = true),
                onRetry = { onQueryChange(state.query) },
            ) { }

            state.results.isEmpty() && state.searched -> GagaStateHost(
                state = ScreenState.Empty,
                emptyIcon = Icons.Outlined.Search,
                emptyTitle = "No results",
                emptyDescription = "No one matched \"${state.query}\".",
            ) { }

            else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(state.results, key = { it.id }) { user ->
                    DiscoverRow(
                        user = user,
                        isFriend = state.friendIds.contains(user.id),
                        requested = state.sentIds.contains(user.id),
                        processing = user.id in state.processingIds,
                        onAdd = { onAdd(user) },
                        onClick = { onOpenProfile(user.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RequestsTab(
    incoming: List<FriendRequest>,
    onAccept: (FriendRequest) -> Unit,
    onDecline: (FriendRequest) -> Unit,
    onOpenProfile: (String) -> Unit,
    processingIds: Set<String> = emptySet(),
) {
    if (incoming.isEmpty()) {
        GagaEmptyState(
            icon = Icons.Outlined.PersonAdd,
            title = "No friend requests",
            description = "Requests people send you appear here.",
        )
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(incoming, key = { it.id }) { request ->
            GagaListRow(
                title = request.fromName ?: "Someone",
                subtitle = request.message ?: "wants to be your friend",
                avatar = { GagaAvatar(imageUrl = request.fromAvatar, name = request.fromName) },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onAccept(request) }, enabled = request.id !in processingIds) { Text("Accept") }
                        TextButton(onClick = { onDecline(request) }, enabled = request.id !in processingIds) { Text("Decline") }
                    }
                },
                onClick = { onOpenProfile(request.fromUserId) },
            )
        }
    }
}

@Composable
private fun QrAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(onClick = onClick)
            .padding(vertical = GagaDimens.space12),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(GagaDimens.space4))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DiscoverRow(
    user: User,
    isFriend: Boolean,
    requested: Boolean,
    processing: Boolean = false,
    onAdd: () -> Unit,
    onClick: () -> Unit,
) {
    GagaListRow(
        title = user.displayLabel,
        subtitle = user.username?.let { "@$it" } ?: user.bio,
        avatar = { GagaAvatar(imageUrl = user.avatar, name = user.displayLabel) },
        trailing = {
            when {
                isFriend -> Text("Friends", modifier = Modifier.padding(end = GagaDimens.space8))
                requested -> Icon(
                    Icons.Filled.Check,
                    contentDescription = "Requested",
                    modifier = Modifier.padding(end = GagaDimens.space8),
                )
                else -> TextButton(onClick = onAdd, enabled = !processing) {
                    Icon(Icons.Outlined.PersonAdd, contentDescription = null)
                    Text(if (processing) "Sending..." else "Add", modifier = Modifier.padding(start = GagaDimens.space4))
                }
            }
        },
        onClick = onClick,
    )
}

