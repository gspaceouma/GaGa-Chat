package app.gagachat.core.ui.theme

import androidx.compose.ui.graphics.Color
import app.gagachat.core.model.MessageStatus
import java.util.Locale

/**
 * Messenger-style interaction tokens.
 *
 * The reference design (GaGa 2.9.6 "Unified Chat, Media & Location") keeps the
 * existing GaGa palette but changes *shape and rhythm*: soft gradient canvases,
 * circular gradient quick-actions, glassy pill composers, floating cards with
 * 24dp radii, and small caption text under outgoing bubbles.
 *
 * Everything here is pure data so it can be unit-tested without a device and so
 * a palette change re-tints the whole language in one place.
 */
object MessengerTokens {

    /** Corner radius for floating cards (wallet, media review, sheets). */
    const val cardRadiusDp = 24

    /** Corner radius for the composer pill and chips. */
    const val pillRadiusDp = 26

    /** Diameter of a quick-action circle in the composer. */
    const val quickActionDp = 38

    /** Diameter of the wallet action circles. */
    const val walletActionDp = 56

    /** Height of the floating bottom navigation pill. */
    const val bottomNavHeightDp = 64

    /** Bubble corner radius; the tail side is [bubbleTailDp]. */
    const val bubbleRadiusDp = 20
    const val bubbleTailDp = 6

    /** Minimum gap between two bubble runs before the avatar is repeated. */
    const val runWindowMs = 5 * 60 * 1000L

    /**
     * Quick-action gradient stops, in composer order. Kept as ARGB so tests can
     * assert ordering without a Compose runtime.
     */
    val quickActionGradients: List<List<Color>> = listOf(
        listOf(Color(0xFF00C300), Color(0xFF00C300)), // attach / plus - GaGa brand
        listOf(Color(0xFF2E90FA), Color(0xFF1570EF)), // camera - ocean
        listOf(Color(0xFF9E77ED), Color(0xFF7A5AF8)), // photos - violet
        listOf(Color(0xFFEE46BC), Color(0xFFDD2590)), // video - plum
        listOf(Color(0xFF06AED4), Color(0xFF0E7090)), // voice - sky
    )

    /** Wallet action gradients: Receive, Send, QR Pay, Swap. */
    val walletActionGradients: List<List<Color>> = listOf(
        listOf(Color(0xFF00C300), Color(0xFF00C300)),
        listOf(Color(0xFF2E90FA), Color(0xFF1570EF)),
        listOf(Color(0xFF7A5AF8), Color(0xFF5925DC)),
        listOf(Color(0xFFF79009), Color(0xFFDC6803)),
    )

    /** Soft light-mode canvas used behind the message list. */
    val lightCanvas: List<Color> = listOf(
        Color(0xFFE8F1FF),
        Color(0xFFF1F2F1),
        Color(0xFFF6EDFF),
    )

    /** Dark-mode canvas: neutral charcoal, without a green cast. */
    val darkCanvas: List<Color> = listOf(
        Color(0xFF111111),
        Color(0xFF1A1A1A),
        Color(0xFF202020),
    )
}

/**
 * Human-readable delivery caption shown under an outgoing bubble.
 *
 * Messenger shows a single word under the newest outgoing message instead of a
 * tiny tick, which is far easier to read at a glance and works for TalkBack.
 */
fun messageStatusCaption(status: MessageStatus): String = when (status) {
    MessageStatus.SCHEDULED -> "Scheduled"
    MessageStatus.PENDING -> "Sending\u2026"
    MessageStatus.SENT -> "Sent"
    MessageStatus.DELIVERED -> "Delivered"
    MessageStatus.READ -> "Read"
    MessageStatus.FAILED -> "Not sent \u00b7 Tap to retry"
}

/** True when the caption should be tinted as a failure. */
fun messageStatusIsError(status: MessageStatus): Boolean = status == MessageStatus.FAILED

/**
 * One step of the wallet "Finish setting up" checklist.
 *
 * @param completed the step is done and shows a filled check.
 * @param current the step is the next action and is outlined.
 */
data class WalletSetupStep(
    val id: String,
    val title: String,
    val subtitle: String,
    val completed: Boolean,
    val current: Boolean,
)

/**
 * Builds the wallet setup checklist from real account facts only.
 *
 * The order is fixed (identity -> funds -> card) because each step is a
 * prerequisite for the next. A step is `current` only when every earlier step
 * is complete and it is not complete itself, so the UI can never point the user
 * at step 3 while step 1 is unfinished.
 */
fun walletSetupSteps(
    identityVerified: Boolean,
    hasFunds: Boolean,
    hasCard: Boolean,
    cardAvailable: Boolean,
): List<WalletSetupStep> {
    val raw = listOf(
        Triple("identity", "Verify your identity", "Complete verification in the KYC module") to identityVerified,
        Triple("funds", "Deposit funds", "Credit your wallet balance") to hasFunds,
        Triple(
            "card",
            "Issue your first card",
            if (cardAvailable) "Choose and issue a virtual card" else "Virtual cards are not available yet",
        ) to hasCard,
    )
    var blocked = false
    return raw.map { (meta, done) ->
        val current = !done && !blocked
        if (!done) blocked = true
        WalletSetupStep(
            id = meta.first,
            title = meta.second,
            subtitle = meta.third,
            completed = done,
            current = current,
        )
    }
}

/** 1-based index of the first incomplete step, or [steps] size when all are done. */
fun walletSetupProgress(steps: List<WalletSetupStep>): Int {
    val index = steps.indexOfFirst { !it.completed }
    return if (index < 0) steps.size else index + 1
}

/** "1/3" style label for the setup card. */
fun walletSetupLabel(steps: List<WalletSetupStep>): String =
    "${walletSetupProgress(steps)}/${steps.size}"

/**
 * Compact, honest size label for an attachment ("1.2 MB"). Uses decimal units
 * because that is what Android's share sheet and file managers show.
 */
fun formatAttachmentSize(bytes: Long): String {
    if (bytes <= 0) return "0 KB"
    val kb = bytes / 1000.0
    if (kb < 1000) return if (kb < 10) String.format(Locale.US, "%.1f KB", kb) else "${kb.toInt()} KB"
    val mb = kb / 1000.0
    return if (mb < 10) String.format(Locale.US, "%.1f MB", mb) else "${mb.toInt()} MB"
}
