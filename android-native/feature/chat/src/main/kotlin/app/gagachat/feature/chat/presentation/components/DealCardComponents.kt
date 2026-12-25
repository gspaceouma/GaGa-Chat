package app.gagachat.feature.chat.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gagachat.core.model.DealCardPayload
import app.gagachat.core.model.DealCardValidator
import java.util.UUID

@Composable
fun DealCardComposerDialog(
    onDismiss: () -> Unit,
    onSend: (DealCardPayload) -> Unit,
) {
    var itemName by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("1") }
    var unit by remember { mutableStateOf("") }
    var unitPrice by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("BDT") }
    var deliveryDate by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var validationMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Deal Card") },
        text = {
            Column(
                modifier = Modifier.widthIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Share clear terms with the other chat participants.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(itemName, { itemName = it; validationMessage = null },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Item or service *") },
                    singleLine = true)
                OutlinedTextField(description, { description = it },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Description") },
                    minLines = 2, maxLines = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(quantity, { quantity = it; validationMessage = null },
                        modifier = Modifier.weight(1f), label = { Text("Quantity *") },
                        singleLine = true)
                    OutlinedTextField(unit, { unit = it },
                        modifier = Modifier.weight(1f), label = { Text("Unit") },
                        singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(unitPrice, { unitPrice = it; validationMessage = null },
                        modifier = Modifier.weight(1f), label = { Text("Unit price *") },
                        singleLine = true)
                    OutlinedTextField(currency, { currency = it.uppercase().take(3); validationMessage = null },
                        modifier = Modifier.weight(1f), label = { Text("Currency *") },
                        singleLine = true)
                }
                OutlinedTextField(deliveryDate, { deliveryDate = it },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Delivery date (YYYY-MM-DD)") },
                    singleLine = true)
                OutlinedTextField(notes, { notes = it },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Notes") },
                    minLines = 2, maxLines = 3)
                validationMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "A Deal Card is a discussion record, not an invoice, payment, escrow, or legal contract.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val card = DealCardPayload(
                    dealId = UUID.randomUUID().toString(),
                    itemName = itemName.trim(),
                    description = description.trim().ifEmpty { null },
                    quantity = quantity.trim(),
                    unit = unit.trim().ifEmpty { null },
                    unitPrice = unitPrice.trim(),
                    currency = currency.trim().uppercase(),
                    deliveryDate = deliveryDate.trim().ifEmpty { null },
                    notes = notes.trim().ifEmpty { null },
                )
                val errors = DealCardValidator.validate(card)
                if (errors.isNotEmpty()) {
                    validationMessage = errors.first()
                } else {
                    onSend(card)
                }
            }) { Text("Send Deal Card") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun DealCardBubble(
    card: DealCardPayload,
    isOutgoing: Boolean,
) {
    val total = runCatching { card.totalPrice().stripTrailingZeros().toPlainString() }
        .getOrDefault("—")
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = if (isOutgoing) 0.18f else 0.72f),
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("DEAL CARD · REVISION ${card.revision}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold)
            Text(card.itemName, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
            card.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Quantity", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(listOfNotNull(card.quantity, card.unit).joinToString(" "))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Unit price", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${card.currency} ${card.unitPrice}")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Total", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${card.currency} $total", fontWeight = FontWeight.Bold)
            }
            card.deliveryDate?.let {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Delivery", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(it)
                }
            }
            card.notes?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            Text("Discussion record only · no payment or contract",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
