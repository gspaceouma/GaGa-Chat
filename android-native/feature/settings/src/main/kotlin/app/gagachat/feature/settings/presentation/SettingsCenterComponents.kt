package app.gagachat.feature.settings.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import app.gagachat.core.data.preferences.SettingsEffects
import app.gagachat.core.ui.component.GagaDivider
import app.gagachat.core.ui.component.GagaSectionHeader
import app.gagachat.core.ui.component.GagaSettingsRow
import app.gagachat.core.ui.component.LocalGagaSnackbar
import app.gagachat.core.ui.theme.GagaDimens
import kotlinx.coroutines.launch

/**
 * Reusable building blocks for the Settings Center V2.0 screens. Keeping the
 * controls in one place guarantees a consistent look and — importantly — a
 * consistent accessibility story: every row is a labelled control, choices are
 * announced as radio options, and unavailable features are visually and
 * textually distinct from working ones (spec §5).
 */

/**
 * Returns a callback that surfaces a short confirmation through the nearest
 * [LocalGagaSnackbar]. Settings controls change state that is often invisible
 * (a stored preference, a cleared cache), so every action acknowledges itself
 * instead of silently doing nothing. When no scaffold host is available the
 * callback is a no-op, which keeps the components usable in previews/tests.
 */
@Composable
private fun rememberSettingsNotifier(): (String) -> Unit {
    val snackbar = LocalGagaSnackbar.current
    val scope = rememberCoroutineScope()
    return remember(snackbar, scope) {
        { message ->
            if (snackbar != null && message.isNotBlank()) {
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(message)
                }
            }
        }
    }
}


/**
 * Reports Settings Center save outcomes only after the backing store/server
 * operation completes. This prevents optimistic UI callbacks from displaying
 * a success message when a privacy RPC or local write has actually failed.
 */
@Composable
fun SettingsSaveFeedback(viewModel: SettingsCenterViewModel) {
    val snackbar = LocalGagaSnackbar.current
    LaunchedEffect(viewModel, snackbar) {
        viewModel.saveNotice.collect { message ->
            if (!message.isNullOrBlank()) {
                snackbar?.showSnackbar(message)
                viewModel.clearSaveNotice()
            }
        }
    }
    LaunchedEffect(viewModel, snackbar) {
        viewModel.saveError.collect { message ->
            if (!message.isNullOrBlank()) {
                snackbar?.showSnackbar(message)
                viewModel.clearSaveError()
            }
        }
    }
}

/** A labelled section: header + rows. */
@Composable
fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    GagaSectionHeader(text = title.uppercase())
    Column(content = content)
}

/** A boolean control. [enabled] = false renders an informational, non-working row. */
@Composable
fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    confirmation: String? = null,
    key: String? = null,
) {
    // Settings Truth: a registered-but-planned control must never render as an
    // active switch. It becomes an explanatory "Soon" row instead. Unknown keys
    // are treated as planned, so a new control cannot silently ship as live.
    if (key != null && !SettingsEffects.isLive(key)) {
        ComingSoonRow(title = title, subtitle = subtitle)
        return
    }
    val notify = rememberSettingsNotifier()
    val handleChange: (Boolean) -> Unit = { newValue ->
        onCheckedChange(newValue)
        // Settings Center writes report success only after the ViewModel confirms persistence.
        if (key == null) notify(confirmation ?: "$title ${if (newValue) "on" else "off"}")
    }
    GagaSettingsRow(
        title = title,
        subtitle = subtitle,
        leadingIcon = icon,
        leadingIconTint = MaterialTheme.colorScheme.onSurfaceVariant,
        onClick = if (enabled) ({ handleChange(!checked) }) else null,
        trailing = {
            Switch(
                checked = checked,
                onCheckedChange = if (enabled) handleChange else null,
                enabled = enabled,
            )
        },
    )
    GagaDivider()
}

/**
 * A single-select control. Tapping opens a radio dialog so the current value is
 * always visible as text (never conveyed by colour or position alone).
 */
