package app.gagachat.push

/**
 * Canonical, transport-independent view of the FCM data fields consumed by
 * notification routing. Both PushHandler and DeepLinkRouter use this parser so
 * legacy snake_case and current camelCase payloads cannot drift apart.
 */
internal data class PushPayload(
    val type: String?,
    val conversationId: String?,
    val callId: String?,
    val callerName: String?,
    val isVideo: Boolean,
    val isGroup: Boolean,
) {
    companion object {
        fun from(data: Map<String, String>): PushPayload {
            val type = data["type"]?.trim()?.takeIf(String::isNotEmpty)
            val conversationId = firstNonBlank(
                data["conversationId"],
                data["conversation_id"],
                data["chatId"],
                data["chat_id"],
            )
            val callId = firstNonBlank(data["callId"], data["call_id"])
            val callerName = firstNonBlank(data["callerName"], data["caller_name"])
            val isVideo = data["callType"].equals("video", ignoreCase = true) ||
                data["call_type"].equals("video", ignoreCase = true) ||
                data["is_video"].equals("true", ignoreCase = true)
            val isGroup = data["isGroup"].equals("true", ignoreCase = true) ||
                type == "group" || type == "group_message"

            return PushPayload(
                type = type,
                conversationId = conversationId,
                callId = callId,
                callerName = callerName,
                isVideo = isVideo,
                isGroup = isGroup,
            )
        }

        private fun firstNonBlank(vararg values: String?): String? =
            values.firstOrNull { !it.isNullOrBlank() }?.trim()
    }
}
