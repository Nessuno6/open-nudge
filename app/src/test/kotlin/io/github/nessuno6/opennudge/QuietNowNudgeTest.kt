package io.github.nessuno6.opennudge

import io.github.nessuno6.opennudge.core.NudgeExtractor
import io.github.nessuno6.opennudge.core.NudgeKind
import io.github.nessuno6.opennudge.core.NudgeSettings
import io.github.nessuno6.opennudge.core.NudgeSource
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietNowNudgeTest {

    private val defaultSettings = NudgeSettings(neuralModelEnabled = false)

    @Test
    fun staysCompletelySilentOnCasualItalianAndEnglishChat() {
        val casualMessages = listOf(
            "Ciao come stai?",
            "Arrivo tra 10 minuti",
            "See you in 15 min!",
            "Ok perfetto grazie mille",
            "Sounds great, talk soon",
            "What do you think about it?",
        )
        for (msg in casualMessages) {
            val cues = NudgeExtractor.extract(
                text = msg,
                source = NudgeSource.SCREEN_CONTEXT,
                sourcePackage = "com.whatsapp",
                settings = defaultSettings,
            )
            assertTrue("Expected silence for '$msg', got $cues", cues.isEmpty())
        }
    }

    @Test
    fun defaultEmptyAutofillVaultNeverLeaksPlaceholderSnippets() {
        val asks = listOf(
            "Send me your email please",
            "Mandami il tuo numero di telefono",
            "What is your home address?",
            "Send your IBAN pls",
        )
        for (ask in asks) {
            val cues = NudgeExtractor.extract(
                text = ask,
                source = NudgeSource.SCREEN_CONTEXT,
                sourcePackage = "com.whatsapp",
                settings = defaultSettings,
            )
            assertTrue("Expected no autofill cues with empty vault for '$ask', got $cues", cues.isEmpty())
        }
    }

    @Test
    fun triggersGroundedMathCurrencyTimerAndPhotoRequestsCleanly() {
        val math = NudgeExtractor.extract("24 + 12 =", NudgeSource.DRAFT, "com.whatsapp", defaultSettings)
        assertTrue(math.any { it.kind == NudgeKind.MATH_RESULT && it.insertText == "36" })

        val fx = NudgeExtractor.extract("100 USD in EUR", NudgeSource.DRAFT, "com.whatsapp", defaultSettings)
        assertTrue(fx.any { it.kind == NudgeKind.MATH_RESULT && it.insertText?.contains("EUR") == true })

        val timerIt = NudgeExtractor.extract("Imposta un timer di 10 minuti", NudgeSource.DRAFT, "com.whatsapp", defaultSettings)
        assertTrue(timerIt.any { it.kind == NudgeKind.SET_TIMER && it.timerMinutes == 10 })

        val photos = NudgeExtractor.extract("Mandami le foto di Roma", NudgeSource.NOTIFICATION, "com.whatsapp", defaultSettings)
        assertTrue(photos.any { it.kind == NudgeKind.PICK_PHOTOS && it.photoQuery == "Roma" })
    }
}
