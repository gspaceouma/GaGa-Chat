package app.gagachat.feature.settings.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupMediaReferencePolicyTest {
    private val base = "https://project.supabase.co/storage/v1"
    private val owner = "7a2c8c48-0e7b-4a50-9d44-2c57e6c3a8b1"

    @Test
    fun acceptsOwnedPrivateChatMediaReference() {
        val result = BackupMediaReferencePolicy.parse(
            "https://project.supabase.co/storage/v1/object/public/chat-media/$owner/upload-123.jpg",
            base,
            owner,
        )
        assertEquals("chat-media", result?.bucket)
        assertEquals("$owner/upload-123.jpg", result?.objectPath)
        assertEquals(owner, result?.ownerId)
    }

    @Test
    fun acceptsLegacyMessagesOwnerPath() {
        val result = BackupMediaReferencePolicy.parse(
            "https://project.supabase.co/storage/v1/object/public/voice-messages/messages/$owner/voice.opus",
            base,
            owner,
        )
        assertEquals("voice-messages", result?.bucket)
        assertEquals("messages/$owner/voice.opus", result?.objectPath)
    }

    @Test
    fun rejectsForeignOriginAndPublicBuckets() {
        assertNull(BackupMediaReferencePolicy.parse(
            "https://attacker.example/storage/v1/object/public/chat-media/$owner/file.jpg", base, owner,
        ))
        assertNull(BackupMediaReferencePolicy.parse(
            "https://project.supabase.co/storage/v1/object/public/avatars/$owner/avatar.jpg", base, owner,
        ))
    }

    @Test
    fun rejectsWrongOwnerAndSignedUrlQuery() {
        assertNull(BackupMediaReferencePolicy.parse(
            "https://project.supabase.co/storage/v1/object/public/chat-media/$owner/file.jpg",
            base,
            "3d6a8b8d-0e2f-4a8a-9b1f-5e1d4b0d8c2a",
        ))
        assertNull(BackupMediaReferencePolicy.parse(
            "https://project.supabase.co/storage/v1/object/public/chat-media/$owner/file.jpg?token=secret",
            base,
            owner,
        ))
    }

    @Test
    fun rejectsMalformedAndTraversalPaths() {
        assertNull(BackupMediaReferencePolicy.parse(
            "https://project.supabase.co/storage/v1/object/public/chat-media/../other/file.jpg", base, owner,
        ))
        assertNull(BackupMediaReferencePolicy.parse(
            "https://project.supabase.co/storage/v1/object/public/chat-media/%2e%2e/file.jpg", base, owner,
        ))
        assertNull(BackupMediaReferencePolicy.parse(
            "https://project.supabase.co/storage/v1/object/public/chat-media/not-a-user/file.jpg", base, owner,
        ))
    }
}
