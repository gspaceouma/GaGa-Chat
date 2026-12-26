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
    /** Incoming-call work is deduplicated by the normalized server call id. */
    val isIncomingCall: Boolean
        get() = type == "call" || type == "incoming_call"

    companion object {
        fun from(data: Map<String, String>): PushPayload {
            val type = data["type"]?.trim()?.lowercase()?.takeIf(String::isNotEmpty)
            val conversationId = firstNonBlank(
                data["conversationId"],
                data["conversation_id"],
                data["chatId"],
                data["chat_id"],
            )
            val callId = firstNonBlank(data["callId"], data["call_id"])
            val callerName = firstNonBlank(data["callerName"], data["caller_name"])
            val isVideo = data["callType"].isVideoValue() ||
                data["call_type"].isVideoValue() ||
                data["is_video"].isTrueValue()
            val isGroup = data["isGroup"].isTrueValue() ||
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

        private fun String?.isVideoValue(): Boolean = this?.trim().equals("video", ignoreCase = true)

        private fun String?.isTrueValue(): Boolean = this?.trim().equals("true", ignoreCase = true)

        private fun firstNonBlank(vararg values: String?): String? =
            values.firstOrNull { !it.isNullOrBlank() }?.trim()
    }
}
