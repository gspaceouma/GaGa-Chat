package app.gagachat.feature.chat.presentation.components

import app.gagachat.feature.chat.presentation.opensMediaViewer

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import android.provider.ContactsContract
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Poll
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gagachat.core.common.util.LinkDetector
import app.gagachat.core.model.LinkPreview
import app.gagachat.feature.chat.presentation.components.DealCardBubble
import app.gagachat.core.model.Message
import app.gagachat.core.model.mentionRanges
import app.gagachat.core.model.sharedContactAccountId
import app.gagachat.core.model.MessageStatus
import app.gagachat.core.model.MessageType
import app.gagachat.core.ui.component.GagaAvatar
import app.gagachat.core.ui.theme.GagaDimens
import app.gagachat.core.ui.theme.MessengerTokens
import app.gagachat.core.ui.theme.MediaLabelScrim
import app.gagachat.core.ui.theme.GagaGreen
import app.gagachat.core.ui.component.MessengerStatusCaption
import app.gagachat.core.ui.theme.GagaTheme
import app.gagachat.core.ui.theme.messageStatusCaption
import app.gagachat.core.ui.theme.messageStatusIsError
import app.gagachat.core.ui.theme.IncomingBubbleShape
import app.gagachat.core.ui.theme.OutgoingBubbleShape
import app.gagachat.core.ui.util.TimeFormat
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A single chat bubble. Renders every message type, an optional quoted reply, a
 * "Forwarded" marker, the reaction chips and the delivery/read tick. Long-press
 * opens the message action sheet (reply / react / edit / forward / delete).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageBubble(
    message: Message,
    isOutgoing: Boolean,
    currentUserId: String,
    repliedMessage: Message?,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: (Message) -> Unit = {},
    onRetry: () -> Unit,
    onMediaClick: (Message) -> Unit,
    onLongPress: (Message) -> Unit,
    onReactionClick: (Message, String) -> Unit,
    onReplyClick: (Message) -> Unit,
    onVotePoll: (Message, Int) -> Unit = { _, _ -> },
    onStopLiveLocation: (Message) -> Unit = {},
    onCallBack: (Boolean) -> Unit = {},
    linkPreview: LinkPreview? = null,
    onRequestLinkPreview: (String) -> Unit = {},
    /**
     * Peer avatar drawn beside an incoming bubble. Non-null only on the last
     * message of a consecutive run, so a burst from one sender shows the face
     * once instead of repeating it on every row.
     */
    leadingAvatarUrl: String? = null,
    /** Name used for the avatar's initials fallback. */
    senderName: String = "",
    /** Draw the peer avatar on this row, even when only the initials are available. */
    showLeadingAvatar: Boolean = leadingAvatarUrl != null,
    /** True when this message continues the previous sender's run. */
    grouped: Boolean = false,
    /**
     * Draw the Messenger-style word caption ("Delivered", "Sending…") under
     * this bubble instead of the tiny tick. Only the newest outgoing message
     * of the conversation sets this, so the status is stated once, in words,
     * where the eye already is.
     */
    showStatusCaption: Boolean = false,
    modifier: Modifier = Modifier,
    onLongPressAt: ((Message, Rect) -> Unit)? = null,
    onOpenContact: (Message) -> Unit = {},
    /** Briefly tint this bubble after a jump-to-message lands on it. */
    highlighted: Boolean = false,
    /** The signed-in user has bookmarked this message. */
    isStarred: Boolean = false,
    /** Cached speech-to-text transcript for this voice message, if any. */
    transcript: String? = null,
    /** True while this message's transcription request is in flight. */
    isTranscribing: Boolean = false,
    /** Last transcription failure for this message, if any. */
    transcriptError: String? = null,
    /** Asks for a transcript; only wired for voice messages. */
    onRequestTranscript: (Message) -> Unit = {},
) {
    var actionBounds by remember(message.localId) { mutableStateOf<Rect?>(null) }
    val bubbleColor = if (isOutgoing) {
        GagaTheme.extraColors.outgoingBubble
    } else {
        GagaTheme.extraColors.incomingBubble
    }
    val contentColor = if (isOutgoing) {
        GagaTheme.extraColors.onOutgoingBubble
    } else {
        GagaTheme.extraColors.onIncomingBubble
    }
    // A sticker is a bare image: no bubble card, no meta row, no padding.
    val isSticker = !message.isDeleted && message.sticker
    val richCard = !message.isDeleted && message.type in setOf(MessageType.IMAGE, MessageType.VIDEO, MessageType.LOCATION) && !isSticker
    val shape = if (isOutgoing) OutgoingBubbleShape else IncomingBubbleShape

    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Keep a visible opposite-side gutter, including in split-screen and selection mode.
        val bubbleWidth = minOf(320.dp, (maxWidth - 24.dp - if (selectionMode) 30.dp else 0.dp).coerceAtLeast(0.dp) * 0.86f)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = GagaDimens.space12,
                    // Consecutive messages from one sender sit tight together so
                    // a burst reads as one block instead of separate cards.
                    vertical = if (grouped) 1.dp else GagaDimens.space2,
                ),
            horizontalArrangement = if (isOutgoing) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Bottom,
        ) {
            // Incoming rows reserve a fixed avatar gutter so bubbles stay
            // left-aligned whether or not this row carries the avatar.
            if (!isOutgoing && !selectionMode) {
                if (showLeadingAvatar) {
                    GagaAvatar(
                        imageUrl = leadingAvatarUrl,
                        name = senderName,
                        size = 26.dp,
                        status = null,
                        showStatus = false,
                    )
                } else {
                    Spacer(Modifier.width(26.dp))
                }
                Spacer(Modifier.width(GagaDimens.space6))
            }
            if (selectionMode) {
                SelectionCheck(selected = isSelected)
                Spacer(Modifier.width(GagaDimens.space8))
            }
            Column(modifier = Modifier.widthIn(max = bubbleWidth), horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start) {
                // A jump-to-message briefly washes the target bubble in the
                // accent colour, then fades back. Without this the list simply
                // teleports and the user cannot tell which row was the target.
                val highlightAlpha by animateFloatAsState(
                    targetValue = if (highlighted) 0.28f else 0f,
                    animationSpec = tween(durationMillis = if (highlighted) 120 else 600),
                    label = "jumpHighlight",
                )
                Column(
                    modifier = Modifier
                        .widthIn(max = bubbleWidth)
                        .onGloballyPositioned { actionBounds = it.boundsInWindow() }
                        .clip(shape)
                        .background(if (isSticker) Color.Transparent else bubbleColor)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = highlightAlpha))
                        .combinedClickable(
                            onClick = {
                                when {
                                    selectionMode -> onToggleSelect(message)
                                    // Only media/document bubbles open the viewer or
                                    // document opener. Call events, contacts, polls,
                                    // locations and audio have their own actions.
                                    message.type.opensMediaViewer() -> onMediaClick(message)
                                }
                            },
                            onLongClick = {
                                if (selectionMode) onToggleSelect(message) else {
                                    val bounds = actionBounds
                                    if (bounds != null && onLongPressAt != null) onLongPressAt(message, bounds) else onLongPress(message)
                                }
                            },
                        )
                        .padding(
                            horizontal = when {
                                isSticker -> 0.dp
                                richCard -> 4.dp
                                else -> 10.dp
                            },
                            vertical = when {
                                isSticker -> 0.dp
                                richCard -> 4.dp
                                else -> 6.dp
                            },
                        ),
                ) {
                    if (message.forwardedFrom != null && !message.isDeleted) {
                        ForwardedLabel(contentColor = contentColor)
                    }
                    if (repliedMessage != null && !message.isDeleted) {
                        ReplyQuote(
                            replied = repliedMessage,
                            contentColor = contentColor,
                            onClick = { onReplyClick(repliedMessage) },
                        )
                        Spacer(Modifier.height(GagaDimens.space4))
                    }
                    if (message.isDeleted) {
                        Text(
                            text = "This message was deleted",
                            style = MaterialTheme.typography.bodyMedium,
                            color = contentColor.copy(alpha = 0.82f),
                            fontStyle = FontStyle.Italic,
                        )
                    } else {
                        MessageContent(
                            message = message,
                            contentColor = contentColor,
                            isOutgoing = isOutgoing,
                            onMediaClick = onMediaClick,
                            onRetry = onRetry,
                            currentUserId = currentUserId,
                            onVotePoll = onVotePoll,
                            onStopLiveLocation = onStopLiveLocation,
                            onCallBack = onCallBack,
                            onOpenContact = { if (selectionMode) onToggleSelect(it) else onOpenContact(it) },
                            linkPreview = linkPreview,
                            onRequestLinkPreview = onRequestLinkPreview,
                            transcript = transcript,
                            isTranscribing = isTranscribing,
                            transcriptError = transcriptError,
                            onRequestTranscript = onRequestTranscript,
                        )
                    }
                    if (!isSticker) {
                        Spacer(Modifier.height(GagaDimens.space2))
                        MessageMeta(
                            message = message,
                            isOutgoing = isOutgoing,
                            contentColor = contentColor,
                            onRetry = onRetry,
                            showTick = !showStatusCaption,
                            isStarred = isStarred,
                            // Trailing-aligned but content-sized: the meta row must not
                            // stretch the bubble to its 320dp cap (F03). A short message
                            // now hugs its text instead of filling a wide bubble.
                            modifier = Modifier.align(Alignment.End),
                        )
                    }
                }
                if (message.hasReactions) {
                    Spacer(Modifier.height(GagaDimens.space2))
                    ReactionsRow(
                        message = message,
                        currentUserId = currentUserId,
                        onClick = { emoji -> onReactionClick(message, emoji) },
                    )
                }
                if (showStatusCaption && isOutgoing && !message.isDeleted) {
                    Spacer(Modifier.height(2.dp))
                    MessengerStatusCaption(
                        text = messageStatusCaption(message.status),
                        isError = messageStatusIsError(message.status),
                        onClick = if (message.status == MessageStatus.FAILED) {
                            { onRetry() }
                        } else {
                            null
                        },
                        modifier = Modifier.widthIn(max = bubbleWidth),
                    )
                }
            }
        }
    }
}

