package app.gagachat.feature.groups

/**
 * Client-side guard for group avatar uploads. Server storage policies remain
 * authoritative; this prevents accidental oversized or non-image uploads.
 */
internal object GroupAvatarUploadPolicy {
    const val MAX_BYTES: Int = 8 * 1024 * 1024

    fun extensionFor(mimeType: String?): String? = when (
        mimeType?.substringBefore(';')?.trim()?.lowercase()
    ) {
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        else -> null
    }

    fun isValidSize(byteCount: Int): Boolean = byteCount in 1..MAX_BYTES
}
