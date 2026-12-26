package app.gagachat.feature.calls.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallRoutesTest {

    @Test
    fun acceptsOnlyAcceptNotificationAction() {
        assertEquals(CallRoutes.ACTION_ACCEPT, CallRoutes.validIncomingAction("accept"))
    }

    @Test
    fun acceptsOnlyDeclineNotificationAction() {
        assertEquals(CallRoutes.ACTION_DECLINE, CallRoutes.validIncomingAction("decline"))
    }

    @Test
    fun ignoresUnknownOrMissingNotificationActions() {
        assertNull(CallRoutes.validIncomingAction(null))
        assertNull(CallRoutes.validIncomingAction(""))
        assertNull(CallRoutes.validIncomingAction("answer"))
        assertNull(CallRoutes.validIncomingAction("ACCEPT"))
    }
}
