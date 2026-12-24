package app.gagachat.feature.calls.presentation

import org.junit.Assert.assertEquals
import org.junit.Test

class CallHistorySyncFailureMessageTest {
    @Test
    fun cachedHistoryMessageExplainsThatSavedCallsRemainAvailable() {
        assertEquals(
            "Call history sync is temporarily unavailable. Showing saved calls on this device.",
            callHistorySyncFailureMessage(hasCachedHistory = true),
        )
    }

    @Test
    fun emptyHistoryMessageDoesNotClaimThatCallsAreCached() {
        assertEquals(
            "Call history is temporarily unavailable. Check again later.",
            callHistorySyncFailureMessage(hasCachedHistory = false),
        )
    }
}
