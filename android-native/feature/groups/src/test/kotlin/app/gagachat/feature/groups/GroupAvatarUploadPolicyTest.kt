package app.gagachat.feature.groups

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupAvatarUploadPolicyTest {
    @Test
    fun acceptsOnlyExplicitlySupportedImageTypes() {
        assertEquals("jpg", GroupAvatarUploadPolicy.extensionFor("image/jpeg"))
        assertEquals("png", GroupAvatarUploadPolicy.extensionFor("image/png"))
        assertEquals("webp", GroupAvatarUploadPolicy.extensionFor("image/webp"))
        assertEquals("gif", GroupAvatarUploadPolicy.extensionFor("image/gif"))
        assertEquals("jpg", GroupAvatarUploadPolicy.extensionFor("IMAGE/JPEG"))
        assertEquals("png", GroupAvatarUploadPolicy.extensionFor("image/png; charset=binary"))
        assertEquals(null, GroupAvatarUploadPolicy.extensionFor("image/svg+xml"))
        assertEquals(null, GroupAvatarUploadPolicy.extensionFor("application/octet-stream"))
        assertEquals(null, GroupAvatarUploadPolicy.extensionFor(null))
    }

    @Test
    fun rejectsEmptyAndOversizedAvatarPayloads() {
        assertFalse(GroupAvatarUploadPolicy.isValidSize(0))
        assertTrue(GroupAvatarUploadPolicy.isValidSize(1))
        assertTrue(GroupAvatarUploadPolicy.isValidSize(GroupAvatarUploadPolicy.MAX_BYTES))
        assertFalse(GroupAvatarUploadPolicy.isValidSize(GroupAvatarUploadPolicy.MAX_BYTES + 1))
    }
}
