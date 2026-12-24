package app.gagachat.feature.chat.presentation

import app.gagachat.core.model.SplitBillMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartActionDetectorTest {
    @Test
    fun moneySuggestsSplitAndExtractsCurrency() {
        val result = SmartActionDetector.detect("Rahim paid ৳2,400 for dinner.", isGroup = true)
        assertTrue(result.any { it.kind == SmartActionKind.SPLIT_BILL })
        assertEquals("2400", SmartActionDetector.money("Rahim paid ৳2,400")?.amountText)
        assertEquals("BDT", SmartActionDetector.money("Rahim paid ৳2,400")?.currency)
        assertEquals(listOf(60000L, 60000L, 60000L, 60000L), SplitBillMath.equalShares(240000L, 4))
    }

    @Test
    fun mapLinkSuggestsLocationAction() {
        val result = SmartActionDetector.detect("Meet here https://maps.app.goo.gl/abc123", isGroup = true)
        assertTrue(result.any { it.kind == SmartActionKind.LOCATION })
    }

    @Test
    fun groupQuestionSuggestsPoll() {
        val result = SmartActionDetector.detect("Which day should we meet?", isGroup = true)
        assertTrue(result.any { it.kind == SmartActionKind.POLL })
    }

    @Test
    fun dailyLifeSuggestionsAreNotExposedInChat() {
        val messages = listOf(
            "We have class tomorrow at 10 am.",
            "Please send the quotation to Karim.",
            "Rahim recorded an expense of ৳2,400.",
            "আগামীকাল ক্লাস আছে সকাল ১০টায়",
            "请记得明天发送报价",
        )
        messages.forEach { message ->
            assertTrue(SmartActionDetector.detect(message, isGroup = false).isEmpty())
        }
    }

    @Test
    fun friendlyConversationDoesNotBecomeAnUnrequestedAction() {
        val message = "What a beautiful day, I loved our conversations yesterday."
        assertTrue(SmartActionDetector.detect(message, isGroup = false).isEmpty())
    }

    @Test
    fun blankTextHasNoSuggestions() {
        assertTrue(SmartActionDetector.detect("   ", isGroup = true).isEmpty())
    }
}
