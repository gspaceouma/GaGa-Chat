package app.gagachat.push

/**
 * Stable notification identities for a conversation. A separate Android group
 * prevents messages from unrelated chats from collapsing into one inbox item.
 */
internal object NotificationGroupPolicy {
    private const val GROUP_PREFIX = "gaga_messages_group"
    private const val SUMMARY_ID_SALT = 0x6A6A0001

    fun groupKey(conversationId: String): String = "$GROUP_PREFIX:$conversationId"

    fun messageNotificationId(conversationId: String): Int = conversationId.hashCode()

    fun summaryNotificationId(conversationId: String): Int =
        groupKey(conversationId).hashCode() xor SUMMARY_ID_SALT
}
