package io.github.nessuno6.opennudge

import io.github.nessuno6.opennudge.ime.ImeImageCommitHelper
import io.github.nessuno6.opennudge.ime.ImeImageCommitHelper.MimeDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files

class ImeImageCommitHelperTest {

    @Test
    fun negotiatesWildcardAndExactMimeTypesWithoutTranscoding() {
        assertEquals(
            MimeDecision.KeepOriginal("image/png"),
            ImeImageCommitHelper.negotiateTargetMime("image/png", listOf("image/*")),
        )
        assertEquals(
            MimeDecision.KeepOriginal("image/jpeg"),
            ImeImageCommitHelper.negotiateTargetMime("image/jpg", listOf("*/*")),
        )
        assertEquals(
            MimeDecision.KeepOriginal("image/webp"),
            ImeImageCommitHelper.negotiateTargetMime("image/webp", listOf("image/png", "image/webp")),
        )
    }

    @Test
    fun transcodesWhenEditorAcceptsOnlySpecificImageSubtype() {
        assertEquals(
            MimeDecision.Transcode("image/png"),
            ImeImageCommitHelper.negotiateTargetMime("image/webp", listOf("image/png")),
        )
        assertEquals(
            MimeDecision.Transcode("image/jpeg"),
            ImeImageCommitHelper.negotiateTargetMime("image/png", listOf("image/jpeg")),
        )
    }

    @Test
    fun fallsBackWhenEditorAdvertisesEmptyOrNonImageMimeTypes() {
        assertEquals(
            MimeDecision.FallbackOnly("image/png"),
            ImeImageCommitHelper.negotiateTargetMime("image/png", emptyList()),
        )
        assertEquals(
            MimeDecision.FallbackOnly("image/jpeg"),
            ImeImageCommitHelper.negotiateTargetMime("image/jpeg", listOf("text/plain")),
        )
    }

    @Test
    fun fileProviderAuthorityAndExtensionsMatchConfig() {
        assertEquals(
            "io.github.nessuno6.opennudge.fileprovider",
            ImeImageCommitHelper.fileProviderAuthority("io.github.nessuno6.opennudge"),
        )
        assertEquals("jpg", ImeImageCommitHelper.extensionForMime("image/jpeg"))
        assertEquals("jpg", ImeImageCommitHelper.extensionForMime("image/jpg"))
        assertEquals("webp", ImeImageCommitHelper.extensionForMime("image/webp"))
        assertEquals("gif", ImeImageCommitHelper.extensionForMime("image/gif"))
        assertEquals("png", ImeImageCommitHelper.extensionForMime("image/png"))
    }

    @Test
    fun copyStreamBoundedCopiesValidBytesAndRejectsOversizedOrEmptyStreams() {
        val tempDir = Files.createTempDirectory("opennudge_img_test").toFile()
        try {
            val okDest = File(tempDir, "clip1.png")
            val payload = ByteArray(1024) { (it % 251).toByte() }
            assertTrue(ImeImageCommitHelper.copyStreamBounded(ByteArrayInputStream(payload), okDest, maxBytes = 4096))
            assertTrue(okDest.isFile)
            assertEquals(1024L, okDest.length())

            val bigDest = File(tempDir, "too_big.png")
            assertFalse(ImeImageCommitHelper.copyStreamBounded(ByteArrayInputStream(payload), bigDest, maxBytes = 512))
            assertFalse(bigDest.exists())

            val emptyDest = File(tempDir, "empty.png")
            assertFalse(ImeImageCommitHelper.copyStreamBounded(ByteArrayInputStream(ByteArray(0)), emptyDest, maxBytes = 4096))
            assertFalse(emptyDest.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
