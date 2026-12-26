package app.gagachat.push

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PushPayloadTest {

    @Test
    fun parsesCurrentCamelCaseCallPayload() {
        val payload = PushPayload.from(
            mapOf(
                "type" to "incoming_call",
                "conversationId" to "conversation-1",
                "callId" to "call-1",
                "callerName" to "Caller",
                "callType" to "video",
            ),
        )

        assertEquals("incoming_call", payload.type)
        assertEquals("conversation-1", payload.conversationId)
        assertEquals("call-1", payload.callId)
        assertEquals("Caller", payload.callerName)
        assertTrue(payload.isVideo)
        assertFalse(payload.isGroup)
    }

    @Test
    fun parsesLegacySnakeCaseCallPayloadAndBooleanVideoFlag() {
        val payload = PushPayload.from(
            mapOf(
                "type" to "call",
                "chat_id" to "conversation-2",
                "call_id" to "call-2",
                "caller_name" to "Legacy caller",
                "is_video" to "TRUE",
            ),
        )

        assertEquals("conversation-2", payload.conversationId)
        assertEquals("call-2", payload.callId)
        assertEquals("Legacy caller", payload.callerName)
        assertTrue(payload.isVideo)
    }

    @Test
    fun acceptsLegacyCallTypeAndConversationAliases() {
        val payload = PushPayload.from(
            mapOf(
                "type" to "call",
                "conversation_id" to "conversation-3",
                "call_id" to "call-3",
                "call_type" to "VIDEO",
            ),
        )

        assertEquals("conversation-3", payload.conversationId)
        assertEquals("call-3", payload.callId)
        assertTrue(payload.isVideo)
    }

    @Test
    fun ignoresBlankIdentifiersInsteadOfRoutingToEmptyDestinations() {
        val payload = PushPayload.from(
            mapOf(
                "type" to "incoming_call",
                "conversationId" to " ",
                "conversation_id" to "",
                "callId" to "  ",
                "call_id" to "",
                "caller_name" to " ",
            ),
        )

        assertNull(payload.conversationId)
        assertNull(payload.callId)
        assertNull(payload.callerName)
        assertFalse(payload.isVideo)
    }

    @Test
    fun recognizesGroupFlagsAndGroupMessageTypes() {
        assertTrue(PushPayload.from(mapOf("isGroup" to "TRUE")).isGroup)
        assertTrue(PushPayload.from(mapOf("type" to "group")).isGroup)
        assertTrue(PushPayload.from(mapOf("type" to "group_message")).isGroup)
        assertFalse(PushPayload.from(mapOf("type" to "message")).isGroup)
    }
    @Test
    fun normalizesEventTypeCaseAndWhitespaceAndFlagValues() {
        val payload = PushPayload.from(
            mapOf(
                "type" to " INCOMING_CALL ",
                "callId" to " call-4 ",
                "conversationId" to " conversation-4 ",
                "callType" to " VIDEO ",
                "isGroup" to " TRUE ",
            ),
        )

        assertEquals("incoming_call", payload.type)
        assertEquals("call-4", payload.callId)
        assertEquals("conversation-4", payload.conversationId)
        assertTrue(payload.isVideo)
        assertTrue(payload.isGroup)
    }

}
