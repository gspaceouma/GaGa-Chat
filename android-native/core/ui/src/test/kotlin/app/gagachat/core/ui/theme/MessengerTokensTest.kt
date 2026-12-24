package app.gagachat.core.ui.theme

import app.gagachat.core.model.MessageStatus
import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Guards the Messenger design language at the data layer.
 *
 * These helpers drive user-visible text ("Delivered", "1/3", "100 MB"), so a
 * regression here is a product bug even though nothing renders in the test.
 */
class MessengerTokensTest {

    @Test
    fun `every message status has a distinct human caption`() {
        val captions = MessageStatus.entries.map(::messageStatusCaption)
        assertThat(captions).hasSize(MessageStatus.entries.size)
        assertThat(captions.toSet()).hasSize(MessageStatus.entries.size)
        captions.forEach { caption ->
            assertThat(caption).isNotEmpty()
            // A caption is a word, not a code or an enum name.
            assertThat(caption).doesNotContain("_")
        }
    }

    @Test
    fun `failed caption tells the user the message can be retried`() {
        assertThat(messageStatusCaption(MessageStatus.FAILED)).contains("retry")
        assertThat(messageStatusIsError(MessageStatus.FAILED)).isTrue()
    }

    @Test
    fun `only failure is rendered as an error`() {
        MessageStatus.entries
            .filter { it != MessageStatus.FAILED }
            .forEach { assertThat(messageStatusIsError(it)).isFalse() }
    }

    @Test
    fun `setup checklist points at exactly one current step`() {
        val steps = walletSetupSteps(
            identityVerified = false,
            hasFunds = false,
            hasCard = false,
            cardAvailable = true,
        )
        assertThat(steps).hasSize(3)
        assertThat(steps.count { it.current }).isEqualTo(1)
        assertThat(steps.first().current).isTrue()
        assertThat(walletSetupLabel(steps)).isEqualTo("1/3")
    }

    @Test
    fun `setup checklist never skips an unfinished earlier step`() {
        val steps = walletSetupSteps(
            identityVerified = false,
            hasFunds = true,
            hasCard = true,
            cardAvailable = true,
        )
        // Funds and card are done, but identity is not: identity is the only
        // current step and progress is still 1 of 3.
        assertThat(steps.first { it.current }.id).isEqualTo("identity")
        assertThat(walletSetupProgress(steps)).isEqualTo(1)
    }

    @Test
    fun `setup checklist reports completion when every step is done`() {
        val steps = walletSetupSteps(
            identityVerified = true,
            hasFunds = true,
            hasCard = true,
            cardAvailable = true,
        )
        assertThat(steps.none { it.current }).isTrue()
        assertThat(walletSetupProgress(steps)).isEqualTo(3)
        assertThat(walletSetupLabel(steps)).isEqualTo("3/3")
    }

    @Test
    fun `unavailable card step says so instead of promising a card`() {
        val steps = walletSetupSteps(
            identityVerified = true,
            hasFunds = true,
            hasCard = false,
            cardAvailable = false,
        )
        val card = steps.first { it.id == "card" }
        assertThat(card.subtitle).contains("not available")
    }

    @Test
    fun `attachment sizes use decimal units and stay compact`() {
        assertThat(formatAttachmentSize(0)).isEqualTo("0 KB")
        assertThat(formatAttachmentSize(999)).isEqualTo("1.0 KB")
        assertThat(formatAttachmentSize(12_000)).isEqualTo("12 KB")
        assertThat(formatAttachmentSize(1_500_000)).isEqualTo("1.5 MB")
        assertThat(formatAttachmentSize(100_000_000)).isEqualTo("100 MB")
    }

    @Test
    fun `gradient lists are non-empty and safe to index modulo`() {
        assertThat(MessengerTokens.quickActionGradients).isNotEmpty()
        assertThat(MessengerTokens.walletActionGradients).hasSize(4)
        MessengerTokens.quickActionGradients.forEach { stops ->
            assertThat(stops).hasSize(2)
        }
        assertThat(MessengerTokens.lightCanvas).hasSize(3)
        assertThat(MessengerTokens.darkCanvas).hasSize(3)
    }

    @Test
    fun `brand actions use the exact GaGa logo green and neutral chat canvas`() {
        assertThat(MessengerTokens.quickActionGradients.first()).containsExactly(
            Color(0xFF00C300), Color(0xFF00C300),
        ).inOrder()
        assertThat(MessengerTokens.walletActionGradients.first()).containsExactly(
            Color(0xFF00C300), Color(0xFF00C300),
        ).inOrder()
        assertThat(MessengerTokens.darkCanvas).containsExactly(
            Color(0xFF111111), Color(0xFF1A1A1A), Color(0xFF202020),
        ).inOrder()
        assertThat(MessengerTokens.lightCanvas).contains(
            Color(0xFFF1F2F1),
        )
    }

    @Test
    fun `tokens keep the reference rhythm`() {
        assertThat(MessengerTokens.cardRadiusDp).isEqualTo(24)
        assertThat(MessengerTokens.pillRadiusDp).isEqualTo(26)
        assertThat(MessengerTokens.quickActionDp).isEqualTo(38)
        assertThat(MessengerTokens.walletActionDp).isEqualTo(56)
    }
}
