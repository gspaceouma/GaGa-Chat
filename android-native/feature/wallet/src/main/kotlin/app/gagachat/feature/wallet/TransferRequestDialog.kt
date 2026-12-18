package app.gagachat.feature.wallet

import app.gagachat.core.model.*

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

@Composable
internal fun TransferRequestDialog(network:String,onDismiss:()->Unit) {
 var recipient by remember{mutableStateOf("")};var amount by remember{mutableStateOf("")};var draft by remember{mutableStateOf<WalletTransferDraft?>(null)};var error by remember{mutableStateOf<String?>(null)}
 val links=LocalUriHandler.current
 val symbol=when(network){"bsc"->"BNB";"bitcoin"->"BTC";else->"ETH"}
 AlertDialog(onDismissRequest=onDismiss,title={Text(if(draft==null)"Prepare $symbol transfer" else "Review wallet request")},text={
  Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
   Text("Network: ${WalletNetworks.labels[network]}")
   if(draft==null) {
    OutlinedTextField(value=recipient,onValueChange={recipient=it.take(100)},label={Text("Recipient address")})
    OutlinedTextField(value=amount,onValueChange={amount=it.take(40)},label={Text("Amount ($symbol)")},singleLine=true)
    Text("Native $symbol only. Token transfers and direct signing sessions are not connected.",style=MaterialTheme.typography.bodySmall)
   } else {
    draft?.let { d -> Text("${d.amount} $symbol");Text("To: ${d.recipient}") }
    Text("Your external wallet must verify the recipient, network, sending account, fee and total before you authorize. Opening it does not mean a transaction was sent.")
   }
   error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
  }
 },confirmButton={TextButton(onClick={
  if(draft==null) { runCatching { WalletTransferDraft(network,recipient.trim(),amount.trim()).also{it.uri()} }.onSuccess{draft=it;error=null}.onFailure{error=it.message?:"Invalid transfer"} }
  else { draft?.let { d -> runCatching { links.openUri(d.uri()) }.onSuccess{onDismiss()}.onFailure{error="No compatible wallet opened. Use your wallet app directly; nothing was sent by GaGa."} } }
 }){Text(if(draft==null)"Review" else "Open external wallet")}},dismissButton={TextButton(onClick=onDismiss){Text("Cancel")}})
}
