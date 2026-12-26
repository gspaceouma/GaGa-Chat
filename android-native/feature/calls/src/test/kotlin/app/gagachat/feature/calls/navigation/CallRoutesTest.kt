package app.gagachat.feature.calls.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class CallRoutesTest {

    @Test
    fun incomingCallRouteCarriesAcceptNotificationAction() {
        assertEquals(
            "call/incoming?conversationId=conversation-1&callId=call-1&video=true&action=accept",
            CallRoutes.incomingCall(
                conversationId = "conversation-1",
                callId = "call-1",
                isVideo = true,
                action = CallRoutes.ACTION_ACCEPT,
            ),
        )
    }

    @Test
    fun incomingCallRouteCarriesDeclineNotificationAction() {
        assertEquals(
            "call/incoming?conversationId=conversation-1&callId=call-1&video=false&action=decline",
            CallRoutes.incomingCall(
                conversationId = "conversation-1",
                callId = "call-1",
                isVideo = false,
                action = CallRoutes.ACTION_DECLINE,
            ),
        )
    }

    @Test
    fun incomingCallRouteLeavesUserInitiatedTapWithoutAction() {
        assertEquals(
            "call/incoming?conversationId=conversation-1&callId=call-1&video=false&action=",
            CallRoutes.incomingCall(
                conversationId = "conversation-1",
                callId = "call-1",
                isVideo = false,
            ),
        )
    }
}
