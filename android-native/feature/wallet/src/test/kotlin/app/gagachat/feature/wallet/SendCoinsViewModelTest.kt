package app.gagachat.feature.wallet

import app.gagachat.core.common.result.AppResult
import app.gagachat.core.data.repository.FriendsRepository
import app.gagachat.core.data.repository.WalletRepository
import app.gagachat.core.model.Friend
import app.gagachat.core.model.Wallet
import app.gagachat.core.model.User
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SendCoinsViewModelTest {
    @Test fun repeatedConfirmationBeforeCoroutineRunsSendsOnce() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val wallet = mockk<WalletRepository>()
            val friends = mockk<FriendsRepository>(relaxed = true)
            every { friends.friends } returns MutableStateFlow(emptyList<Friend>())
            // The view model now binds the real wallet record for the balance
            // hint, so the non-relaxed mock must answer those calls.
            every { wallet.wallet } returns MutableStateFlow<Wallet?>(null)
            coEvery { wallet.refresh() } returns AppResult.Success(Unit)
            coEvery { wallet.sendCoins(any(), any(), any(), any()) } returns app.gagachat.core.common.result.AppResult.Success(app.gagachat.core.model.Wallet("wallet", "sender", 90))
            val friend = mockk<Friend>()
            val user = mockk<User>()
            every { friend.user } returns user
            every { user.id } returns "recipient"
            every { user.displayName } returns "Recipient"
            val vm = SendCoinsViewModel(wallet, friends, mockk(relaxed = true))
            vm.select(friend)
            vm.onAmountChange("10")
            vm.requestConfirmation()
            vm.send {}
            vm.send {}
            runCurrent()
            coVerify(exactly = 1) { wallet.sendCoins("recipient", "Recipient", 10, null) }
        } finally { Dispatchers.resetMain() }
    }

    @Test fun sendWithoutConfirmationDoesNotCallRepository() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val wallet = mockk<WalletRepository>()
            val friends = mockk<FriendsRepository>(relaxed = true)
            every { friends.friends } returns MutableStateFlow(emptyList<Friend>())
            every { wallet.wallet } returns MutableStateFlow<Wallet?>(null)
            coEvery { wallet.refresh() } returns AppResult.Success(Unit)
            val friend = mockk<Friend>()
            val vm = SendCoinsViewModel(wallet, friends, mockk(relaxed = true))
            vm.select(friend)
            vm.onAmountChange("10")
            vm.send {}
            runCurrent()
            coVerify(exactly = 0) { wallet.sendCoins(any(), any(), any(), any()) }
        } finally { Dispatchers.resetMain() }
    }

    @Test fun conversationRecipientIsSelectedWhenFriendsLoad() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val wallet = mockk<WalletRepository>()
            val friendFlow = MutableStateFlow(emptyList<Friend>())
            val friends = mockk<FriendsRepository>(relaxed = true)
            every { friends.friends } returns friendFlow
            every { wallet.wallet } returns MutableStateFlow<Wallet?>(null)
            coEvery { wallet.refresh() } returns AppResult.Success(Unit)

            val friend = mockk<Friend>()
            val user = mockk<User>()
            every { friend.user } returns user
            every { user.id } returns "chat-recipient"

            val vm = SendCoinsViewModel(wallet, friends, mockk(relaxed = true))
            vm.selectRecipient("chat-recipient")
            runCurrent()
            assertNull(vm.state.value.selected)

            friendFlow.value = listOf(friend)
            runCurrent()
            vm.selectRecipient("chat-recipient")
            assertEquals("chat-recipient", vm.state.value.selected?.user?.id)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test fun incompleteTransferResultReleasesSendingState() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val wallet = mockk<WalletRepository>()
            val friends = mockk<FriendsRepository>(relaxed = true)
            every { friends.friends } returns MutableStateFlow(emptyList<Friend>())
            every { wallet.wallet } returns MutableStateFlow<Wallet?>(null)
            coEvery { wallet.refresh() } returns AppResult.Success(Unit)
            coEvery { wallet.sendCoins(any(), any(), any(), any()) } returns AppResult.Loading

            val friend = mockk<Friend>()
            val user = mockk<User>()
            every { friend.user } returns user
            every { user.id } returns "recipient"
            every { user.displayName } returns "Recipient"

            val vm = SendCoinsViewModel(wallet, friends, mockk(relaxed = true))
            vm.select(friend)
            vm.onAmountChange("10")
            vm.requestConfirmation()
            vm.send {}
            runCurrent()

            assertFalse(vm.state.value.isSending)
            assertNotNull(vm.state.value.error)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test fun exceedsBalanceOnlyWhenRealBalanceIsKnown() {
        // No balance loaded yet: never warn, because we do not know.
        val unknown = SendCoinsUiState(amountText = "500", availableCoins = null)
        assertFalse(unknown.exceedsBalance)

        // Real balance known and amount is above it.
        val over = SendCoinsUiState(amountText = "500", availableCoins = 100)
        assertTrue(over.exceedsBalance)

        // Equal to the balance is allowed.
        val exact = SendCoinsUiState(amountText = "100", availableCoins = 100)
        assertFalse(exact.exceedsBalance)
    }
}
