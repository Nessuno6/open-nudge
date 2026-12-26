package io.github.nessuno6.opennudge

import io.github.nessuno6.opennudge.core.NudgeExtractor
import io.github.nessuno6.opennudge.core.NudgeKind
import io.github.nessuno6.opennudge.core.NudgeSettings
import io.github.nessuno6.opennudge.core.NudgeSource
import io.github.nessuno6.opennudge.updater.GitHubUpdater
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NudgeExtractorTest {

    private val defaultSettings = NudgeSettings(
        snippetEmail = "me@example.com",
        snippetPhone = "+39 333 000 0000",
        snippetAddress = "Via Torino 12, Milano",
    )

    @Test
    fun extractsCalendarAndMapsFromChatMessage() {
        val nudges = NudgeExtractor.extract(
            text = "Dinner tomorrow at 8 PM at Trattoria Roma, Via Torino 12. Are you still on?",
            source = NudgeSource.NOTIFICATION,
            sourcePackage = "com.whatsapp",
            settings = defaultSettings,
            conversationTitle = "Dinner Plans",
        )
        assertTrue(nudges.any { it.kind == NudgeKind.CALENDAR_EVENT })
        assertTrue(nudges.any { it.kind == NudgeKind.OPEN_MAPS })
        assertTrue(nudges.any { it.kind == NudgeKind.QUICK_REPLY })
    }

    @Test
    fun extractsPhotoPickerAndAutofillEmail() {
        val nudges = NudgeExtractor.extract(
            text = "Can you send me the photos from Rome? Also what's your email?",
            source = NudgeSource.NOTIFICATION,
            sourcePackage = "org.telegram.messenger",
            settings = defaultSettings,
        )
        assertTrue(nudges.any { it.kind == NudgeKind.PICK_PHOTOS && it.photoQuery == "Rome" })
        assertTrue(nudges.any { it.kind == NudgeKind.AUTOFILL_SNIPPET && it.insertText == "me@example.com" })
    }

    @Test
    fun redactsCardsOtpsAndBearerTokens() {
        val clean = NudgeExtractor.redactPii("Card 4111 2222 3333 4444 OTP: 482910 Bearer secret.token.123")
        assertFalse(clean.contains("4111 2222 3333 4444"))
        assertFalse(clean.contains("482910"))
        assertFalse(clean.contains("secret.token.123"))
    }

    @Test
    fun updaterDetectsNewerVersions() {
        assertTrue(GitHubUpdater.isNewerVersion("v1.0.1", "1.0.0"))
        assertFalse(GitHubUpdater.isNewerVersion("1.0.0", "1.0.0"))
    }
}
