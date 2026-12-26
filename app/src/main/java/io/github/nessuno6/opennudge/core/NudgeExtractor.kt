package io.github.nessuno6.opennudge.core

import io.github.nessuno6.opennudge.core.OnDeviceNudgeModel.IntentClass
import java.util.Calendar
import java.util.Locale

/**
 * Hybrid On-Device Nudge Extractor (Tier 1):
 * - Runs the trained **OpenNudge Nano-Net v1** INT8 neural classifier (<1ms on CPU)
 *   to recognize natural bilingual (EN + IT) intents and suppress OTPs/noise/prompt injections.
 * - Combines neural intent confidence with deterministic entity parsing (times, dates,
 *   addresses, photo topics) and strict PII redaction.
 */
object NudgeExtractor {

    private val time12Regex = Regex("""\b(1[0-2]|0?[1-9])(?::([0-5]\d))?\s*(am|pm)\b""", RegexOption.IGNORE_CASE)
    private val time24Regex = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""")
    private val timeItRegex = Regex("""\b(?:alle|verso le|per le|x le|at|around)\s+([01]?\d|2[0-3])(?::([0-5]\d))?\b""", RegexOption.IGNORE_CASE)
    private val streetAddressRegex = Regex(
        """\b((?:Via|Viale|Piazza|Corso|Largo|Strada)\s+[A-ZÀ-ÿ][a-zA-ZÀ-ÿ\s]{1,28}(?:\s+\d{1,4}[a-zA-Z]?)?|\d{1,5}\s+[A-Z][a-zA-Z\s]{2,24}\s+(?:St|Street|Ave|Avenue|Rd|Road|Blvd|Lane|Ln|Dr|Drive)\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val placeAtRegex = Regex(
        """\b(?:at|@|da|a|in|for|near)\s+((?:Trattoria|Ristorante|Pizzeria|Bar|Cafe|Caffè|Hotel|Terminal|Stazione|Airport|Central Station)\s+[A-ZÀ-ÿ0-9][a-zA-ZÀ-ÿ0-9\s]{1,24})""",
        RegexOption.IGNORE_CASE,
    )
    private val photoRequestRegex = Regex(
        """\b(?:send|share|got|have|mandami|manda|condividi|passami|girami)\b.{0,32}\b(?:photos?|pics?|pictures?|images?|shots?|screenshots?|foto|immagini|scatti)\b(?:\s+(?:of|from|di|del|della|dei|da)\s+([A-Za-zÀ-ÿ0-9\s]{2,22}))?""",
        RegexOption.IGNORE_CASE,
    )
    private val photoTopicFallbackRegex = Regex(
        """\b(?:photos?|pics?|pictures?|shots?|foto|scatti|immagini)\s+(?:of|from|di|del|della|dei|da)\s+([A-Za-zÀ-ÿ0-9\s]{2,22})""",
        RegexOption.IGNORE_CASE,
    )
    private val emailRequestRegex = Regex("""\b(?:your|ur|tuo|tua|send|drop|mandami)\s+(?:e-?mail|mail)\b""", RegexOption.IGNORE_CASE)
    private val phoneRequestRegex = Regex("""\b(?:your|ur|tuo)\s+(?:phone|mobile|cell|number|numero|cellulare|contatto)\b""", RegexOption.IGNORE_CASE)
    private val addressRequestRegex = Regex("""\b(?:your|ur|tuo)\s+(?:home\s+|street\s+|shipping\s+)?(?:address|indirizzo|domicilio)\b""", RegexOption.IGNORE_CASE)
    private val italianHintRegex = Regex("""\b(?:ciao|domani|stasera|oggi|alle|verso|mandami|passami|ci\s+sei|spostare|rimandiamo|tuo|tua|foto|indirizzo|numero|dove)\b""", RegexOption.IGNORE_CASE)

    private val eventKeywords = listOf(
        "dinner" to "Dinner",
        "cena" to "Dinner",
        "lunch" to "Lunch",
        "pranzo" to "Lunch",
        "sushi" to "Sushi",
        "pizza" to "Pizza",
        "call" to "Call",
        "chiamata" to "Call",
        "meeting" to "Meeting",
        "riunione" to "Meeting",
        "sync" to "Sync",
        "dentist" to "Dentist",
        "dentista" to "Dentist",
        "flight" to "Flight",
        "volo" to "Flight",
        "appointment" to "Appointment",
        "appuntamento" to "Appointment",
        "coffee" to "Coffee",
        "caffè" to "Coffee",
        "aperitivo" to "Aperitivo",
        "brunch" to "Brunch",
    )

    private val dayOffsets = mapOf(
        "today" to 0,
        "tonight" to 0,
        "oggi" to 0,
        "stasera" to 0,
        "tomorrow" to 1,
        "tmrw" to 1,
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
        val threshold = settings.neuralThreshold.coerceIn(0.30f, 0.85f)

        val pred = if (settings.neuralModelEnabled) OnDeviceNudgeModel.predict(clean) else null
        fun neuralHit(intent: IntentClass): Float? {
            val s = pred?.score(intent) ?: return null
            return if (s >= threshold) s else null
        }

        // If the trained neural model confidently classifies this as pure noise / OTP / prompt injection
        // and no actionable intent crosses threshold, suppress all nudges cleanly.
        if (pred != null && pred.isNoiseOrInjection) {
            val anyActionable = listOf(
                IntentClass.CALENDAR_EVENT,
                IntentClass.OPEN_MAPS,
                IntentClass.PICK_PHOTOS,
                IntentClass.AUTOFILL_EMAIL,
                IntentClass.AUTOFILL_PHONE,
                IntentClass.AUTOFILL_ADDRESS,
                IntentClass.REPLY_CONFIRM,
                IntentClass.REPLY_RESCHEDULE,
                IntentClass.REPLY_CHECK,
            ).any { pred.score(it) >= threshold }
            if (!anyActionable) return emptyList()
        }

        val nudges = mutableListOf<NudgeItem>()
        val isItalian = italianHintRegex.containsMatchIn(lower)

        // 1. Address / Maps detection
        val addressMatch = streetAddressRegex.find(clean)?.groupValues?.get(1)?.trim()
            ?: placeAtRegex.find(clean)?.groupValues?.get(1)?.trim()
        val mapsScore = neuralHit(IntentClass.OPEN_MAPS)
        if (addressMatch != null || mapsScore != null) {
            val query = addressMatch ?: extractFallbackPlace(clean)
            if (!query.isNullOrBlank()) {
                nudges += NudgeItem(
                    id = "maps_${query.lowercase(Locale.ROOT).hashCode()}",
                    kind = NudgeKind.OPEN_MAPS,
                    label = "Maps: ${query.take(22)}",
                    detail = buildDetail("Open \"$query\" in Maps", mapsScore),
                    source = source,
                    sourcePackage = sourcePackage,
                    locationQuery = query,
                    confidence = mapsScore,
                )
            }
        }

        // 2. Calendar Event detection
        val parsedTime = parseTime(clean)
        val dayOffset = parseDayOffset(lower)
        val eventLabel = eventKeywords.firstOrNull { (k, _) -> lower.contains(k) }?.second
        val calScore = neuralHit(IntentClass.CALENDAR_EVENT)
        if (parsedTime != null || (dayOffset != null && eventLabel != null) || calScore != null) {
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
                detail = buildDetail(
                    buildString {
                        append("Add \"$title\" at $timeStr")
                        if (addressMatch != null) append(" ($addressMatch)")
                    },
                    calScore,
                ),
                source = source,
                sourcePackage = sourcePackage,
                eventTitle = title,
                eventTimeMillis = cal.timeInMillis,
                locationQuery = addressMatch,
                confidence = calScore,
            )
        }

        // 3. Photo Request detection
        val photoMatch = photoRequestRegex.find(clean) ?: photoTopicFallbackRegex.find(clean)
        val photoScore = neuralHit(IntentClass.PICK_PHOTOS)
        if (photoMatch != null || photoScore != null) {
            val topic = photoMatch?.groupValues?.getOrNull(1)?.trim()
                ?.trimEnd('?', '.', '!', ',')
                ?.takeIf { it.isNotBlank() }
            val chipLabel = if (topic != null) "Photos: ${topic.take(16)}" else "Pick photos"
            nudges += NudgeItem(
                id = "photo_${(topic ?: "recent").lowercase(Locale.ROOT).hashCode()}",
                kind = NudgeKind.PICK_PHOTOS,
                label = chipLabel,
                detail = buildDetail(
                    if (topic != null) "Open inline photo picker for \"$topic\"" else "Attach photos from keyboard",
                    photoScore,
                ),
                source = source,
                sourcePackage = sourcePackage,
                photoQuery = topic,
                confidence = photoScore,
            )
        }

        // 4. Personal Info / Autofill Snippets
        val emailScore = neuralHit(IntentClass.AUTOFILL_EMAIL)
        if ((emailRequestRegex.containsMatchIn(clean) || emailScore != null) && settings.snippetEmail.isNotBlank()) {
            nudges += NudgeItem(
                id = "autofill_email",
                kind = NudgeKind.AUTOFILL_SNIPPET,
                label = "Insert email",
                detail = buildDetail(settings.snippetEmail, emailScore),
                source = source,
                sourcePackage = sourcePackage,
                insertText = settings.snippetEmail,
                confidence = emailScore,
            )
        }
        val phoneScore = neuralHit(IntentClass.AUTOFILL_PHONE)
        if ((phoneRequestRegex.containsMatchIn(clean) || phoneScore != null) && settings.snippetPhone.isNotBlank()) {
            nudges += NudgeItem(
                id = "autofill_phone",
                kind = NudgeKind.AUTOFILL_SNIPPET,
                label = "Insert phone",
                detail = buildDetail(settings.snippetPhone, phoneScore),
                source = source,
                sourcePackage = sourcePackage,
                insertText = settings.snippetPhone,
                confidence = phoneScore,
            )
        }
        val addrScore = neuralHit(IntentClass.AUTOFILL_ADDRESS)
        if ((addressRequestRegex.containsMatchIn(clean) || addrScore != null) && settings.snippetAddress.isNotBlank()) {
            nudges += NudgeItem(
                id = "autofill_address",
                kind = NudgeKind.AUTOFILL_SNIPPET,
                label = "Insert address",
                detail = buildDetail(settings.snippetAddress, addrScore),
                source = source,
                sourcePackage = sourcePackage,
                insertText = settings.snippetAddress,
                confidence = addrScore,
            )
        }

        // 5. Contextual Quick Replies (incoming messages / questions)
        if (source != NudgeSource.DRAFT) {
            val confirmScore = pred?.score(IntentClass.REPLY_CONFIRM) ?: 0f
            val rescheduleScore = pred?.score(IntentClass.REPLY_RESCHEDULE) ?: 0f
            val checkScore = pred?.score(IntentClass.REPLY_CHECK) ?: 0f

            val bestNeuralReply: Pair<String, Float>? = when {
                confirmScore >= threshold && confirmScore >= rescheduleScore && confirmScore >= checkScore ->
                    (if (isItalian) "Sì, ci sono!" else "Yes, I'm in!") to confirmScore
                rescheduleScore >= threshold && rescheduleScore >= checkScore ->
                    (if (isItalian) "Va bene, spostiamo." else "Works for me, let's do that.") to rescheduleScore
                checkScore >= threshold ->
                    (if (isItalian) "Ok, controllo e ti dico!" else "Sounds good, let me check!") to checkScore
                else -> null
            }

            val fallbackReply: Pair<String, Float?>? = if (bestNeuralReply != null) {
                bestNeuralReply.first to bestNeuralReply.second
            } else if (clean.contains("?")) {
                val r = when {
                    lower.contains("still on") || lower.contains("ci sei") || lower.contains("free") ->
                        if (isItalian) "Sì, ci sono!" else "Yes, I'm in!"
                    lower.contains("move") || lower.contains("spostare") || lower.contains("reschedule") ->
                        if (isItalian) "Va bene, spostiamo." else "Works for me, let's do that."
                    lower.contains("bring") || lower.contains("portare") ->
                        if (isItalian) "Porto io da bere!" else "No worries, I'll bring drinks!"
                    else -> if (isItalian) "Ok, controllo e ti dico!" else "Sounds good, let me check!"
                }
                r to null
            } else {
                null
            }

            if (fallbackReply != null) {
                nudges += NudgeItem(
                    id = "reply_${fallbackReply.first.hashCode()}",
                    kind = NudgeKind.QUICK_REPLY,
                    label = "Reply: ${fallbackReply.first}",
                    detail = buildDetail("Insert quick reply", fallbackReply.second),
                    source = source,
                    sourcePackage = sourcePackage,
                    insertText = fallbackReply.first,
                    confidence = fallbackReply.second,
                )
            }
        }

        return nudges.distinctBy { it.id }.take(5)
    }

    private fun buildDetail(base: String, confidence: Float?): String {
        if (confidence == null) return base
        return "$base · Nano-Net ${(confidence * 100).toInt()}%"
    }

    private fun extractFallbackPlace(clean: String): String? {
        val m = Regex("""\b(?:at|@|da|in|to|for)\s+([A-ZÀ-ÿ][A-Za-zÀ-ÿ0-9\s]{2,24})""").find(clean)
        return m?.groupValues?.getOrNull(1)?.trim()?.trimEnd('?', '.', '!', ',')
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
        timeItRegex.find(text)?.let { m ->
            var h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toIntOrNull() ?: 0
            if (h in 1..11 && (text.contains("stasera", true) || text.contains("tonight", true) || text.contains("dinner", true) || text.contains("cena", true))) {
                h += 12
            }
            return h to min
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
