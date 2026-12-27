package io.github.nessuno6.opennudge

import helium314.keyboard.latin.DictionaryFacilitatorImpl
import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageLockPredictionTest {

    // Group 0 = Italian (IT), Group 1 = English (EN)
    private val mainIt = setOf("ciao", "come", "stai", "domani", "andiamo", "cena", "buongiorno")
    private val mainEn = setOf("hello", "come", "tomorrow", "going", "dinner", "morning", "how")

    // Simulate a cross-contaminated UserHistory where "ciao" leaked into EN user history
    private val anyIt = mainIt
    private val anyEn = mainEn + setOf("ciao")

    private fun resolve(prevWords: List<String>, fallback: Int): Int {
        return DictionaryFacilitatorImpl.resolveActiveLanguageIndex(
            prevWords = prevWords,
            groupCount = 2,
            fallbackGroupIndex = fallback,
            isInMainDict = { groupIdx, w -> if (groupIdx == 0) w in mainIt else w in mainEn },
            isInAnyDict = { groupIdx, w -> if (groupIdx == 0) w in anyIt else w in anyEn },
        )
    }

    @Test
    fun locksItalianSentenceStrictlyToItalianEvenWithContaminatedEnglishHistory() {
        assertEquals(0, resolve(listOf("Ciao"), fallback = 1))
        assertEquals(0, resolve(listOf("stai", "come", "Ciao"), fallback = 1))
    }

    @Test
    fun locksEnglishSentenceStrictlyToEnglish() {
        assertEquals(1, resolve(listOf("Hello"), fallback = 0))
        assertEquals(1, resolve(listOf("how", "Hello"), fallback = 0))
    }

    @Test
    fun disambiguatesSharedWordUsingEarlierSentenceContext() {
        // "come" is valid in both IT and EN -> look back to previous word
        assertEquals(0, resolve(listOf("come", "ciao"), fallback = 1))
        assertEquals(1, resolve(listOf("come", "hello"), fallback = 0))
    }

    @Test
    fun fallsBackToPreferredGroupWhenNoUnambiguousWordExists() {
        assertEquals(0, resolve(emptyList(), fallback = 0))
        assertEquals(1, resolve(listOf("come"), fallback = 1))
        assertEquals(0, resolve(listOf("xyzzy"), fallback = 0))
    }
}
