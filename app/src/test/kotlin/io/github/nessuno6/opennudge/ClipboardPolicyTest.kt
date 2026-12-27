package io.github.nessuno6.opennudge

import io.github.nessuno6.opennudge.core.ClipboardEntry
import io.github.nessuno6.opennudge.core.SharedClipboardManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardPolicyTest {

    @Test
    fun detectsSensitiveClipsAccurately() {
        assertTrue(SharedClipboardManager.isSensitiveText("482910"))
        assertTrue(SharedClipboardManager.isSensitiveText(" 1234 "))
        assertTrue(SharedClipboardManager.isSensitiveText("4532 1111 2222 3333"))
        assertTrue(SharedClipboardManager.isSensitiveText("IT60X0542811101000000123456"))
        assertTrue(SharedClipboardManager.isSensitiveText("Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9"))

        assertFalse(SharedClipboardManager.isSensitiveText("Ciao, ci vediamo alle 20:00"))
        assertFalse(SharedClipboardManager.isSensitiveText("Via Torino 12, Milano"))
    }

    @Test
    fun enforcesPastePillEmptyFieldTtlAndImageMimeGating() {
        val now = 1_000_000L
        val freshText = ClipboardEntry(id = "t1", text = "Hello world", timestampMs = now - 30_000L)
        val expiredText = ClipboardEntry(id = "t2", text = "Stale clip", timestampMs = now - 125_000L)
        val freshSensitive = ClipboardEntry(id = "s1", text = "482910", timestampMs = now - 40_000L, sensitive = true)
        val expiredSensitive = ClipboardEntry(id = "s2", text = "482910", timestampMs = now - 65_000L, sensitive = true)
        val freshImage = ClipboardEntry(
            id = "img1",
            text = "Image",
            imageUri = "content://io.github.nessuno6.opennudge.fileprovider/clip_images/img1.png",
            localImageFile = "img1.png",
            mimeType = "image/png",
            timestampMs = now - 10_000L,
        )

        // Fresh text clip in empty allowed field -> eligible
        assertTrue(SharedClipboardManager.isPastePillEligible(freshText, true, true, emptyList(), now))
        // Non-empty field -> blocked
        assertFalse(SharedClipboardManager.isPastePillEligible(freshText, true, false, emptyList(), now))
        // Password / disabled field -> blocked
        assertFalse(SharedClipboardManager.isPastePillEligible(freshText, false, true, emptyList(), now))
        // Expired (>120s) -> blocked
        assertFalse(SharedClipboardManager.isPastePillEligible(expiredText, true, true, emptyList(), now))
        // Sensitive: 40s eligible, 65s (>60s) blocked
        assertTrue(SharedClipboardManager.isPastePillEligible(freshSensitive, true, true, emptyList(), now))
        assertFalse(SharedClipboardManager.isPastePillEligible(expiredSensitive, true, true, emptyList(), now))
        // Image clip: blocked in text-only search/URL bar (empty MIME list), eligible when editor accepts image/* or image/jpeg (transcodable)
        assertFalse(SharedClipboardManager.isPastePillEligible(freshImage, true, true, emptyList(), now))
        assertFalse(SharedClipboardManager.isPastePillEligible(freshImage, true, true, listOf("text/plain"), now))
        assertTrue(SharedClipboardManager.isPastePillEligible(freshImage, true, true, listOf("image/*"), now))
        assertTrue(SharedClipboardManager.isPastePillEligible(freshImage, true, true, listOf("image/jpeg"), now))
    }

    @Test
    fun mergeHistoryPreservesPinsAndTracksEvictedEntriesForDiskCleanup() {
        val pinnedOld = ClipboardEntry(id = "pin1", text = "Pinned note", timestampMs = 100L, pinned = true)
        val unpinned1 = ClipboardEntry(id = "u1", text = "One", timestampMs = 200L)
        val unpinned2 = ClipboardEntry(id = "u2", text = "Two", timestampMs = 300L)
        val incoming = ClipboardEntry(id = "u3", text = "Three", timestampMs = 400L)

        val (retained, evicted) = SharedClipboardManager.mergeHistoryWithEviction(
            current = listOf(pinnedOld, unpinned2, unpinned1),
            incoming = incoming,
            maxItems = 3,
        )
        assertEquals(listOf("pin1", "u3", "u2"), retained.map { it.id })
        assertEquals(listOf("u1"), evicted.map { it.id })
    }
}
