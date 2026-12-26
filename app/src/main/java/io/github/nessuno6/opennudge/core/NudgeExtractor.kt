package io.github.nessuno6.opennudge.core

import java.util.Calendar
import java.util.Locale

/**
 * Deterministic, zero-tool on-device Nudge extractor (Tier 1).
 * Runs in <5ms completely offline and cannot be hijacked by prompt injections
 * because it never executes arbitrary instructions — it only emits typed NudgeItems.
 */
object NudgeExtractor {

    private val time12Regex = Regex("""\b(1[0-2]|0?[1-9])(?::([0-5]\d))?\s*(am|pm)\b""", RegexOption.IGNORE_CASE)
    private val time24Regex = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""")
    private val streetAddressRegex = Regex(
        """\b((?:Via|Viale|Piazza|Corso|Largo|Strada)\s+[A-ZÀ-ÿ][a-zA-ZÀ-ÿ\s]{1,28}\s+\d{1,4}[a-zA-Z]?|\d{1,5}\s+[A-Z][a-zA-Z\s]{2,24}\s+(?:St|Street|Ave|Avenue|Rd|Road|Blvd|Lane|Ln|Dr|Drive)\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val placeAtRegex = Regex(
        """\b(?:at|@|da|a)\s+((?:Trattoria|Ristorante|Pizzeria|Bar|Cafe|Caffè|Hotel|Terminal|Stazione|Airport)\s+[A-ZÀ-ÿ0-9][a-zA-ZÀ-ÿ0-9\s]{1,24})""",
        RegexOption.IGNORE_CASE,
    )
    private val photoRequestRegex = Regex(
        """\b(?:send|share|got|have|mandami|manda|condividi)\b.{0,28}\b(?:photos?|pics?|pictures?|images?|foto|immagini)\b(?:\s+(?:of|from|di|del|della|da)\s+([A-Za-zÀ-ÿ0-9\s]{2,20}))?""",
        RegexOption.IGNORE_CASE,
    )
    private val emailRequestRegex = Regex("""\b(?:your|tuo|tua|send)\s+(?:e-?mail|mail)\b""", RegexOption.IGNORE_CASE)
    private val phoneRequestRegex = Regex("""\b(?:your|tuo)\s+(?:phone|mobile|cell|number|numero)\b""", RegexOption.IGNORE_CASE)
    private val addressRequestRegex = Regex("""\b(?:your|tuo)\s+(?:home\s+)?(?:address|indirizzo)\b""", RegexOption.IGNORE_CASE)

    private val eventKeywords = listOf(
        "dinner" to "Dinner",
        "cena" to "Dinner",
        "lunch" to "Lunch",
        "pranzo" to "Lunch",
        "call" to "Call",
        "chiamata" to "Call",
        "meeting" to "Meeting",
        "sync" to "Sync",
        "dentist" to "Dentist",
        "flight" to "Flight",
        "volo" to "Flight",
        "appointment" to "Appointment",
        "appuntamento" to "Appointment",
        "coffee" to "Coffee",
        "caffè" to "Coffee",
    )

    private val dayOffsets = mapOf(
        "today" to 0,
        "tonight" to 0,
        "oggi" to 0,
        "stasera" to 0,
        "tomorrow" to 1,
        "domani" to 1,
    )

    private val weekdays = mapOf(
        "monday" to Calendar.MONDAY, "lunedì" to Calendar.MONDAY, "lunedi" to Calendar.MONDAY,
        "tuesday" to Calendar.TUESDAY, "martedì" to Calendar.TUESDAY, "martedi" to Calendar.TUESDAY,
        "wednesday" to Calendar.WEDNESDAY, "mercoledì" to Calendar.WEDNESDAY, "mercoledi" to Calendar.WEDNESDAY,
        "thursday" to Calendar.THURSDAY, "giovedì" to Calendar.THURSDAY, "giovedi" to Calendar.THURSDAY,
        "friday" to Calendar.FRIDAY, "venerdì" to Calendar.FRIDAY, "venerdi" to Calendar.FRIDAY,
        "saturday" to Calendar.SATURDAY, "sabato" to Calendar.SATURDAY,
        "sunday" to Calendar.SUNDAY, "domenica" to Calendar.SUNDAY,
    )

    /** Redacts OTPs, card-like digits, and bearer tokens before optional Tier 2 routing. */
    fun redactPii(raw: String): String {
        return raw
            .replace(Regex("""\b\d{4}[\s-]?\d{4}[\s-]?\d{4}[\s-]?\d{4}\b"""), "[CARD_REDACTED]")
            .replace(Regex("""(?i)\b(?:otp|code|codice|pin|verification)\s*[:#-]?\s*\d{4,8}\b"""), "[CODE_REDACTED]")
            .replace(Regex("""\bBearer\s+[A-Za-z0-9._-]+\b"""), "Bearer [TOKEN_REDACTED]")
    }

    fun extract(
        text: String,
        source: NudgeSource,
        sourcePackage: String,
        settings: NudgeSettings,
        conversationTitle: String? = null,
    ): List<NudgeItem> {
        val clean = text.trim()
        if (clean.length < 4) return emptyList()
        val lower = clean.lowercase(Locale.ROOT)
        val nudges = mutableListOf<NudgeItem>()

        // 1. Address / Maps detection
        val addressMatch = streetAddressRegex.find(clean)?.groupValues?.get(1)?.trim()
            ?: placeAtRegex.find(clean)?.groupValues?.get(1)?.trim()
        if (addressMatch != null) {
            nudges += NudgeItem(
                id = "maps_${addressMatch.lowercase(Locale.ROOT).hashCode()}",
                kind = NudgeKind.OPEN_MAPS,
                label = "Maps: ${addressMatch.take(22)}",
                detail = "Open \"$addressMatch\" in Maps",
                source = source,
                sourcePackage = sourcePackage,
                locationQuery = addressMatch,
            )
        }

        // 2. Calendar Event detection
        val parsedTime = parseTime(clean)
        val dayOffset = parseDayOffset(lower)
        val eventLabel = eventKeywords.firstOrNull { (k, _) -> lower.contains(k) }?.second
        if (parsedTime != null || (dayOffset != null && eventLabel != null)) {
            val cal = Calendar.getInstance()
            if (dayOffset != null) cal.add(Calendar.DAY_OF_YEAR, dayOffset)
            val hour = parsedTime?.first ?: 19
            val minute = parsedTime?.second ?: 0
            cal.set(Calendar.HOUR_OF_DAY, hour)
            cal.set(Calendar.MINUTE, minute)
            cal.set(Calendar.SECOND, 0)
            val title = conversationTitle?.takeIf { it.isNotBlank() && it != "Shell" }
                ?: eventLabel
                ?: "Event"
            val timeStr = String.format(Locale.ROOT, "%02d:%02d", hour, minute)
            nudges += NudgeItem(
                id = "cal_${title.hashCode()}_$timeStr",
                kind = NudgeKind.CALENDAR_EVENT,
                label = "Add: $title · $timeStr",
                detail = buildString {
                    append("Add \"$title\" at $timeStr")
                    if (addressMatch != null) append(" ($addressMatch)")
                },
                source = source,
                sourcePackage = sourcePackage,
                eventTitle = title,
                eventTimeMillis = cal.timeInMillis,
                locationQuery = addressMatch,
            )
        }

        // 3. Photo Request detection
        val photoMatch = photoRequestRegex.find(clean)
        if (photoMatch != null) {
            val topic = photoMatch.groupValues.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
            val chipLabel = if (topic != null) "Photos: ${topic.take(16)}" else "Pick photos"
            nudges += NudgeItem(
                id = "photo_${(topic ?: "recent").lowercase(Locale.ROOT).hashCode()}",
                kind = NudgeKind.PICK_PHOTOS,
                label = chipLabel,
                detail = if (topic != null) "Open inline photo picker for \"$topic\"" else "Attach recent photos from keyboard",
                source = source,
                sourcePackage = sourcePackage,
                photoQuery = topic,
            )
        }

        // 4. Personal Info / Autofill Snippets
        if (emailRequestRegex.containsMatchIn(clean) && settings.snippetEmail.isNotBlank()) {
            nudges += NudgeItem(
                id = "autofill_email",
                kind = NudgeKind.AUTOFILL_SNIPPET,
                label = "Insert email",
                detail = settings.snippetEmail,
                source = source,
                sourcePackage = sourcePackage,
                insertText = settings.snippetEmail,
            )
        }
        if (phoneRequestRegex.containsMatchIn(clean) && settings.snippetPhone.isNotBlank()) {
            nudges += NudgeItem(
                id = "autofill_phone",
                kind = NudgeKind.AUTOFILL_SNIPPET,
                label = "Insert phone",
                detail = settings.snippetPhone,
                source = source,
                sourcePackage = sourcePackage,
                insertText = settings.snippetPhone,
            )
        }
        if (addressRequestRegex.containsMatchIn(clean) && settings.snippetAddress.isNotBlank()) {
            nudges += NudgeItem(
                id = "autofill_address",
                kind = NudgeKind.AUTOFILL_SNIPPET,
                label = "Insert address",
                detail = settings.snippetAddress,
                source = source,
                sourcePackage = sourcePackage,
                insertText = settings.snippetAddress,
            )
        }

        // 5. Contextual Quick Replies (only for incoming messages/questions)
        if (source != NudgeSource.DRAFT && clean.contains("?")) {
            val reply = when {
                lower.contains("still on") || lower.contains("ci sei") || lower.contains("free") ->
                    "Yes, I'm in!"
                lower.contains("move") || lower.contains("spostare") || lower.contains("reschedule") ->
                    "Works for me, let's do that."
                lower.contains("bring") || lower.contains("portare") ->
                    "No worries, I'll bring drinks!"
                else -> "Sounds good, let me check!"
            }
            nudges += NudgeItem(
                id = "reply_${reply.hashCode()}",
                kind = NudgeKind.QUICK_REPLY,
                label = "Reply: $reply",
                detail = "Insert quick reply into active field",
                source = source,
                sourcePackage = sourcePackage,
                insertText = reply,
            )
        }

        return nudges.distinctBy { it.id }.take(5)
    }

    private fun parseTime(text: String): Pair<Int, Int>? {
        time12Regex.find(text)?.let { m ->
            var h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toIntOrNull() ?: 0
            val ampm = m.groupValues[3].lowercase(Locale.ROOT)
            if (ampm == "pm" && h < 12) h += 12
            if (ampm == "am" && h == 12) h = 0
            return h to min
        }
        time24Regex.find(text)?.let { m ->
            return m.groupValues[1].toInt() to m.groupValues[2].toInt()
        }
        return null
    }

    private fun parseDayOffset(lower: String): Int? {
        for ((word, offset) in dayOffsets) {
            if (Regex("""\b$word\b""").containsMatchIn(lower)) return offset
        }
        val todayDow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
        for ((word, targetDow) in weekdays) {
            if (Regex("""\b$word\b""").containsMatchIn(lower)) {
                val diff = (targetDow - todayDow + 7) % 7
                return if (diff == 0) 7 else diff
            }
        }
        return null
    }
}