@Composable
fun ChoiceRow(
    title: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    key: String? = null,
) {
    // Settings Truth: planned choices are explanatory rows, not radio dialogs
    // that persist a value nothing consumes.
    if (key != null && !SettingsEffects.isLive(key)) {
        ComingSoonRow(title = title, subtitle = subtitle)
        return
    }
    var open by remember { mutableStateOf(false) }
    val notify = rememberSettingsNotifier()
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                Column {
                    options.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = GagaDimens.space4),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = option == selected,
                                onClick = {
                                    onSelect(option)
                                    if (key == null) notify("$title: $option")
                                    open = false
                                },
                            )
                            Spacer(Modifier.width(GagaDimens.space8))
                            Text(option, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text("Cancel") }
            },
        )
    }
    GagaSettingsRow(
        title = title,
        subtitle = subtitle ?: selected,
        leadingIcon = icon,
        leadingIconTint = MaterialTheme.colorScheme.onSurfaceVariant,
        onClick = if (enabled) ({ open = true }) else null,
    )
    GagaDivider()
}

/** A read-only informational row (status, values, guidance). */
@Composable
fun InfoRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    GagaSettingsRow(
        title = title,
        subtitle = subtitle,
        leadingIcon = icon ?: Icons.Outlined.Info,
        leadingIconTint = MaterialTheme.colorScheme.onSurfaceVariant,
        onClick = onClick,
    )
    GagaDivider()
}

/** A tappable action row (e.g. "Clear search history", "Run network test"). */
@Composable
fun ActionRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    confirmation: String? = null,
    onClick: () -> Unit,
) {
    val notify = rememberSettingsNotifier()
    GagaSettingsRow(
        title = title,
        subtitle = subtitle,
        leadingIcon = icon,
        leadingIconTint = MaterialTheme.colorScheme.primary,
        onClick = {
            onClick()
            confirmation?.let(notify)
        },
    )
    GagaDivider()
}

/**
 * A row for a feature that is not implemented yet. It is deliberately NOT a
 * working toggle — the spec forbids controls that look functional but do
 * nothing. The "Soon" chip makes the unavailability explicit, and tapping the
 * row opens an honest explanation of what the feature will do once it ships, so
 * the row is informative rather than a silent dead end.
 */
@Composable
fun ComingSoonRow(title: String, subtitle: String? = null) {
    var open by remember { mutableStateOf(false) }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                Text(
                    buildString {
                        if (!subtitle.isNullOrBlank()) {
                            append(subtitle)
                            append("\n\n")
                        }
                        append("This is a planned feature. It is not active yet, and nothing on ")
                        append("this screen changes any real setting. It will appear here once it ")
                        append("has been implemented.")
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text("Got it") }
            },
        )
    }
    GagaSettingsRow(
        title = title,
        subtitle = subtitle,
        leadingIcon = Icons.Outlined.Schedule,
        leadingIconTint = MaterialTheme.colorScheme.onSurfaceVariant,
        onClick = { open = true },
        trailing = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(GagaDimens.space8),
            ) {
                Text(
                    text = "Soon",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = GagaDimens.space8, vertical = GagaDimens.space2),
                )
            }
        },
    )
    GagaDivider()
}

/**
 * A genuinely functional control for a not-yet-available area. Unlike the
 * [ComingSoonRow]s above it, this control *does* something real: it records the
 * user's interest on this device (through [SettingsCenterViewModel]) so the
 * screen can reflect it. The copy is deliberately honest about scope — it is a
 * local note of interest, not a promise of marketing messages.
 */
@Composable
fun EarlyAccessToggle(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    key: String? = null,
) {
    SettingsGroup("EARLY ACCESS") {
        ToggleRow(
            title = title,
            subtitle = if (checked) {
                "Saved on this device. This screen will show an update when it launches."
            } else {
                "Save your interest on this device."
            },
            checked = checked,
            onCheckedChange = onCheckedChange,
            icon = Icons.Outlined.NotificationsActive,
            key = key,
        )
    }
}

/** A short explanatory note shown above a group of controls. */
@Composable
fun SettingsNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space8),
    )
}

/**
 * A prominent banner used for the critical rules (AI never acts silently, SOS is
 * best-effort, backups are not end-to-end encrypted unless verified, …). Uses a
 * tinted surface so it reads as guidance, not a control.
 */
@Composable
fun SettingsBanner(text: String, tint: Color = MaterialTheme.colorScheme.primary) {
    Surface(
        color = tint.copy(alpha = 0.10f),
        shape = RoundedCornerShape(GagaDimens.space12),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GagaDimens.space16, vertical = GagaDimens.space8),
    ) {
        Row(modifier = Modifier.padding(GagaDimens.space12)) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = tint,
            )
            Spacer(Modifier.width(GagaDimens.space8))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
