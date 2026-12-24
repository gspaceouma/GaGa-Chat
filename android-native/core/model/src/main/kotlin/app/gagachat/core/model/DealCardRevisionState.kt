package app.gagachat.core.model

/**
 * Local projection of the append-only Deal Card activity stream.
 *
 * The server remains authoritative for membership and actor identity. This
 * reducer only applies already-authenticated events and rejects stale or
 * out-of-order revisions so the UI cannot accidentally confirm an old draft.
 */
data class DealCardRevisionState(
    val currentRevision: Int = 1,
    val confirmedBy: Set<String> = emptySet(),
    val declinedBy: Set<String> = emptySet(),
    val appliedEventKeys: Set<String> = emptySet(),
) {
    /** True only when every current conversation participant confirmed this revision. */
    fun isFullyConfirmed(participantIds: Set<String>): Boolean =
        participantIds.isNotEmpty() && participantIds.all { it in confirmedBy } &&
            participantIds.none { it in declinedBy }

    val hasDeclined: Boolean get() = declinedBy.isNotEmpty()

    fun apply(event: DealCardActivityEvent): DealCardRevisionState {
        if (event.dealId.isBlank() || event.actorId.isBlank() || event.revision < 1) return this
        if (event.eventId.isBlank()) return this
        val eventKey = event.eventId
        if (eventKey in appliedEventKeys) return this

        return when (event.type) {
            DealCardEventType.REVISION_PROPOSED -> {
                if (event.revision != currentRevision + 1) return this
                copy(
                    currentRevision = event.revision,
                    confirmedBy = emptySet(),
                    declinedBy = emptySet(),
                    appliedEventKeys = appliedEventKeys + eventKey,
                )
            }
            DealCardEventType.REVISION_CONFIRMED -> {
                if (event.revision != currentRevision) return this
                copy(
                    confirmedBy = confirmedBy + event.actorId,
                    declinedBy = declinedBy - event.actorId,
                    appliedEventKeys = appliedEventKeys + eventKey,
                )
            }
            DealCardEventType.REVISION_DECLINED -> {
                if (event.revision != currentRevision) return this
                copy(
                    declinedBy = declinedBy + event.actorId,
                    confirmedBy = confirmedBy - event.actorId,
                    appliedEventKeys = appliedEventKeys + eventKey,
                )
            }
        }
    }
}
