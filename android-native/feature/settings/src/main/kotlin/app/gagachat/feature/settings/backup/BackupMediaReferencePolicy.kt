package app.gagachat.feature.settings.backup

import java.net.URI
import java.util.UUID

/**
 * Strict parser for durable Supabase Storage URLs included in account exports.
 *
 * This is a validation boundary only: it does not download objects or grant access.
 * Every object must still be fetched with the caller's JWT so Storage RLS can
 * re-authorize the current account at transfer time.
 */
internal object BackupMediaReferencePolicy {
    private val allowedBuckets = setOf("chat-media", "voice-messages")

    data class Reference(
        val bucket: String,
        val objectPath: String,
        val ownerId: String,
    )

    /**
     * Accepts only the configured Supabase Storage origin, the two private chat
     * buckets, and a path whose owner segment matches the referenced message sender.
     * Query strings and fragments are rejected: backup manifests must never capture
     * signed URLs or bearer-capability tokens.
     */
    fun parse(
        durableUrl: String,
        storageBaseUrl: String,
        expectedOwnerId: String,
    ): Reference? {
        if (durableUrl.isBlank() || expectedOwnerId.isBlank()) return null
        val base = runCatching { URI(storageBaseUrl.trimEnd('/')) }.getOrNull() ?: return null
        val uri = runCatching { URI(durableUrl) }.getOrNull() ?: return null

        if (base.scheme != "https" || base.host.isNullOrBlank() || base.rawUserInfo != null ||
            base.rawQuery != null || base.rawFragment != null
        ) return null
        if (uri.scheme != "https" || !uri.host.equals(base.host, ignoreCase = true) ||
            uri.port != base.port || uri.rawUserInfo != null || uri.rawQuery != null ||
            uri.rawFragment != null
        ) return null

        val basePath = base.rawPath.orEmpty().trimEnd('/')
        val expectedPrefix = "$basePath/object/public/"
        val rawPath = uri.rawPath ?: return null
        if (!rawPath.startsWith(expectedPrefix)) return null

        val remainder = rawPath.removePrefix(expectedPrefix)
        val segments = remainder.split('/')
        if (segments.size < 2 || segments.size > 12 ||
            segments.any { it.isBlank() || it == "." || it == ".." || '%' in it || '\\' in it }
        ) return null

        val bucket = segments.first()
        if (bucket !in allowedBuckets) return null
        val objectSegments = segments.drop(1)
        val ownerId = when {
            isUuid(objectSegments.first()) -> objectSegments.first()
            objectSegments.size >= 2 && objectSegments.first() == "messages" &&
                isUuid(objectSegments[1]) -> objectSegments[1]
            else -> return null
        }
        if (!ownerId.equals(expectedOwnerId, ignoreCase = true)) return null

        val objectPath = objectSegments.joinToString("/")
        if (objectPath.length > 1024 || objectPath.any { it.isISOControl() }) return null
        return Reference(bucket = bucket, objectPath = objectPath, ownerId = ownerId)
    }

    private fun isUuid(value: String): Boolean =
        runCatching { UUID.fromString(value).toString().equals(value, ignoreCase = true) }.getOrDefault(false)
}
