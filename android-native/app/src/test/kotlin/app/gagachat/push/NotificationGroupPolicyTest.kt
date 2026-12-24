package app.gagachat.push

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class NotificationGroupPolicyTest {
    @Test
    fun differentConversationsHaveIndependentStableGroups() {
        val first = NotificationGroupPolicy.groupKey("conversation-a")
        val second = NotificationGroupPolicy.groupKey("conversation-b")
        assertNotEquals(first, second)
        assertEquals(first, NotificationGroupPolicy.groupKey("conversation-a"))
    }

    @Test
    fun summaryIdsAreStableAndSeparateFromMessageIds() {
        val conversationId = "conversation-a"
        val summaryId = NotificationGroupPolicy.summaryNotificationId(conversationId)
        assertEquals(summaryId, NotificationGroupPolicy.summaryNotificationId(conversationId))
        assertNotEquals(NotificationGroupPolicy.messageNotificationId(conversationId), summaryId)
        assertNotEquals(
            NotificationGroupPolicy.summaryNotificationId("conversation-a"),
            NotificationGroupPolicy.summaryNotificationId("conversation-b"),
        )
    }
}
