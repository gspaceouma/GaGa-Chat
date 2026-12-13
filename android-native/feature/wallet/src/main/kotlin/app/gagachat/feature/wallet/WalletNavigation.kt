package app.gagachat.feature.wallet

import android.net.Uri
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument

/** Routes for the Wallet feature (Master Spec §C). */
object WalletRoutes {
    const val WALLET = "wallet"
    const val SEND = "wallet/send"
    const val ACTIVITY = "wallet/activity"

    fun sendTo(recipientId: String): String = "$SEND?recipientId=${Uri.encode(recipientId)}"
}

/**
 * Registers the Wallet graph. The coin wallet is backed by the LIVE `wallets`
 * table (one row per user) and the `transactions` jsonb ledger, so balance and
 * activity are authoritative on the server and shared across devices.
 */
fun NavGraphBuilder.walletGraph(navController: NavController, onOpenSecurity: () -> Unit = {}) {
    composable(WalletRoutes.WALLET) {
        WalletScreen(
            onSendCoins = { navController.navigate(WalletRoutes.SEND) },
            onActivity = { navController.navigate(WalletRoutes.ACTIVITY) },
            onOpenSecurity = onOpenSecurity,
            onBack = { navController.popBackStack() },
        )
    }
    composable(WalletRoutes.ACTIVITY) { WalletActivityScreen(onBack = { navController.popBackStack() }) }
    composable(
        route = "${WalletRoutes.SEND}?recipientId={recipientId}",
        arguments = listOf(navArgument("recipientId") {
            type = NavType.StringType
            defaultValue = ""
        }),
    ) { entry ->
        SendCoinsScreen(
            initialRecipientId = entry.arguments?.getString("recipientId").orEmpty(),
            onSent = { navController.popBackStack() },
            onBack = { navController.popBackStack() },
        )
    }
}
