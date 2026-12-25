package app.gagachat.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DealCardRevisionStateTest {
    private fun event(revision: Int, type: DealCardEventType, actor: String = "buyer") =
        DealCardActivityEvent(
            eventId = "${revision}-${type.name}-${actor}",
            dealId = "deal-123",
            revision = revision,
            type = type,
            actorId = actor,
        )

    @Test fun confirmationIsScopedToCurrentRevision() {
        val initial = DealCardRevisionState()
        assertEquals(initial, initial.apply(event(2, DealCardEventType.REVISION_CONFIRMED)))
        val confirmed = initial.apply(event(1, DealCardEventType.REVISION_CONFIRMED))
        assertTrue("buyer" in confirmed.confirmedBy)
        assertTrue(confirmed.isFullyConfirmed(setOf("buyer")))
        assertFalse(confirmed.isFullyConfirmed(setOf("buyer", "seller")))
    }

    @Test fun proposalCreatesNewRevisionAndResetsPreviousDecisions() {
        val confirmed = DealCardRevisionState().apply(event(1, DealCardEventType.REVISION_CONFIRMED))
        val revised = confirmed.apply(event(2, DealCardEventType.REVISION_PROPOSED, "seller"))
        assertEquals(2, revised.currentRevision)
        assertTrue(revised.confirmedBy.isEmpty())
        assertTrue(revised.declinedBy.isEmpty())
    }

    @Test fun duplicateEventsAreIdempotent() {
        val state = DealCardRevisionState().apply(event(1, DealCardEventType.REVISION_CONFIRMED))
        assertEquals(state, state.apply(event(1, DealCardEventType.REVISION_CONFIRMED)))
    }

    @Test fun declineReplacesSameActorsEarlierConfirmation() {
        val confirmed = DealCardRevisionState().apply(event(1, DealCardEventType.REVISION_CONFIRMED))
        val declined = confirmed.apply(event(1, DealCardEventType.REVISION_DECLINED))
        assertFalse("buyer" in declined.confirmedBy)
        assertTrue("buyer" in declined.declinedBy)
        assertTrue(declined.hasDeclined)
    }

    @Test fun actorCanChangeDecisionUsingANewEventId() {
        val confirmed = DealCardRevisionState().apply(event(1, DealCardEventType.REVISION_CONFIRMED))
        val declined = confirmed.apply(event(1, DealCardEventType.REVISION_DECLINED))
        val reconfirmed = declined.apply(event(1, DealCardEventType.REVISION_CONFIRMED).copy(eventId = "confirmation-again"))
        assertTrue("buyer" in reconfirmed.confirmedBy)
        assertFalse("buyer" in reconfirmed.declinedBy)
    }

    @Test fun proposalMustBeExactlyNextRevision() {
        val initial = DealCardRevisionState()
        assertEquals(initial, initial.apply(event(3, DealCardEventType.REVISION_PROPOSED)))
    }
}