/**
 * Leading selection affordance shown while the chat is in multi-select mode.
 * Filled when the row is selected, outlined otherwise (P1).
 */
@Composable
private fun SelectionCheck(selected: Boolean) {
    Icon(
        imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
        contentDescription = if (selected) "Selected" else "Not selected",
        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        modifier = Modifier.size(22.dp),
    )
}

@Composable
private fun ForwardedLabel(contentColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Outlined.Share,
            contentDescription = null,
            tint = contentColor.copy(alpha = 0.85f),
            modifier = Modifier.size(12.dp),
        )
        Spacer(Modifier.width(GagaDimens.space4))
        Text(
            text = "Forwarded",
            style = MaterialTheme.typography.labelSmall,
            color = contentColor.copy(alpha = 0.85f),
            fontStyle = FontStyle.Italic,
        )
    }
    Spacer(Modifier.height(GagaDimens.space2))
}

/** Compact quoted-reply strip shown inside a bubble that replies to another. */
@Composable
private fun ReplyQuote(
    replied: Message,
    contentColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(contentColor.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = GagaDimens.space8, vertical = GagaDimens.space6),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(32.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(contentColor.copy(alpha = 0.82f)),
        )
        Spacer(Modifier.width(GagaDimens.space8))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = replied.senderName ?: "Reply",
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.85f),
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = replied.previewText(),
                style = MaterialTheme.typography.bodySmall,
                color = contentColor.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Reaction chips (emoji + count). The current user's own reaction is highlighted. */
