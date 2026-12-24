package app.gagachat.feature.chat.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private data class MediaAction(val label: String, val icon: ImageVector, val run: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaActionsSheet(isImage: Boolean, onDismiss: () -> Unit, onSave: () -> Unit,
    onShare: () -> Unit, onOpen: () -> Unit, onExtract: () -> Unit,
    onForward: (() -> Unit)?, onFavorite: (() -> Unit)?, onEdit: (() -> Unit)?,
    onLocate: (() -> Unit)?, onAllMedia: (() -> Unit)?,
    isMuted: Boolean = false, onToggleSound: (() -> Unit)? = null) {
    val actions = buildList {
        onForward?.let { add(MediaAction("Send to chat", Icons.AutoMirrored.Filled.Send, it)) }
        onFavorite?.let { add(MediaAction("Favorite", Icons.Outlined.BookmarkAdd, it)) }
        add(MediaAction("Open in app", Icons.AutoMirrored.Outlined.OpenInNew, onOpen))
        add(MediaAction(if (isImage) "Save photo" else "Save video", Icons.Outlined.Download, onSave))
        add(MediaAction("Share", Icons.Outlined.Share, onShare))
        if (isImage) onEdit?.let { add(MediaAction("Edit copy", Icons.Outlined.Edit, it)) }
        onLocate?.let { add(MediaAction("Locate in chat", Icons.Outlined.LocationSearching, it)) }
        onAllMedia?.let { add(MediaAction("All media", Icons.Outlined.PhotoLibrary, it)) }
        if (isImage) add(MediaAction("Extract text", Icons.Outlined.TextFields, onExtract))
    }
    ModalBottomSheet(onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.testTag("media-actions-sheet").fillMaxWidth().heightIn(max = 620.dp).verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text(if (isImage) "Photo" else "Video", style = MaterialTheme.typography.titleLarge)
            Text("Choose what to do with this ${if (isImage) "photo" else "video"}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 20.dp))
            onToggleSound?.let { toggle ->
                FilledTonalButton(onClick = toggle, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    Icon(if (isMuted) Icons.Default.VolumeUp else Icons.Default.VolumeOff, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (isMuted) "Turn sound on" else "Play silently")
                }
            }
            BoxWithConstraints {
                val columns = if (maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f) 2 else 3
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { action ->
                                Surface(onClick = action.run, modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                    Column(Modifier.padding(horizontal = 4.dp, vertical = 12.dp).heightIn(min = 96.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                                            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                                                Icon(action.icon, null, Modifier.size(25.dp), tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                        Text(action.label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                                            color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(top = 20.dp, bottom = 8.dp))
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Cancel") }
        }
    }
}
