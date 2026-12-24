package app.gagachat.feature.wallet

import app.gagachat.core.model.CoinActivity
import app.gagachat.core.model.CoinActivityType
import app.gagachat.core.model.Wallet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletInsightsTest {
    @Test
    fun derivesMonthlyTotalsOnlyFromEntriesInTheCurrentMonth() {
        val monthStart = startOfCurrentMonthMillis()
        val wallet = Wallet(id = "wallet-id", userId = "user-id")
        val entries = listOf(
            CoinActivity("received", CoinActivityType.RECEIVED, 20, createdAt = monthStart + 1),
            CoinActivity("sent", CoinActivityType.SENT, 5, createdAt = monthStart + 2),
            CoinActivity("topup", CoinActivityType.TOPUP, 10, createdAt = monthStart + 3),
            CoinActivity("older", CoinActivityType.RECEIVED, 100, createdAt = monthStart - 1),
        )

        val insights = WalletUi(wallet, entries).insights

        assertEquals(30L, insights.receivedThisMonth)
        assertEquals(5L, insights.sentThisMonth)
        assertEquals(25L, insights.netThisMonth)
        assertEquals(3, insights.monthCount)
        assertEquals(4, insights.loadedCount)
        assertEquals(20L, insights.largestIncoming)
    }

    @Test
    fun walletStatementLabelsLoadedRecordsAndIncludesTransactionReferences() {
        val entry = CoinActivity(
            id = "ledger-ref-123",
            type = CoinActivityType.SENT,
            amount = 42,
            createdAt = 0,
            counterpartyName = "Alex",
            note = "private note must not be exported",
            counterpartyId = "private-user-id",
        )

        val statement = formatWalletStatement(listOf(entry))

        assertTrue(statement.contains("currently loaded"))
        assertTrue(statement.contains("Sent to Alex"))
        assertTrue(statement.contains("Amount: 42 coins"))
        assertTrue(statement.contains("Reference: ledger-ref-123"))
        assertFalse(statement.contains("private note must not be exported"))
        assertFalse(statement.contains("private-user-id"))
    }

    @Test
    fun walletStatementForEmptyActivityIsEmpty() {
        assertEquals("", formatWalletStatement(emptyList()))
    }
}