@Composable
private fun ReactionsRow(
    message: Message,
    currentUserId: String,
    onClick: (String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(GagaDimens.space4)) {
        message.reactions.forEach { (emoji, users) ->
            val mine = users.contains(currentUserId)
            Surface(
                shape = RoundedCornerShape(50),
                color = if (mine) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                contentColor = if (mine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { onClick(emoji) },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = GagaDimens.space8, vertical = GagaDimens.space2),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = emoji, style = MaterialTheme.typography.labelMedium)
                    if (users.size > 1) {
                        Spacer(Modifier.width(GagaDimens.space4))
                        Text(
                            text = users.size.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (mine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageContent(
    message: Message,
    contentColor: Color,
    isOutgoing: Boolean,
    onMediaClick: (Message) -> Unit,
    onRetry: () -> Unit,
    currentUserId: String,
    onVotePoll: (Message, Int) -> Unit,
    onStopLiveLocation: (Message) -> Unit,
    onCallBack: (Boolean) -> Unit,
    linkPreview: LinkPreview?,
    onRequestLinkPreview: (String) -> Unit,
    onOpenContact: (Message) -> Unit,
    transcript: String? = null,
    isTranscribing: Boolean = false,
    transcriptError: String? = null,
    onRequestTranscript: (Message) -> Unit = {},
) {
    val dealCard = message.dealCard
    if (dealCard != null) {
        DealCardBubble(card = dealCard, isOutgoing = isOutgoing)
        return
    }
    if (message.isPoll) {
        PollContent(
            message = message,
            contentColor = contentColor,
            currentUserId = currentUserId,
            onVotePoll = onVotePoll,
        )
        return
    }
    if (message.isLiveLocation) {
        LiveLocationContent(
            message = message,
            contentColor = contentColor,
            onStopLiveLocation = onStopLiveLocation,
        )
        return
    }
    when (message.type) {
        MessageType.TEXT -> TextWithLinkPreview(
            message = message,
            contentColor = contentColor,
            // On an outgoing bubble `primary` is the bubble itself, so a
            // primary-coloured mention would vanish. Weight carries the
            // emphasis there and colour carries it on incoming bubbles.
            mentionAccent = if (isOutgoing) Color.White else MaterialTheme.colorScheme.primary,
            linkPreview = linkPreview,
            onRequestLinkPreview = onRequestLinkPreview,
        )
        MessageType.IMAGE -> if (message.isViewOnce) {
            Text(message.text ?: "View-once photo", color = contentColor,
                modifier = Modifier.padding(24.dp).clickable { onMediaClick(message) })
        } else if (message.isMultiImage) {
            MultiImageGrid(message = message, onRetry = onRetry, onClick = { onMediaClick(message) })
        } else {
            MediaImage(
                message = message,
                contentColor = contentColor,
                onRetry = onRetry,
                onClick = { onMediaClick(message) },
                sticker = message.sticker,
            )
        }
        MessageType.VIDEO -> MediaVideo(
            message = message,
            contentColor = contentColor,
            onRetry = onRetry,
            onClick = { onMediaClick(message) },
        )
        MessageType.AUDIO -> AudioContent(
            message = message,
            contentColor = contentColor,
            transcript = transcript,
            isTranscribing = isTranscribing,
            transcriptError = transcriptError,
            onRequestTranscript = { onRequestTranscript(message) },
        )
        MessageType.FILE -> FileContent(
            message = message,
            contentColor = contentColor,
            onRetry = onRetry,
        )
        MessageType.LOCATION -> LocationContent(message = message)
        MessageType.CONTACT -> ContactContent(message = message, onOpen = { onOpenContact(message) })
        MessageType.CALL_EVENT -> CallEventContent(
            message = message,
            contentColor = contentColor,
            isOutgoing = isOutgoing,
            onCallBack = onCallBack,
        )
    }
}

/**
 * Text message body plus an optional rich link preview card (spec area 13).
 * The preview is requested lazily the first time the bubble composes; a card is
 * shown only once metadata has arrived, so the text never waits on the network.
 */
@Composable
private fun TextWithLinkPreview(
    message: Message,
    contentColor: Color,
    mentionAccent: Color,
    linkPreview: LinkPreview?,
    onRequestLinkPreview: (String) -> Unit,
) {
    val text = message.text.orEmpty()
    val url = remember(text) { LinkDetector.firstUrl(text) }
    // Only the tokens that were actually resolved at send time are highlighted,
    // so an `@` that names nobody stays plain text instead of looking like a
    // mention that failed to notify.
    val highlighted = remember(text, message.mentions, mentionAccent) {
        buildAnnotatedString {
            append(text)
            mentionRanges(text, message.mentions).forEach { range ->
                addStyle(
                    SpanStyle(color = mentionAccent, fontWeight = FontWeight.SemiBold),
                    range.first,
                    range.last + 1,
                )
            }
        }
    }
    LaunchedEffect(url) {
        if (url != null && linkPreview == null) onRequestLinkPreview(url)
    }
    Column {
        Text(
            text = highlighted,
            style = MaterialTheme.typography.bodyLarge,
            color = contentColor,
        )
        if (url != null && linkPreview != null && linkPreview.hasContent) {
            Spacer(Modifier.height(GagaDimens.space8))
            LinkPreviewCard(preview = linkPreview, contentColor = contentColor)
        }
    }
}

@Composable
private fun LinkPreviewCard(preview: LinkPreview, contentColor: Color) {
    val context = LocalContext.current
    val title = preview.title?.takeIf { it.isNotBlank() }
    val description = preview.description?.takeIf { it.isNotBlank() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(contentColor.copy(alpha = 0.08f))
            .clickable {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(preview.url))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            },
    ) {
        if (!preview.imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = preview.imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                    .background(contentColor.copy(alpha = 0.06f)),
            )
        }
        Column(modifier = Modifier.padding(GagaDimens.space8)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Language,
                    contentDescription = null,
                    tint = contentColor.copy(alpha = 0.85f),
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(GagaDimens.space4))
                Text(
                    text = preview.siteName?.takeIf { it.isNotBlank() } ?: preview.displayHost,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (title != null) {
                Spacer(Modifier.height(GagaDimens.space2))
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (description != null) {
                Spacer(Modifier.height(GagaDimens.space2))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Result of applying the "Data & Storage" auto-download policy to a single
 * remote media URL. [url] is null while the fetch is gated; [needsPrompt] tells
 * the caller to render a "tap to load" affordance; [requestLoad] flips the
 * per-message escape hatch so the next recomposition resolves the URL.
 */
private class GatedMediaUrl(
    val url: String?,
    val needsPrompt: Boolean,
    val requestLoad: () -> Unit,
)

/**
 * Resolves [raw] through the signed-URL resolver but honours the user's
 * auto-download policy. A per-message "load anyway" flag lets a single bubble be
 * fetched on demand without changing the global preference.
 */
@Composable
private fun rememberGatedRemoteUrl(key: String, raw: String?): GatedMediaUrl {
    // Local previews need neither signed URLs nor network-policy subscriptions.
    // Keep already-picked media available even when downloads are disabled.
    if (raw.isNullOrBlank() || !raw.startsWith("http")) return GatedMediaUrl(raw?.takeIf { it.isNotBlank() }, false) {}
    val autoAllowed = rememberAutoDownloadAllowed()
    var manualLoad by rememberSaveable(key) { mutableStateOf(false) }
    val allowed = autoAllowed || manualLoad
    val resolved = rememberSignedMediaUrl(raw, autoDownload = allowed)
    val remote = !raw.isNullOrBlank() && raw.startsWith("http")
    return GatedMediaUrl(
        url = resolved,
        needsPrompt = remote && !allowed,
        requestLoad = { manualLoad = true },
    )
}

/**
 * Overlay shown on a media bubble whose fetch is paused by the auto-download
 * policy. Tapping it loads just this item.
 */
@Composable
private fun MediaDownloadPrompt(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MediaLabelScrim)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Outlined.Download,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Tap to load",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
            )
        }
    }
}

/** The kind of attachment an unloaded media card stands in for. */
private enum class MediaKind(val icon: ImageVector, val label: String) {
    PHOTO(Icons.Outlined.Image, "Photo"),
    VIDEO(Icons.Filled.Videocam, "Video"),
    FILE(Icons.Outlined.Description, "Attachment"),
}

/**
 * The single status surface a media bubble may show at any moment.
 *
 * A media bubble can legitimately be in several states at once from the data's
 * point of view (no preview yet *and* an upload in flight *and* gated by the
 * auto-download policy). Rendering a surface per condition is what produced the
 * overlapping "Preparing…" labels: the placeholder card *and* the upload scrim
 * were both drawn in the same box. [mediaStatus] collapses those conditions into
 * exactly one value so the caller renders exactly one surface.
 */
private enum class MediaStatus {
    /** A renderable preview exists and there is nothing to report. */
    NONE,

    /** The sender's own upload is still in flight. */
    UPLOADING,

    /** The sender's own upload failed and can be retried. */
    UPLOAD_FAILED,

    /** Received media whose fetch is paused by the auto-download policy. */
    GATED,

    /** Received media whose signed URL is still being minted. */
    RESOLVING,
}

/**
 * Resolves the one status a media bubble should show.
 *
 * Order matters: the sender's own upload (no committed `mediaUrl`) always wins,
 * because a local preview must still show progress over it. Only once the media
 * is committed to the server does the auto-download gate / signing state apply.
 */
private fun mediaStatus(message: Message, hasPreview: Boolean, gated: Boolean): MediaStatus = when {
    message.mediaUrl == null && message.isFailed -> MediaStatus.UPLOAD_FAILED
    message.mediaUrl == null && message.isPending -> MediaStatus.UPLOADING
    hasPreview -> MediaStatus.NONE
    gated -> MediaStatus.GATED
    else -> MediaStatus.RESOLVING
}

/**
 * A neutral attachment card shown while a media item has no renderable model yet
 * (still uploading, being signed, or gated by the data policy). It names the
 * kind, shows the size when known and surfaces the upload lifecycle so a bubble
 * is never an unexplained grey box (P0). When [status] is [MediaStatus.UPLOAD_FAILED]
 * the whole card is tappable to retry the upload; when it is [MediaStatus.GATED]
 * the card is tappable to load just this item.
 *
 * The label is derived from [status] rather than always reading "Preparing…", so
 * a *received* item that is merely awaiting its signed URL no longer claims to be
 * preparing, and the card is never drawn underneath [UploadStatusOverlay].
 */
@Composable
private fun MediaPlaceholder(
    kind: MediaKind,
    sizeBytes: Long?,
    status: MediaStatus,
    progress: Int?,
    onRetry: (() -> Unit)?,
    onLoad: (() -> Unit)?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val subtitle = when (status) {
        MediaStatus.UPLOAD_FAILED -> "Tap to retry"
        MediaStatus.UPLOADING -> when {
            progress == null || progress <= 0 -> "Preparing\u2026"
            progress < 100 -> "$progress%"
            else -> "Finishing\u2026"
        }
        MediaStatus.GATED -> "Tap to load"
        MediaStatus.RESOLVING -> "Loading\u2026"
        MediaStatus.NONE -> null
    }
    // The card is actionable for the two states that have a real recovery: a
    // failed upload (retry) and a policy-gated fetch (load just this item).
    // Every other state is informational, so the card stays inert.
    val action = when (status) {
        MediaStatus.UPLOAD_FAILED -> onRetry
        MediaStatus.GATED -> onLoad
        else -> null
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.08f))
            .then(
                if (action != null) Modifier.clickable(onClick = action) else Modifier,
            )
            .padding(horizontal = GagaDimens.space12, vertical = GagaDimens.space8),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = kind.icon,
            contentDescription = kind.label,
            tint = tint.copy(alpha = 0.85f),
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.height(GagaDimens.space4))
        Text(
            text = kind.label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            fontWeight = FontWeight.SemiBold,
        )
        if (subtitle != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = tint.copy(alpha = 0.75f),
            )
        }
        if (sizeBytes != null && sizeBytes > 0L) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = formatBytes(sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = tint.copy(alpha = 0.85f),
            )
        }
        if (status == MediaStatus.UPLOADING) {
            val fraction = ((progress ?: 0).coerceIn(0, 100)) / 100f
            if (fraction > 0f) {
                Spacer(Modifier.height(GagaDimens.space6))
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .width(96.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = tint,
                    trackColor = tint.copy(alpha = 0.2f),
                )
            }
        }
    }
}

