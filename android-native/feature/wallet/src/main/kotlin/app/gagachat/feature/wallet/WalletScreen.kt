package app.gagachat.feature.wallet

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gagachat.core.model.CoinActivity
import app.gagachat.core.model.CoinActivityType
import app.gagachat.core.model.ProfileLink
import app.gagachat.core.model.Wallet
import app.gagachat.core.ui.component.GagaQrCode
import app.gagachat.core.ui.component.GagaScaffold
import app.gagachat.core.ui.component.MessengerActionCircle
import app.gagachat.core.ui.component.MessengerPillButton
import app.gagachat.core.ui.component.MessengerProgressCard
import app.gagachat.core.ui.component.MessengerRewardCard
import app.gagachat.core.ui.component.MessengerSectionCard
import app.gagachat.core.ui.share.GagaShare
import app.gagachat.core.ui.state.GagaStateHost
import app.gagachat.core.ui.state.ScreenState
import app.gagachat.core.ui.theme.GagaDimens
import app.gagachat.core.ui.theme.GagaGreen
import app.gagachat.core.ui.theme.GagaGreenDeep
import app.gagachat.core.ui.theme.GagaGreenContainer
import app.gagachat.core.ui.theme.MessengerTokens
import app.gagachat.core.ui.theme.WalletSetupStep
import app.gagachat.core.ui.theme.walletSetupProgress
import app.gagachat.core.ui.theme.walletSetupSteps
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/** Presentation-only description of an asset row, used by the detail sheet. */
private data class AssetInfo(
    val symbol: String,
    val title: String,
    val subtitle: String,
    val balance: String,
    val status: String,
    val body: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletScreen(
    onSendCoins: () -> Unit,
    onBack: () -> Unit,
    onActivity: () -> Unit = {},
    viewModel: WalletViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val message by viewModel.topUpMessage.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val hasMore by viewModel.hasMoreActivity.collectAsStateWithLifecycle()
    val loadingMore by viewModel.loadingMore.collectAsStateWithLifecycle()

    var filter by remember { mutableStateOf("All") }
    var query by rememberSaveable { mutableStateOf("") }
    var balanceHidden by rememberSaveable { mutableStateOf(false) }
    var currency by rememberSaveable { mutableStateOf(WalletCurrency.COINS) }
    var showReceive by remember { mutableStateOf(false) }
    var assetSheet by remember { mutableStateOf<AssetInfo?>(null) }
    var receipt by remember { mutableStateOf<CoinActivity?>(null) }
    var showSetup by remember { mutableStateOf(false) }

    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val accountId = (state as? ScreenState.Content)?.data?.wallet?.userId

    LaunchedEffect(accountId) {
        query = ""
        filter = "All"
        showReceive = false
        assetSheet = null
        receipt = null
    }

    GagaScaffold(
        title = "Wallet",
        subtitle = "Your global wallet",
        compactHeader = true,
        onBack = onBack,
        actions = {
            IconButton(onClick = viewModel::refresh) {
                Icon(Icons.Outlined.Refresh, "Refresh wallet")
            }
        },
    ) { padding ->
        GagaStateHost(
            state = state,
            modifier = Modifier.fillMaxSize().padding(padding),
            onRetry = viewModel::refresh,
            emptyIcon = Icons.Outlined.AccountBalanceWallet,
            emptyTitle = "Your wallet",
            emptyDescription = "Refresh to load your account.",
        ) { ui ->
            val wallet = ui.wallet
            val insights = ui.insights
            val visible = ui.activity
                .filter { entry ->
                    when (filter) {
                        "Sent" -> entry.type in listOf(CoinActivityType.SENT, CoinActivityType.SPEND)
                        "Received" -> entry.type in listOf(
                            CoinActivityType.RECEIVED,
                            CoinActivityType.TOPUP,
                            CoinActivityType.REWARD,
                            CoinActivityType.REFUND,
                        )
                        else -> true
                    }
                }
                .filter { entry ->
                    if (query.isBlank()) true else entry.searchable().contains(query.trim(), ignoreCase = true)
                }

            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = GagaDimens.space16,
                        end = GagaDimens.space16,
                        top = GagaDimens.space12,
                        bottom = GagaDimens.space32,
                    ),
                    verticalArrangement = Arrangement.spacedBy(GagaDimens.space16),
                ) {
                    item {
                        BalanceCard(
                            wallet,
                            hidden = balanceHidden,
                            onToggleVisibility = { balanceHidden = !balanceHidden },
                            currency = currency,
                            onSelectCurrency = { currency = it },
                        )
                    }

                    item {
                        QuickActions(
                            onSend = onSendCoins,
                            onReceive = { showReceive = true },
                            onAdd = { viewModel.topUp(0) },
                            showTopUp = WalletFeatureFlags.COIN_TOP_UP,
                        )
                    }

                    // "Account Setup n/3": a single, ordered next step instead of
                    // three competing calls to action. The checklist is derived
                    // from real account facts only (see walletSetupSteps).
                    val setupSteps = walletSetupSteps(
                        identityVerified = false,
                        hasFunds = wallet.coins > 0L || (wallet.usdBalance?.toBigDecimalOrNull()?.signum() ?: 0) > 0,
                        hasCard = false,
                        cardAvailable = WalletFeatureFlags.VIRTUAL_CARD,
                    )
                    item {
                        MessengerProgressCard(
                            step = walletSetupProgress(setupSteps),
                            total = setupSteps.size,
                            title = "Account setup",
                            subtitle = setupSteps.firstOrNull { it.current }?.title
                                ?: "Everything is set up",
                            onClick = { showSetup = true },
                        )
                    }

                    item {
                        MessengerRewardCard(
                            title = "Invite & earn",
                            subtitle = "Share GaGa with a friend and earn coins when they join.",
                            onClick = {
                                GagaShare.shareText(
                                    context = context,
                                    subject = "Join me on GaGa",
                                    text = "Join me on GaGa: ${GagaShare.WEB_BASE}",
                                    chooserTitle = "Invite a friend",
                                )
                            },
                        )
                    }

                    if (message != null) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = MaterialTheme.shapes.small,
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Outlined.Info,
                                        null,
                                        Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    Text(
                                        message.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }
                    }

                    item { InsightsCard(insights) }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(GagaDimens.space8)) {
                            SectionTitle("Assets", "Balances loaded from your account")
                            AssetRow(
                                "G", "GaGa Coins", "In-app coins", wallet.formatted, "Available",
                            ) {
                                assetSheet = AssetInfo(
                                    "G", "GaGa Coins", "In-app coins", wallet.formatted, "Available",
                                    "Your coin balance and activity are loaded from GaGa. Coins can be sent to another GaGa user. Buying, selling and cash redemption are not available.",
                                )
                            }
                            AssetRow(
                                "$", "US Dollar", "USD · Server balance", usdAmount(wallet.usdBalance), "Read only",
                            ) {
                                assetSheet = AssetInfo(
                                    "$", "US Dollar", "USD · Server balance", usdAmount(wallet.usdBalance), "Read only",
                                    "This is the USD record held in your GaGa account. It does not confirm bank custody or available withdrawal funds. Deposits, transfers and withdrawals are not connected.",
                                )
                            }
                            AssetRow(
                                "₮", "Tether", "USDT · Provider connection required", "Unavailable", "Not connected",
                            ) {
                                assetSheet = AssetInfo(
                                    "₮", "Tether", "USDT · Provider connection required", "Unavailable", "Not connected",
                                    "USDT deposits, withdrawals, custody and transfers are not enabled. A supported provider, permitted launch jurisdiction, network configuration and settlement controls must be completed before this asset can be used.",
                                )
                            }
                            AssetRow(
                                "$", "USD Coin", "USDC · Provider connection required", "Unavailable", "Not connected",
                            ) {
                                assetSheet = AssetInfo(
                                    "$", "USD Coin", "USDC · Provider connection required", "Unavailable", "Not connected",
                                    "USDC deposits, withdrawals, custody and transfers are not enabled. A supported provider, permitted launch jurisdiction, network configuration and settlement controls must be completed before this asset can be used.",
                                )
                            }
                        }
                    }

                    if (!WalletFeatureFlags.VIRTUAL_CARD) {
                        item {
                            MessengerSectionCard(
                                title = "Cards",
                                subtitle = "No cards available",
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = GagaDimens.space8),
                                    horizontalArrangement = Arrangement.spacedBy(GagaDimens.space12),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.size(44.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Outlined.CreditCard,
                                                null,
                                                Modifier.size(22.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Column(
                                        Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text("$0.00", fontWeight = FontWeight.SemiBold)
                                            SoonBadge()
                                        }
                                        Text(
                                            "Not available yet. A virtual debit card needs an issuing partner, identity verification and programme approval before it can be offered. No card is issued and no money moves.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
                            Column(
                                Modifier.padding(GagaDimens.space16),
                                verticalArrangement = Arrangement.spacedBy(GagaDimens.space6),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Outlined.Public,
                                        null,
                                        Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Text("Global payments", fontWeight = FontWeight.SemiBold)
                                }
                                Text(
                                    "Buy, sell, exchange and withdraw will become available after a supported provider is connected and your eligibility is verified.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    "Provider status: not connected",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(GagaDimens.space8)) {
                            SectionTitle(
                                "Coin activity",
                                "Newest first, from your coin ledger",
                                actionLabel = "See all",
                                onAction = onActivity,
                            )
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                                trailingIcon = {
                                    if (query.isNotEmpty()) {
                                        IconButton(onClick = { query = "" }) {
                                            Icon(Icons.Default.Close, "Clear search")
                                        }
                                    }
                                },
                                placeholder = { Text("Search activity") },
                                shape = MaterialTheme.shapes.small,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("All", "Sent", "Received").forEach { label ->
                                    FilterChip(
                                        selected = filter == label,
                                        onClick = { filter = label },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        }
                    }

                    if (visible.isEmpty()) {
                        item {
                            MessengerSectionCard(
                                title = if (query.isNotBlank()) "No matching activity" else "Recent transactions",
                                subtitle = if (query.isNotBlank()) {
                                    "Try a different name, note or amount."
                                } else {
                                    "Completed coin transactions appear here."
                                },
                            ) {
                                Column(
                                    Modifier.fillMaxWidth().padding(vertical = GagaDimens.space12),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(GagaDimens.space8),
                                ) {
                                    Icon(
                                        Icons.Outlined.History,
                                        null,
                                        Modifier.size(32.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        if (query.isNotBlank()) "Nothing matches this search"
                                        else if (filter == "All") "No transactions yet"
                                        else "No ${filter.lowercase()} transactions yet",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    } else {
                        val grouped = visible.groupBy { dayLabel(it.createdAt) }
                        grouped.forEach { (label, entries) ->
                            item(key = "header-$label") {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = GagaDimens.space4),
                                )
                            }
                            items(entries, key = { it.id }) { entry ->
                                TransactionRow(entry) { receipt = entry }
                            }
                        }

                        // Older history is fetched on demand. Only offered for the
                        // unfiltered view, where "more" is unambiguous.
                        if (hasMore && filter == "All" && query.isBlank()) {
                            item(key = "load-more") {
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    if (loadingMore) {
                                        CircularProgressIndicator(Modifier.size(28.dp))
                                    } else {
                                        OutlinedButton(onClick = viewModel::loadMoreActivity) {
                                            Text("Load older activity")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            "Balances are loaded from your account. GaGa Coins are separate from USD, USDT and USDC.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (showReceive) {
                ReceiveSheet(
                    userId = wallet.userId,
                    walletCode = wallet.walletCode,
                    onDismiss = { showReceive = false },
                    onCopy = { clipboard.setText(AnnotatedString(wallet.userId)) },
                    onShare = {
                        GagaShare.shareText(
                            context = context,
                            subject = "My GaGa account ID",
                            text = "Send GaGa Coins to my account ID: ${wallet.userId}\n\n" +
                                "Open GaGa: ${GagaShare.WEB_BASE}",
                            chooserTitle = "Share account ID",
                        )
                    },
                )
            }

            assetSheet?.let { info ->
                AssetDetailSheet(info = info, onDismiss = { assetSheet = null })
            }

            if (showSetup) {
                SetupChecklistSheet(
                    steps = walletSetupSteps(
                        identityVerified = false,
                        hasFunds = wallet.coins > 0L || (wallet.usdBalance?.toBigDecimalOrNull()?.signum() ?: 0) > 0,
                        hasCard = false,
                        cardAvailable = WalletFeatureFlags.VIRTUAL_CARD,
                    ),
                    onDismiss = { showSetup = false },
                    onContinue = {
                        showSetup = false
                        onSendCoins()
                    },
                )
            }
        }
    }

    receipt?.let { entry ->
        ReceiptDialog(
            entry = entry,
            onDismiss = { receipt = null },
            onCopy = { clipboard.setText(AnnotatedString(entry.id)) },
        )
    }
}

/**
 * "Finish setting up" checklist. Rows are read-only status lines: a completed
 * step shows a filled check, the current step is outlined, and later steps stay
 * muted so the user is never pointed two steps ahead. The single primary action
 * is [onContinue], which routes to the one screen that can advance the current
 * step.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SetupChecklistSheet(
    steps: List<WalletSetupStep>,
    onDismiss: () -> Unit,
    onContinue: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = GagaDimens.space20)
                .padding(bottom = GagaDimens.space24),
            verticalArrangement = Arrangement.spacedBy(GagaDimens.space12),
        ) {
            Text(
                text = "Finish setting up",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Complete these steps to unlock sending, receiving and cards.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            steps.forEach { step ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(GagaDimens.space12),
                ) {
                    Icon(
                        imageVector = when {
                            step.completed -> Icons.Filled.CheckCircle
                            step.current -> Icons.Outlined.RadioButtonUnchecked
                            else -> Icons.Outlined.Circle
                        },
                        contentDescription = when {
                            step.completed -> "Completed"
                            step.current -> "Next step"
                            else -> "Not started"
                        },
                        tint = when {
                            step.completed -> MaterialTheme.colorScheme.primary
                            step.current -> MaterialTheme.colorScheme.onSurface
                            else -> MaterialTheme.colorScheme.outline
                        },
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = step.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (step.current) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (step.completed || step.current) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            text = step.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(GagaDimens.space4))
            MessengerPillButton(
                text = "Continue",
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun CoinActivity.searchable(): String = buildString {
    append(activityTitle(this@searchable))
    append(' ')
    append(amount)
    append(' ')
    append(id)
    if (!note.isNullOrBlank()) { append(' '); append(note) }
    if (!counterpartyName.isNullOrBlank()) { append(' '); append(counterpartyName) }
    if (!counterpartyId.isNullOrBlank()) { append(' '); append(counterpartyId) }
}

private fun usdAmount(value: String?): String =
    value?.toBigDecimalOrNull()?.let { "$" + it.toPlainString() } ?: "Unavailable"

@Composable
private fun SectionTitle(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun QuickActions(
    onSend: () -> Unit,
    onReceive: () -> Unit,
    onAdd: () -> Unit,
    showTopUp: Boolean,
) {
    // Four gradient circles on a floating card, matching the reference wallet
    // layout. Labels stay GaGa's real capabilities (no fake "Swap"/"QR Pay"
    // affordance that has no backend).
    MessengerSectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top,
        ) {
            MessengerActionCircle(
                icon = Icons.Outlined.ArrowDownward,
                label = "Receive",
                gradientIndex = 0,
                onClick = onReceive,
            )
            MessengerActionCircle(
                icon = Icons.AutoMirrored.Filled.Send,
                label = "Send",
                gradientIndex = 1,
                onClick = onSend,
            )
            if (showTopUp) {
                MessengerActionCircle(
                    icon = Icons.Default.Add,
                    label = "Top up",
                    gradientIndex = 2,
                    onClick = onAdd,
                )
            }
        }
    }
}

/** Small, honest "Soon" chip. Used only where the feature genuinely is not live. */
@Composable
private fun SoonBadge() {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            "Soon",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun InsightsCard(insights: WalletInsights) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            Modifier.fillMaxWidth().padding(GagaDimens.space16),
            verticalArrangement = Arrangement.spacedBy(GagaDimens.space12),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("This month", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (insights.hasData) "${insights.monthCount} transactions · ${insights.lifetimeCount} lifetime"
                        else "No activity yet this month",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.Outlined.Insights, null, tint = MaterialTheme.colorScheme.primary)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8)) {
                InsightStat("Received", "+${insights.receivedThisMonth}", Modifier.weight(1f))
                InsightStat("Sent", "−${insights.sentThisMonth}", Modifier.weight(1f))
                InsightStat(
                    "Net",
                    (if (insights.netThisMonth >= 0) "+" else "−") + kotlin.math.abs(insights.netThisMonth),
                    Modifier.weight(1f),
                    highlight = true,
                )
            }
            if (insights.largestIncoming > 0) {
                Text(
                    "Largest incoming this month: ${insights.largestIncoming} coins",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun InsightStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = if (highlight) GagaGreenContainer else MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(GagaDimens.space12), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReceiveSheet(
    userId: String,
    walletCode: String,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = GagaDimens.space24).padding(bottom = GagaDimens.space32),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(GagaDimens.space16),
        ) {
            Text("Receive coins", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Scan or share your GaGa account ID. This receives in-app coins only — it is not a blockchain deposit address.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            GagaQrCode(content = userId, size = 220.dp)
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant) {
                Text(
                    userId,
                    Modifier.fillMaxWidth().padding(GagaDimens.space12),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
            Text(
                "$walletCode · Coin wallet",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GagaDimens.space8)) {
                OutlinedButton(onClick = onCopy, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy")
                }
                Button(onClick = onShare, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Share, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssetDetailSheet(info: AssetInfo, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = GagaDimens.space24).padding(bottom = GagaDimens.space32),
            verticalArrangement = Arrangement.spacedBy(GagaDimens.space12),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(44.dp).clip(MaterialTheme.shapes.small).background(GagaGreenContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(info.symbol, fontWeight = FontWeight.Bold, color = GagaGreen)
                }
                Column {
                    Text(info.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        info.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(info.balance, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                // A status badge, not a control: rendered as a plain pill so it
                // never advertises a tap target that does nothing.
                Surface(
                    shape = RoundedCornerShape(50),
                    color = GagaGreenContainer,
                    contentColor = GagaGreen,
                ) {
                    Text(
                        info.status,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Text(info.body, style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Got it") }
        }
    }
}

@Composable
internal fun ReceiptDialog(entry: CoinActivity, onDismiss: () -> Unit, onCopy: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(activityTitle(entry)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${entry.amount} GaGa Coins", style = MaterialTheme.typography.headlineSmall)
                Text("Recorded in your coin ledger")
                entry.counterpartyName?.takeIf { it.isNotBlank() }?.let {
                    Text("Counterparty: $it")
                }
                if (entry.createdAt > 0) {
                    Text(DateFormat.getDateTimeInstance().format(Date(entry.createdAt)))
                }
                entry.note?.takeIf { it.isNotBlank() }?.let { Text(it) }
                Text("Reference\n${entry.id}", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = { TextButton(onClick = onCopy) { Text("Copy reference") } },
    )
}

internal fun dayLabel(ms: Long): String {
    if (ms <= 0) return "Date unavailable"
    val cal = Calendar.getInstance().apply { timeInMillis = ms }
    val today = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    fun sameDay(a: Calendar, b: Calendar) =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    return when {
        sameDay(cal, today) -> "Today"
        sameDay(cal, yesterday) -> "Yesterday"
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))
    }
}

/** Which balance the hero card is showing. Both values are server-authoritative. */
internal enum class WalletCurrency { COINS, USD }

@Composable
internal fun BalanceCard(
    wallet: Wallet,
    hidden: Boolean = false,
    onToggleVisibility: (() -> Unit)? = null,
    currency: WalletCurrency = WalletCurrency.COINS,
    onSelectCurrency: ((WalletCurrency) -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(MessengerTokens.cardRadiusDp.dp))
            .background(Brush.linearGradient(listOf(GagaGreen, GagaGreenDeep)))
            .padding(GagaDimens.space24),
        verticalArrangement = Arrangement.spacedBy(GagaDimens.space4),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (currency == WalletCurrency.USD) "Total balance (USD)" else "Total balance (coins)",
                color = Color.White.copy(alpha = .85f),
                style = MaterialTheme.typography.labelLarge,
            )
            if (onToggleVisibility != null) {
                IconButton(onClick = onToggleVisibility, modifier = Modifier.size(32.dp)) {
                    Icon(
                        if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        if (hidden) "Show balance" else "Hide balance",
                        tint = Color.White,
                    )
                }
            } else {
                Icon(Icons.Outlined.AccountBalanceWallet, null, tint = Color.White)
            }
        }
        Text(
            when {
                hidden -> "\u2022\u2022\u2022\u2022 \u2022\u2022\u2022\u2022"
                currency == WalletCurrency.USD -> usdAmount(wallet.usdBalance)
                else -> wallet.formatted
            },
            color = Color.White,
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            if (currency == WalletCurrency.USD) "USD record on your account" else "In-app balance",
            color = Color.White.copy(alpha = .85f),
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(GagaDimens.space12))
        if (onSelectCurrency != null) {
            Row(
                Modifier.clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = .15f))
                    .padding(4.dp),
            ) {
                listOf(WalletCurrency.COINS to "GaGa Coins", WalletCurrency.USD to "USD").forEach { (option, label) ->
                    val selected = option == currency
                    Text(
                        label,
                        color = if (selected) GagaGreenDeep else Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) Color.White else Color.Transparent)
                            .clickable { onSelectCurrency(option) }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
        }
        HorizontalDivider(color = Color.White.copy(alpha = .2f), modifier = Modifier.padding(vertical = 4.dp))
        Text("${wallet.walletCode} \u00b7 Coin wallet", color = Color.White, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun AssetRow(
    symbol: String,
    title: String,
    subtitle: String,
    balance: String,
    status: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(40.dp).clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(symbol, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(1f)) {
                Text(balance, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun activityTitle(entry: CoinActivity): String {
    // The ledger only carries a counterparty id; when the profile lookup
    // resolved a human label we show it, otherwise we keep the neutral label
    // rather than inventing a name.
    val who = entry.counterpartyName?.takeIf { it.isNotBlank() }
    return when (entry.type) {
        CoinActivityType.SENT -> who?.let { "Sent to $it" } ?: "Sent coins"
        CoinActivityType.RECEIVED -> who?.let { "Received from $it" } ?: "Received coins"
        CoinActivityType.SPEND -> "Coin purchase"
        CoinActivityType.TOPUP -> "Coin top-up"
        CoinActivityType.REWARD -> "Reward"
        CoinActivityType.REFUND -> "Refund"
        CoinActivityType.CONVERT -> "Conversion"
        CoinActivityType.ADJUST -> "Adjustment"
    }
}

@Composable
internal fun TransactionRow(entry: CoinActivity, onClick: () -> Unit) {
    val outgoing = entry.type in listOf(CoinActivityType.SENT, CoinActivityType.SPEND)
    val incoming = entry.type in listOf(
        CoinActivityType.RECEIVED,
        CoinActivityType.TOPUP,
        CoinActivityType.REWARD,
        CoinActivityType.REFUND,
    )
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (outgoing) Icons.Outlined.ArrowUpward else if (incoming) Icons.Outlined.ArrowDownward else Icons.Outlined.SwapHoriz,
                null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(activityTitle(entry), fontWeight = FontWeight.Medium)
            Text(
                buildString {
                    append(
                        if (entry.createdAt > 0) {
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                .format(Date(entry.createdAt))
                        } else {
                            "Date unavailable"
                        },
                    )
                    entry.note?.takeIf { it.isNotBlank() }?.let { append(" \u00b7 "); append(it) }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            "${if (outgoing) "−" else if (incoming) "+" else ""}${entry.amount}",
            fontWeight = FontWeight.SemiBold,
        )
    }
}
