package app.gagachat.feature.calls.presentation

/**
 * Returns a safe, user-facing message for a failed call-history refresh.
 * The server exception is intentionally not included because it may contain
 * project URLs, request details, or backend response bodies.
 */
internal fun callHistorySyncFailureMessage(hasCachedHistory: Boolean): String =
    if (hasCachedHistory) {
        "Call history sync is temporarily unavailable. Showing saved calls on this device."
    } else {
        "Call history is temporarily unavailable. Check again later."
    }