internal fun chatPhotoAspectRatio(width: Float, height: Float): Float =
    if (width.isFinite() && height.isFinite() && width > 0f && height > 0f)
        (width / height).coerceIn(0.7f, 1.8f) else 4f / 3f

@Composable
private fun MediaImage(
    message: Message,
    contentColor: Color,
    onRetry: () -> Unit,
    onClick: () -> Unit,
    sticker: Boolean = false,
) {
    val gate = rememberGatedRemoteUrl(message.localId, message.mediaUrl)
    val model = rememberExistingLocalMedia(message.localMediaPath) ?: gate.url
    var aspect by remember(model) { mutableFloatStateOf(4f / 3f) }
    var loadFailed by remember(model) { mutableStateOf(false) }
    val hasPreview = model != null
    val status = mediaStatus(message, hasPreview = hasPreview, gated = gate.needsPrompt)
    Box(
        modifier = Modifier
            .then(
                if (sticker) {
                    // Fixed square, no card chrome: a sticker should look like it
                    // was placed on the chat, not framed by a photo bubble.
                    Modifier.size(132.dp)
                } else {
                    Modifier.width(232.dp).aspectRatio(aspect)
                },
            )
            .clip(RoundedCornerShape(if (sticker) 8.dp else 16.dp))
            .then(
                if (sticker) Modifier else Modifier
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            .clickable(enabled = hasPreview || gate.needsPrompt) {
                if (gate.needsPrompt) gate.requestLoad() else onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        if (hasPreview) {
            AsyncImage(
                model = model,
                contentDescription = "Photo",
                contentScale = ContentScale.Fit,
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success -> {
                            loadFailed = false
                            val size = state.painter.intrinsicSize
                            aspect = chatPhotoAspectRatio(size.width, size.height)
                        }
                        is AsyncImagePainter.State.Error -> loadFailed = true
                        is AsyncImagePainter.State.Loading,
                        is AsyncImagePainter.State.Empty -> loadFailed = false
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            // Drawn only over a real preview, so the upload lifecycle can never
            // collide with the placeholder card's own progress (the V3.0 defect).
            UploadStatusOverlay(status = status, progress = message.uploadProgress, onRetry = onRetry)
            if (loadFailed) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MediaLabelScrim)
                        .clickable { gate.requestLoad() }
                        .padding(GagaDimens.space12),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Retry loading photo", tint = Color.White)
                    Text("Couldn't load photo · Tap to retry", color = Color.White,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        } else {
            // One surface for every "no preview yet" state (uploading, failed,
            // gated, resolving) so the bubble is never an unexplained grey box and
            // never stacks two lifecycle labels on top of each other (P0).
            MediaPlaceholder(
                kind = MediaKind.PHOTO,
                sizeBytes = message.mediaSize,
                status = status,
                progress = message.uploadProgress,
                onRetry = onRetry,
                onLoad = gate.requestLoad,
                tint = contentColor,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Distinguishes the media upload lifecycle *over a rendered preview* (F04):
 * preparing, uploading with a percentage, and failed. A bare percentage with a
 * pending clock gave the user no explanation or recovery affordance. The failed
 * state is tappable so the retry affordance is real, not just a label (P0).
 *
 * This scrim is deliberately restricted to [MediaStatus.UPLOADING] and
 * [MediaStatus.UPLOAD_FAILED]. When a bubble has no preview the same lifecycle is
 * drawn by [MediaPlaceholder] instead; letting both render at once is exactly the
 * V3.0 defect where "Preparing\u2026" appeared twice over a video bubble.
 */
@Composable
private fun UploadStatusOverlay(status: MediaStatus, progress: Int?, onRetry: () -> Unit) {
    if (status != MediaStatus.UPLOADING && status != MediaStatus.UPLOAD_FAILED) return
    val failed = status == MediaStatus.UPLOAD_FAILED
    val label = when {
        failed -> "Failed \u2014 tap to retry"
        progress == null || progress <= 0 -> "Preparing\u2026"
        progress < 100 -> "$progress%"
        else -> "Finishing\u2026"
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MediaLabelScrim)
            .then(
                if (failed) Modifier.clickable(
                    onClickLabel = "Retry media upload",
                    onClick = onRetry,
                ) else Modifier,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!failed) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = Color.White,
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
            )
        }
    }
}

/**
 * 2-up grid for multi-photo messages. Shows up to four tiles with a "+N"
 * overlay when the message carries more than four images.
 */
@Composable
private fun MultiImageGrid(message: Message, onRetry: () -> Unit, onClick: () -> Unit) {
    val urls = message.allMediaUrls
    val autoAllowed = rememberAutoDownloadAllowed()
    var manualLoad by rememberSaveable(message.localId) { mutableStateOf(false) }
    val allowed = autoAllowed || manualLoad
    val signedUrls = rememberSignedMediaUrls(urls, autoDownload = allowed)
    val shown = signedUrls.take(4)
    val needsPrompt = !allowed && urls.any { it.startsWith("http") }
    val hasPreview = shown.any { it != null }
    val status = mediaStatus(message, hasPreview = hasPreview, gated = needsPrompt)
    Box(
        modifier = Modifier
            .width(232.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                if (needsPrompt) manualLoad = true else onClick()
            },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            shown.chunked(2).forEachIndexed { rowIndex, rowItems ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    rowItems.forEachIndexed { colIndex, url ->
                        val globalIndex = rowIndex * 2 + colIndex
                        Box(
                            modifier = Modifier
                                .weight(1f).aspectRatio(1f)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (url != null) {
                                AsyncImage(
                                    model = url,
                                    contentDescription = "Photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else if (!needsPrompt) {
                                // Still being signed / uploaded — show a spinner
                                // rather than an empty grey tile.
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (urls.size > 4 && globalIndex == 3) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MediaLabelScrim),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "+${urls.size - 4}",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                    }
                    // Pad an odd final row so tiles stay square.
                    if (rowItems.size == 1) {
                        Spacer(Modifier.weight(1f).aspectRatio(1f))
                    }
                }
            }
        }
        // Exactly one lifecycle surface over the grid: the upload scrim while the
        // sender's album is still in flight, otherwise the auto-download gate.
        // They are mutually exclusive by construction, so the grid can never stack
        // two labels the way the video bubble used to (V3.0 defect).
        UploadStatusOverlay(status = status, progress = message.uploadProgress, onRetry = onRetry)
        if (status == MediaStatus.GATED) {
            MediaDownloadPrompt(onClick = { manualLoad = true })
        }
    }
}

@Composable
private fun MediaVideo(message: Message, contentColor: Color, onRetry: () -> Unit, onClick: () -> Unit) {
    // Prefer a local frame (instant, offline), then the signed remote thumbnail,
    // then the local video file itself so a pending upload still shows a frame.
    val gate = rememberGatedRemoteUrl(message.localId, message.thumbnailUrl)
    val thumb = rememberExistingLocalMedia(message.thumbnailUrl)
        ?: gate.url
        ?: rememberExistingLocalMedia(message.localMediaPath)
    var aspect by remember(thumb) { mutableFloatStateOf(16f / 10f) }
    val hasPreview = thumb != null
    var loadFailed by remember(thumb) { mutableStateOf(false) }
    val status = mediaStatus(message, hasPreview = hasPreview, gated = gate.needsPrompt)
    Box(
        modifier = Modifier
            .width(232.dp).aspectRatio(aspect)
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable {
                if (gate.needsPrompt) gate.requestLoad() else onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        if (hasPreview) {
            AsyncImage(
                model = thumb,
                contentDescription = "Video",
                contentScale = ContentScale.Fit,
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success -> {
                            loadFailed = false
                            val size = state.painter.intrinsicSize
                            aspect = chatPhotoAspectRatio(size.width, size.height)
                        }
                        is AsyncImagePainter.State.Error -> loadFailed = true
                        is AsyncImagePainter.State.Loading,
                        is AsyncImagePainter.State.Empty -> loadFailed = false
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MediaLabelScrim),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = "Play video",
                    tint = Color.White,
                    modifier = Modifier.size(40.dp),
                )
            }
        } else {
            // Single surface while the frame is unavailable (uploading, failed,
            // gated or resolving). This is the fix for the stacked
            // "Preparing\u2026" label + spinner the video bubble used to show.
            MediaPlaceholder(
                kind = MediaKind.VIDEO,
                sizeBytes = message.mediaSize,
                status = status,
                progress = message.uploadProgress,
                onRetry = onRetry,
                onLoad = gate.requestLoad,
                tint = contentColor,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Duration badge so the recipient knows the clip length up front.
        message.mediaDurationMs?.let { ms ->
            if (ms > 0) {
                Surface(
                    color = MediaLabelScrim,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp),
                ) {
                    Text(
                        text = TimeFormat.callDuration(ms),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        // The upload scrim is drawn only over a real frame; when there is no frame
        // the placeholder above already carries the lifecycle, so drawing both is
        // the exact double-label defect this change removes.
        if (hasPreview) {
            UploadStatusOverlay(status = status, progress = message.uploadProgress, onRetry = onRetry)
        }
        if (loadFailed) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MediaLabelScrim)
                    .clickable { gate.requestLoad() }
                    .padding(GagaDimens.space12),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Retry loading video", tint = Color.White)
                Text("Couldn't load video · Tap to retry", color = Color.White,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** "1x" / "1.5x" / "2x" label for the voice-note speed chip. */
private fun formatSpeed(speed: Float): String =
    if (speed == speed.toInt().toFloat()) "${speed.toInt()}x" else "${speed}x"

@Composable
private fun AudioContent(
    message: Message,
    contentColor: Color,
    transcript: String? = null,
    isTranscribing: Boolean = false,
    transcriptError: String? = null,
    onRequestTranscript: () -> Unit = {},
) {
    val player = rememberVoicePlayer()
    val gate = rememberGatedRemoteUrl(message.localId, message.mediaUrl)
    val source = rememberExistingLocalMedia(message.localMediaPath) ?: gate.url
    val playable = !source.isNullOrBlank()
    val bound = player.activeSource != null && player.activeSource == source
    val totalMs = if (bound && player.durationMs > 0L) player.durationMs else (message.mediaDurationMs ?: 0L)
    val positionMs = if (bound) player.positionMs else 0L
    val showRetry = bound && player.error

    Column(
        modifier = Modifier
            .width(220.dp)
            .clip(RoundedCornerShape(12.dp))
            .padding(vertical = GagaDimens.space2, horizontal = GagaDimens.space2),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // While a private-bucket voice note is being exchanged for a signed
            // URL the source is null; show a spinner instead of a dead play
            // button so a tap is never silently ignored. When the fetch is gated
            // by the auto-download policy we show a download glyph instead, since
            // a tap will start the download rather than play.
            when {
                gate.needsPrompt -> IconButton(
                    onClick = gate.requestLoad,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        Icons.Outlined.Download,
                        contentDescription = "Tap to load voice message",
                        tint = contentColor,
                    )
                }
                !playable -> Box(
                    modifier = Modifier.size(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = contentColor,
                    )
                }
                showRetry -> IconButton(
                    onClick = { player.toggle(source) },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        Icons.Outlined.Refresh,
                        contentDescription = "Retry audio",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
                bound && player.isPreparing -> Box(
                    modifier = Modifier.size(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = contentColor,
                    )
                }
                else -> IconButton(
                    onClick = { player.toggle(source) },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = if (bound && player.isPlaying) {
                            Icons.Filled.Pause
                        } else {
                            Icons.Filled.PlayArrow
                        },
                        contentDescription = if (bound && player.isPlaying) "Pause audio" else "Play audio",
                        tint = contentColor,
                    )
                }
            }
            Spacer(Modifier.width(GagaDimens.space4))
            Column(modifier = Modifier.weight(1f)) {
                Slider(
                    value = if (totalMs > 0L) {
                        (positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    },
                    onValueChange = { fraction -> player.seekTo((fraction * totalMs).toLong()) },
                    enabled = playable && bound && totalMs > 0L,
                    modifier = Modifier.height(28.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = TimeFormat.callDuration(positionMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor.copy(alpha = 0.8f),
                    )
                    Spacer(Modifier.weight(1f))
                    // Speed chip. Long voice notes are common in this app, and
                    // 1x/1.5x/2x is applied through MediaPlayer.PlaybackParams,
                    // so this is a real control rather than a label. Hidden
                    // until the clip is bound so it never shows a stale rate.
                    if (playable) {
                        Text(
                            text = formatSpeed(player.speed),
                            style = MaterialTheme.typography.labelSmall,
                            color = contentColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(contentColor.copy(alpha = 0.14f))
                                .clickable { player.cycleSpeed() }
                                .padding(horizontal = GagaDimens.space6, vertical = 2.dp)
                                .testTag("voice-speed-toggle"),
                        )
                        Spacer(Modifier.width(GagaDimens.space6))
                    }
                    Text(
                        text = if (totalMs > 0L) TimeFormat.callDuration(totalMs) else "Voice message",
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor.copy(alpha = 0.8f),
                    )
                }
            }
        }

        // Speech-to-text. The transcript is fetched on demand (never
        // automatically) because the audio leaves the device for the provider.
        when {
            transcript != null -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = GagaDimens.space4),
            ) {
                Text(
                    text = "Transcript",
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.7f),
                )
                Text(
                    text = transcript,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            isTranscribing -> Row(
                modifier = Modifier.padding(top = GagaDimens.space4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = contentColor,
                )
                Spacer(Modifier.width(GagaDimens.space6))
                Text(
                    text = "Transcribing\u2026",
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.8f),
                )
            }
            else -> Column(modifier = Modifier.padding(top = GagaDimens.space2)) {
                TextButton(
                    onClick = onRequestTranscript,
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 28.dp),
                ) {
                    Text(
                        text = if (transcriptError != null) "Retry transcript" else "Show transcript",
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor,
                    )
                }
                transcriptError?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun FileContent(message: Message, contentColor: Color, onRetry: () -> Unit) {
    // A file that has neither a local copy nor a server URL yet is still being
    // prepared/uploaded (or failed); show the attachment card so the bubble is
    // never an unexplained blank (P0). Files are never auto-download gated, so the
    // only states reachable here are uploading / failed / resolving.
    val hasSource = !message.localMediaPath.isNullOrBlank() || !message.mediaUrl.isNullOrBlank()
    if (!hasSource) {
        MediaPlaceholder(
            kind = MediaKind.FILE,
            sizeBytes = message.mediaSize,
            status = mediaStatus(message, hasPreview = false, gated = false),
            progress = message.uploadProgress,
            onRetry = onRetry,
            onLoad = null,
            tint = contentColor,
            modifier = Modifier.widthIn(min = 176.dp),
        )
        return
    }
    val status = mediaStatus(message, hasPreview = true, gated = false)
    Box {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(contentColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Share, contentDescription = null, tint = contentColor)
            }
            Spacer(Modifier.width(GagaDimens.space8))
            Column {
                Text(
                    text = message.text ?: "Attachment",
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                message.mediaSize?.let {
                    Text(
                        text = formatBytes(it),
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor.copy(alpha = 0.85f),
                    )
                }
            }
        }
        // Only the sender's own in-flight upload draws over the file row; a
        // committed file resolves to NONE and shows no lifecycle surface.
        UploadStatusOverlay(status = status, progress = message.uploadProgress, onRetry = onRetry)
    }
}

/**
 * The terminal outcome of a call, derived from the persisted CALL_EVENT text.
 * Kept separate from [CallStatus] because a single chat line collapses several
 * signalling states (e.g. a busy line reads as "missed") into one user-facing
 * result (P0).
 */
internal enum class CallOutcome(val label: String) {
    MISSED("Missed"),
    BUSY("Busy"),
    DECLINED("Declined"),
    CANCELLED("Cancelled"),
    FAILED("Failed"),
    ANSWERED("Answered"),
}

internal data class ParsedCallEvent(
    val outcome: CallOutcome,
    val isVideo: Boolean,
    val durationText: String?,
)

/**
 * Parses the human-readable CALL_EVENT text (produced by
 * `CallRepository.callEventText`) back into a structured outcome. The duration is
 * only ever present for answered calls, so it doubles as the "was connected"
 * signal.
 */
internal fun parseCallEvent(text: String?): ParsedCallEvent {
    val raw = text.orEmpty()
    val lower = raw.lowercase(Locale.US)
    val isVideo = lower.contains("video")
    val outcome = when {
        lower.contains("declined") || lower.contains("rejected") -> CallOutcome.DECLINED
        lower.contains("cancelled") || lower.contains("canceled") -> CallOutcome.CANCELLED
        lower.contains("failed") -> CallOutcome.FAILED
        // A busy line is its own outcome, not a missed call (P0).
        lower.contains("busy") -> CallOutcome.BUSY
        lower.contains("missed") -> CallOutcome.MISSED
        else -> CallOutcome.ANSWERED
    }
    val durationText = raw.substringAfter('\u2022', "").trim().takeIf { it.isNotEmpty() }
    return ParsedCallEvent(outcome = outcome, isVideo = isVideo, durationText = durationText)
}

/**
 * Renders a call-log entry inside the chat: a directional icon, the call kind
 * and the outcome, tinted with the error colour when the call was not answered
 * (P0). Duration is shown only for connected calls.
 */
@Composable
private fun CallEventContent(
    message: Message,
    contentColor: Color,
    isOutgoing: Boolean,
    onCallBack: (Boolean) -> Unit,
) {
    val parsed = remember(message.text) { parseCallEvent(message.text) }
    val kindLabel = if (parsed.isVideo) "Video call" else "Voice call"
    val icon = when (parsed.outcome) {
        CallOutcome.MISSED -> if (isOutgoing) Icons.AutoMirrored.Filled.CallMade else Icons.AutoMirrored.Filled.CallMissed
        CallOutcome.BUSY -> Icons.Filled.CallEnd
        CallOutcome.DECLINED -> Icons.Filled.CallEnd
        CallOutcome.CANCELLED -> Icons.AutoMirrored.Filled.CallMade
        CallOutcome.FAILED -> Icons.Filled.CallEnd
        CallOutcome.ANSWERED -> if (isOutgoing) Icons.AutoMirrored.Filled.CallMade else Icons.Filled.Call
    }
    val unanswered = parsed.outcome != CallOutcome.ANSWERED
    val accent = if (unanswered) MaterialTheme.colorScheme.error else contentColor
    // Answered calls carry a duration; unanswered ones carry the outcome label.
    val subtitle = parsed.durationText ?: if (isOutgoing && parsed.outcome == CallOutcome.MISSED) "No answer" else parsed.outcome.label
    Row(
        verticalAlignment = Alignment.CenterVertically,
        // Tapping the call-log entry redials the same kind of call (P0). The
        // inner clickable consumes the tap so the bubble's media handler does not
        // also fire for a call event.
        // Compact call-event row: a 40dp tap target keeps it comfortably
        // reachable while no longer reading as a large media card.
        modifier = Modifier.heightIn(min = 40.dp).testTag("chat-call-card").clickable { onCallBack(parsed.isVideo) },
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = kindLabel,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(GagaDimens.space8))
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = kindLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = accent.copy(alpha = 0.9f),
            )
        }
        Spacer(Modifier.width(GagaDimens.space8))
        Icon(
            imageVector = if (parsed.isVideo) Icons.Filled.Videocam else Icons.Filled.Call,
            contentDescription = if (parsed.isVideo) "Video call back" else "Voice call back",
            tint = contentColor.copy(alpha = 0.85f),
            modifier = Modifier.size(16.dp),
        )
    }
}

internal fun validChatCoordinates(latitude: Double?, longitude: Double?): Boolean =
    latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite() &&
        latitude in -90.0..90.0 && longitude in -180.0..180.0

@Composable
private fun LocationContent(message: Message) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showMapDetails by remember(message.localId) { mutableStateOf(false) }
    val lat = message.latitude
    val lng = message.longitude
    val hasCoords = validChatCoordinates(lat, lng)
    val coordsText = if (hasCoords) String.format(Locale.US, "%.5f, %.5f", lat, lng) else "Coordinates unavailable"
    val placeLabel = message.text?.takeIf { it.isNotBlank() } ?: "Shared location"
    val openMap: () -> Unit = { if (hasCoords) showMapDetails = true }
    val directions: () -> Unit = {
        if (hasCoords) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$lat,$lng"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isFailure) showMapDetails = true
        }
    }
    val largeText = maxOf(LocalDensity.current.fontScale,
        MaterialTheme.typography.bodyMedium.fontSize.value / 14f) > 1.4f
    Column(Modifier.width(248.dp).clip(RoundedCornerShape(16.dp))
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
        .background(MaterialTheme.colorScheme.surface).testTag("chat-location-card")) {
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.LocationOn, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
            Text("Shared place", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        // A preview, not a map you pan: 80dp keeps the whole card inside the
        // 220dp budget the layout test enforces, and a tap opens the full
        // LocationMapViewerDialog where real navigation happens.
        Box(Modifier.fillMaxWidth().height(80.dp).clickable(enabled = hasCoords, onClick = openMap)) {
            if (lat != null && lng != null) GagaTiledMap(lat, lng, 16, null, Modifier.fillMaxSize())
            else Text("Location unavailable", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(placeLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(coordsText, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { clipboard.setText(AnnotatedString(coordsText)) }, enabled = hasCoords) {
                Icon(Icons.Outlined.ContentCopy, "Copy coordinates", modifier = Modifier.size(18.dp))
            }
        }
        if (largeText) {
            Column(Modifier.fillMaxWidth()) {
                TextButton(onClick = openMap, enabled = hasCoords, modifier = Modifier.fillMaxWidth()) { Text("Open map") }
                TextButton(onClick = directions, enabled = hasCoords, modifier = Modifier.fillMaxWidth()) { Text("Directions") }
            }
        } else Row(Modifier.fillMaxWidth()) {
            TextButton(onClick = openMap, enabled = hasCoords, modifier = Modifier.weight(1f)) { Text("Open map") }
            TextButton(onClick = directions, enabled = hasCoords, modifier = Modifier.weight(1f)) { Text("Directions") }
        }
    }
    if (showMapDetails && lat != null && lng != null) LocationMapViewerDialog(placeLabel, lat, lng) { showMapDetails = false }
}

/** Shared identity opens a deliberate contact detail flow; never auto-adds anyone. */
@Composable
private fun ContactContent(message: Message, onOpen: () -> Unit) {
    val name = message.contactName?.takeIf { it.isNotBlank() } ?: "Contact"
    Surface(onClick = onOpen, modifier = Modifier.widthIn(max = 260.dp),
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GagaAvatar(imageUrl = message.thumbnailUrl?.takeIf { it.startsWith("https://") }, name = name, size = 48.dp)
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (message.sharedContactAccountId != null) "GaGa contact" else "Phone contact",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("View contact", modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun MessageMeta(
    message: Message,
    isOutgoing: Boolean,
    contentColor: Color,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    showTick: Boolean = true,
    isStarred: Boolean = false,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isStarred && !message.isDeleted) {
            Icon(
                Icons.Filled.Star,
                contentDescription = "Saved to Saved Messages",
                tint = contentColor.copy(alpha = 0.9f),
                modifier = Modifier.size(11.dp),
            )
            Spacer(Modifier.width(GagaDimens.space4))
        }
        if (message.editedAt != null && !message.isDeleted) {
            Text(
                text = "edited",
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.78f),
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.width(GagaDimens.space4))
        }
        if (message.isScheduled) {
            Text(
                text = "Scheduled",
                style = MaterialTheme.typography.labelSmall,
                color = contentColor.copy(alpha = 0.78f),
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.width(GagaDimens.space4))
        }
        Text(
            text = TimeFormat.messageTime(message.sortTimestamp),
            style = MaterialTheme.typography.labelSmall,
            color = contentColor.copy(alpha = 0.78f),
            fontWeight = FontWeight.Medium,
        )
        if (isOutgoing && showTick) {
            Spacer(Modifier.width(GagaDimens.space4))
            StatusTick(status = message.status, onRetry = onRetry)
        }
    }
}

@Composable
private fun StatusTick(status: MessageStatus, onRetry: () -> Unit) {
    when (status) {
        MessageStatus.SCHEDULED -> Icon(
            Icons.Outlined.Schedule,
            contentDescription = "Scheduled",
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // A queued message is *not* scheduled and may be waiting for the network
        // for hours. Sharing the clock icon with SCHEDULED (and announcing
        // "Sending" to TalkBack the whole time) told the user the opposite of
        // what was happening.
        MessageStatus.PENDING -> Icon(
            Icons.Outlined.CloudQueue,
            contentDescription = "Waiting to send",
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MessageStatus.SENT -> Icon(
            Icons.Filled.Check,
            contentDescription = "Sent",
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MessageStatus.DELIVERED -> Icon(
            Icons.Filled.DoneAll,
            contentDescription = "Delivered",
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MessageStatus.READ -> Icon(
            Icons.Filled.DoneAll,
            contentDescription = "Read",
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        // The retry affordance used to be a bare 16dp tap target -- a third of
        // the 48dp Material minimum, and the only way to rescue a failed
        // message. The box now enforces the minimum touch area while the icon
        // keeps its visual size.
        MessageStatus.FAILED -> Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(onClickLabel = "Retry sending", onClick = onRetry),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.ErrorOutline,
                contentDescription = "Message failed to send",
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** Short, human-readable preview of a message used in reply quotes. */
internal fun Message.previewText(): String = when {
    isPoll -> "\uD83D\uDCCA Poll: ${pollQuestion.orEmpty()}"
    isLiveLocation -> "\uD83D\uDCCD Live location"
    else -> when (type) {
        MessageType.TEXT -> text.orEmpty()
        MessageType.IMAGE -> "\uD83D\uDCF7 Photo"
        MessageType.VIDEO -> "\uD83C\uDFA5 Video"
        MessageType.AUDIO -> "\uD83C\uDFA4 Voice message"
        MessageType.FILE -> text ?: "\uD83D\uDCCE Attachment"
        MessageType.LOCATION -> "\uD83D\uDCCD Location"
        MessageType.CONTACT -> "\uD83D\uDC64 ${contactName ?: "Contact"}"
        MessageType.CALL_EVENT -> text ?: "Call"
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}

/**
 * F25: a poll card. Renders the question, each option with a proportional vote
 * bar and count, and highlights the current user's single choice. Tapping an
 * option casts (or moves) the user's vote.
 */
@Composable
private fun PollContent(
    message: Message,
    contentColor: Color,
    currentUserId: String,
    onVotePoll: (Message, Int) -> Unit,
) {
    val votes = message.pollVotes
    val totalVotes = votes.values.sumOf { it.size }
    val mySelection = message.pollSelection(currentUserId)

    Column(
        modifier = Modifier
            .width(260.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(contentColor.copy(alpha = 0.08f))
            .padding(GagaDimens.space12),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.Poll,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(GagaDimens.space6))
            Text(
                text = "Poll",
                style = MaterialTheme.typography.labelMedium,
                color = contentColor.copy(alpha = 0.85f),
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(GagaDimens.space6))
        Text(
            text = message.pollQuestion.orEmpty(),
            style = MaterialTheme.typography.bodyLarge,
            color = contentColor,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(GagaDimens.space8))
        message.pollOptions.forEachIndexed { index, label ->
            val count = votes[index]?.size ?: 0
            val fraction = if (totalVotes == 0) 0f else count.toFloat() / totalVotes.toFloat()
            val mine = mySelection == index
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = GagaDimens.space2)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onVotePoll(message, index) }
                    .padding(horizontal = GagaDimens.space8, vertical = GagaDimens.space6),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = mine,
                        onClick = { onVotePoll(message, index) },
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(GagaDimens.space6))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor,
                        fontWeight = if (mine) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = contentColor.copy(alpha = 0.85f),
                    )
                }
                Spacer(Modifier.height(GagaDimens.space4))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(contentColor.copy(alpha = 0.15f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(contentColor.copy(alpha = if (mine) 0.9f else 0.65f)),
                    )
                }
            }
        }
        Spacer(Modifier.height(GagaDimens.space4))
        Text(
            text = if (totalVotes == 1) "1 vote" else "$totalVotes votes",
            style = MaterialTheme.typography.labelSmall,
            color = contentColor.copy(alpha = 0.85f),
        )
    }
}

/**
 * F21b: a live-location card. Shows a live pin, a countdown to expiry and, while
 * the share is active, a "Stop" action. The countdown ticks once a second; once
 * the share lapses the card degrades to a static location card.
 */
internal enum class LiveLocationFreshness { FRESH, WAITING, STALE, ENDED }

internal fun liveLocationFreshness(
    lastUpdatedAt: Long?,
    now: Long,
    expiresAt: Long,
): LiveLocationFreshness = when {
    expiresAt <= now -> LiveLocationFreshness.ENDED
    lastUpdatedAt == null -> LiveLocationFreshness.WAITING
    now - lastUpdatedAt in 0L..150_000L -> LiveLocationFreshness.FRESH
    else -> LiveLocationFreshness.STALE
}

private fun formatLocationAge(millis: Long): String {
    val seconds = (millis.coerceAtLeast(0L) / 1_000L)
    return when {
        seconds < 5L -> "just now"
        seconds < 60L -> "${seconds}s ago"
        seconds < 3_600L -> "${seconds / 60L}m ago"
        else -> "${seconds / 3_600L}h ${(seconds % 3_600L) / 60L}m ago"
    }
}

@Composable
private fun LiveLocationContent(
    message: Message,
    contentColor: Color,
    onStopLiveLocation: (Message) -> Unit,
) {
    val context = LocalContext.current
    val lat = message.latitude
    val lng = message.longitude
    val hasCoords = validChatCoordinates(lat, lng)
    val expiresAt = message.liveExpiresAt ?: 0L

    val now by produceState(initialValue = System.currentTimeMillis(), key1 = message.localId) {
        while (true) {
            value = System.currentTimeMillis()
            kotlinx.coroutines.delay(1_000)
        }
    }
    val freshness = liveLocationFreshness(message.liveUpdatedAt, now, expiresAt)
    val active = freshness != LiveLocationFreshness.ENDED
    val updateAge = message.liveUpdatedAt?.let { now - it }

    val openMap = {
        if (hasCoords) {
            val uri = Uri.parse("geo:$lat,$lng?q=$lat,$lng")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }
        Unit
    }

    Column(
        modifier = Modifier
            .width(224.dp)
            .clip(RoundedCornerShape(MessengerTokens.bubbleRadiusDp.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .semantics {
                contentDescription = when (freshness) {
                    LiveLocationFreshness.FRESH -> "Live location updated ${updateAge?.let(::formatLocationAge) ?: "recently"}"
                    LiveLocationFreshness.WAITING -> "Live location waiting for first update"
                    LiveLocationFreshness.STALE -> "Live location update delayed"
                    LiveLocationFreshness.ENDED -> "Live location ended"
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clickable(enabled = hasCoords, onClick = openMap)
                .semantics {
                    contentDescription = if (hasCoords) {
                        "Live map preview. Double tap to open in maps"
                    } else {
                        "Map preview unavailable"
                    }
                },
        ) {
            if (lat != null && lng != null) GagaTiledMap(lat, lng, 16, null, Modifier.fillMaxSize())
            else Text("Location unavailable", Modifier.padding(12.dp))
            Surface(
                color = when (freshness) {
                    LiveLocationFreshness.FRESH -> MaterialTheme.colorScheme.primaryContainer
                    LiveLocationFreshness.WAITING, LiveLocationFreshness.STALE -> MaterialTheme.colorScheme.tertiaryContainer
                    LiveLocationFreshness.ENDED -> MaterialTheme.colorScheme.surfaceVariant
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(GagaDimens.space8),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = GagaDimens.space8, vertical = GagaDimens.space4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                when (freshness) {
                                    LiveLocationFreshness.FRESH -> MaterialTheme.colorScheme.primary
                                    LiveLocationFreshness.WAITING, LiveLocationFreshness.STALE -> MaterialTheme.colorScheme.tertiary
                                    LiveLocationFreshness.ENDED -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            ),
                    )
                    Spacer(Modifier.width(GagaDimens.space4))
                    Text(
                        text = when (freshness) {
                            LiveLocationFreshness.FRESH -> "LIVE"
                            LiveLocationFreshness.WAITING -> "WAITING"
                            LiveLocationFreshness.STALE -> "UPDATE DELAYED"
                            LiveLocationFreshness.ENDED -> "ENDED"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = when (freshness) {
                            LiveLocationFreshness.FRESH -> MaterialTheme.colorScheme.onPrimaryContainer
                            LiveLocationFreshness.WAITING, LiveLocationFreshness.STALE -> MaterialTheme.colorScheme.onTertiaryContainer
                            LiveLocationFreshness.ENDED -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = GagaDimens.space12, vertical = GagaDimens.space8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.NearMe,
                contentDescription = null,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(GagaDimens.iconSmall),
            )
            Spacer(Modifier.width(GagaDimens.space8))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when (freshness) {
                        LiveLocationFreshness.FRESH -> "Live location"
                        LiveLocationFreshness.WAITING -> "Waiting for location update"
                        LiveLocationFreshness.STALE -> "Location update delayed"
                        LiveLocationFreshness.ENDED -> "Live location ended"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = when (freshness) {
                        LiveLocationFreshness.FRESH -> "Updated ${updateAge?.let(::formatLocationAge) ?: "recently"} · ends ${formatClock(expiresAt)}"
                        LiveLocationFreshness.WAITING -> "Waiting for first fix · ends ${formatClock(expiresAt)}"
                        LiveLocationFreshness.STALE -> "Last update ${updateAge?.takeIf { it >= 0L }?.let(::formatLocationAge) ?: "time unavailable"} · ends ${formatClock(expiresAt)}"
                        LiveLocationFreshness.ENDED -> "Ended ${formatClock(expiresAt)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = GagaDimens.space4,
                    end = GagaDimens.space4,
                    bottom = GagaDimens.space4,
                ),
        ) {
            TextButton(onClick = openMap, enabled = hasCoords, modifier = Modifier.weight(1f)) {
                Text("Open map")
            }
            if (active) {
                // Stopping a live share is destructive to the recipient's view,
                // so it is tinted as an error action and labelled explicitly.
                TextButton(
                    onClick = { onStopLiveLocation(message) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text("Stop sharing")
                }
            }
        }
    }
}

private fun formatClock(epochMillis: Long): String =
    if (epochMillis <= 0L) "--:--"
    else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMillis))
