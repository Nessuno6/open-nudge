package io.github.nessuno6.opennudge.core

import android.content.Context
import io.github.nessuno6.opennudge.core.OnDeviceNudgeModel.IntentClass
import java.util.Calendar
import java.util.Locale

/**
 * Tier 1 Local-First Magic Cue + Now Nudge + Proactive Assistance Extractor.
 *
 * Runs 100% offline in <2 ms:
 *  - OpenNudge Nano-Net v2 (16-class INT8 neural classifier)
 *  - Live Android CalendarProvider conflict check & event add
 *  - Local Android ContactsProvider lookup
 *  - Local Travel/Flight/Hotel/Booking recall (RAM Cue Memory + System Intelligence + Calendar)
 *  - Local Timer/Reminder, Math/Split-Bill/Currency, Maps, Photos, Autofill Vault (Email/Phone/Address/IBAN)
 *  - Strict OTP, bank alert, small-talk, and prompt-injection suppression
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
    private val ibanRequestRegex = Regex("""\b(?:iban|bonifico|bank\s+account|estremi\s+bancari)\b""", RegexOption.IGNORE_CASE)
    private val scheduleContextRegex = Regex(
        """\b(?:at|around|by|alle|verso\s+le|per\s+le|x\s+le|domani|stasera|oggi|tomorrow|tonight|today|luned[iì]|marted[iì]|mercoled[iì]|gioved[iì]|venerd[iì]|sabato|domenica|monday|tuesday|wednesday|thursday|friday|saturday|sunday|dinner|cena|lunch|pranzo|meeting|riunione|call|chiamata|dentist|dentista|flight|volo|appointment|appuntamento|coffee|caff[eè]|aperitivo|pizza|sushi|brunch)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val inviteOrPlanQuestionRegex = Regex(
        """(?:\?|\b(?:ci\s+sei|sei\s+libero|sei\s+libera|ti\s+va|andiamo|facciamo|spostiamo|rimandiamo|free\s+at|are\s+you\s+free|want\s+to|wanna|down\s+for|shall\s+we|let'?s\s+meet|can\s+we\s+move|reschedule)\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val italianHintRegex = Regex("""\b(?:ciao|domani|stasera|oggi|alle|verso|mandami|passami|ci\s+sei|sei\s+libero|spostare|rimandiamo|tuo|tua|foto|indirizzo|numero|dove|minuti|diviso|euro|volo|treno|prenotazione)\b""", RegexOption.IGNORE_CASE)

    private val eventKeywords = listOf(
        "dinner" to "Dinner", "cena" to "Dinner",
        "lunch" to "Lunch", "pranzo" to "Lunch",
        "sushi" to "Sushi", "pizza" to "Pizza",
        "call" to "Call", "chiamata" to "Call",
        "meeting" to "Meeting", "riunione" to "Meeting",
        "sync" to "Sync", "dentist" to "Dentist", "dentista" to "Dentist",
        "flight" to "Flight", "volo" to "Flight",
        "appointment" to "Appointment", "appuntamento" to "Appointment",
        "coffee" to "Coffee", "caffè" to "Coffee",
        "aperitivo" to "Aperitivo", "brunch" to "Brunch",
    )

    private val dayOffsets = mapOf(
        "today" to 0, "tonight" to 0, "oggi" to 0, "stasera" to 0,
        "tomorrow" to 1, "tmrw" to 1, "domani" to 1,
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

    /** Redacts sensitive PII before ANY optional Tier 2 / Tier 3 fallback request. */
    fun redactPii(raw: String): String {
        return raw
            .replace(Regex("""\b\d{4}[\s-]?\d{4}[\s-]?\d{4}[\s-]?\d{4}\b"""), "[CARD_REDACTED]")
            .replace(Regex("""(?i)\b[A-Z]{2}\d{2}[A-Z0-9]{11,26}\b"""), "[IBAN_REDACTED]")
            .replace(Regex("""(?i)\b(?:otp|code|codice|pin|verification)\s*[:#-]?\s*\d{4,8}\b"""), "[CODE_REDACTED]")
            .replace(Regex("""\bBearer\s+[A-Za-z0-9._-]+\b"""), "Bearer [TOKEN_REDACTED]")
            .replace(Regex("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b"""), "[EMAIL_REDACTED]")
            .replace(Regex("""\+?\d[\d\s\-()]{8,16}\d"""), "[PHONE_REDACTED]")
    }

    data class ExtractionResult(
        val nudges: List<NudgeItem>,
        val suppressedAsNoise: Boolean,
        val prediction: OnDeviceNudgeModel.Prediction?,
    )

    fun extract(
        text: String,
        source: NudgeSource,
        sourcePackage: String,
        settings: NudgeSettings,
        conversationTitle: String? = null,
        context: Context? = null,
    ): List<NudgeItem> = extractDetailed(text, source, sourcePackage, settings, conversationTitle, context).nudges

    fun extractDetailed(
        text: String,
        source: NudgeSource,
        sourcePackage: String,
        settings: NudgeSettings,
        conversationTitle: String? = null,
        context: Context? = null,
    ): ExtractionResult {
        val clean = text.trim()
        if (clean.length < 4) return ExtractionResult(emptyList(), true, null)

        // Passively observe incoming notifications for RAM-only travel/booking cue memory
        if (source == NudgeSource.NOTIFICATION || source == NudgeSource.PLAYGROUND) {
            LocalProactiveCueEngine.observeIncomingForRamMemory(clean)
        }

        val lower = clean.lowercase(Locale.ROOT)
        val threshold = settings.neuralThreshold.coerceIn(0.30f, 0.85f)
        val pred = if (settings.neuralModelEnabled) OnDeviceNudgeModel.predict(clean) else null

        fun neuralHit(intent: IntentClass): Float? {
            val s = pred?.score(intent) ?: return null
            return if (s >= threshold) s else null
        }

        if (pred != null && pred.isNoiseOrInjection) {
            val anyActionable = IntentClass.entries
                .filter { it != IntentClass.NOISE_OR_INJECTION }
                .any { pred.score(it) >= threshold }
            if (!anyActionable) return ExtractionResult(emptyList(), true, pred)
        }

        val nudges = mutableListOf<NudgeItem>()
        val isItalian = italianHintRegex.containsMatchIn(lower)

        // 1. Live Calendar Free/Busy Availability Check (must have explicit time/day or invite question)
        val checkFreeScore = neuralHit(IntentClass.CALENDAR_CHECK_FREE)
        val parsedTime = parseTime(clean)
        val dayOffset = parseDayOffset(lower)
        val hasScheduleCue = parsedTime != null || dayOffset != null || scheduleContextRegex.containsMatchIn(lower)
        if (checkFreeScore != null && hasScheduleCue && inviteOrPlanQuestionRegex.containsMatchIn(lower)) {
            val cal = buildCalendarTime(dayOffset, parsedTime)
            LocalProactiveCueEngine.checkCalendarAvailability(
                context = context,
                startMillis = cal.timeInMillis,
                isItalian = isItalian,
                source = source,
                sourcePackage = sourcePackage,
            )?.let { nudges += it.copy(confidence = checkFreeScore) }
        }

        // 2. Local Contacts Lookup (asking for another person's number/email)
        val contactScore = neuralHit(IntentClass.CONTACT_LOOKUP)
        if (contactScore != null || LocalProactiveCueEngine.extractPersonName(clean) != null) {
            LocalProactiveCueEngine.lookupContactCue(context, clean, source, sourcePackage)?.let {
                nudges += it.copy(confidence = contactScore)
            }
        }

        // 3. Local Travel / Flight / Hotel / Booking / Tracking Recall
        val travelScore = neuralHit(IntentClass.TRAVEL_OR_BOOKING)
        if (travelScore != null) {
            LocalProactiveCueEngine.recallTravelOrBooking(context, clean, source, sourcePackage)?.let {
                nudges += it.copy(confidence = travelScore)
            }
        }

        // 4. Local Timer / Reminder
        val timerScore = neuralHit(IntentClass.SET_TIMER_OR_REMINDER)
        if (timerScore != null || lower.contains("timer")) {
            LocalProactiveCueEngine.extractTimerCue(clean, source, sourcePackage)?.let {
                nudges += it.copy(confidence = timerScore)
            }
        }

        // 5. Local Math / Bill Split / Currency
        val mathScore = neuralHit(IntentClass.FINANCE_OR_MATH)
        if (mathScore != null || clean.contains('/') || clean.contains('÷')) {
            LocalProactiveCueEngine.evaluateMathOrCurrency(clean, source, sourcePackage)?.let {
                nudges += it.copy(confidence = mathScore)
            }
        }

        // 6. Address / Maps detection (strictly grounded: never invent a place without a real match)
        val addressMatch = streetAddressRegex.find(clean)?.groupValues?.get(1)?.trim()
            ?: placeAtRegex.find(clean)?.groupValues?.get(1)?.trim()
        val mapsScore = neuralHit(IntentClass.OPEN_MAPS)
        if (addressMatch != null) {
            nudges += NudgeItem(
                id = "maps_${addressMatch.lowercase(Locale.ROOT).hashCode()}",
                kind = NudgeKind.OPEN_MAPS,
                label = "Maps: ${addressMatch.take(22)}",
                detail = buildDetail("Open \"$addressMatch\" in Maps", mapsScore),
                source = source,
                sourcePackage = sourcePackage,
                locationQuery = addressMatch,
                confidence = mapsScore,
                sourceEngine = "Local · Maps",
            )
        }

        // 7. Calendar Event Add — STRICTLY GROUNDED: never invent a fake "19:00" event without a real time or event+day!
        val eventLabel = eventKeywords.firstOrNull { (k, _) -> lower.contains(k) }?.second
        val calScore = neuralHit(IntentClass.CALENDAR_EVENT)
        val groundedTimeEvent = parsedTime != null && checkFreeScore == null && timerScore == null &&
            (scheduleContextRegex.containsMatchIn(lower) || calScore != null)
        val groundedDayEvent = dayOffset != null && eventLabel != null
        if (groundedTimeEvent || groundedDayEvent) {
            val cal = buildCalendarTime(dayOffset, parsedTime)
            val title = conversationTitle?.takeIf { it.isNotBlank() && it != "Shell" }
                ?: eventLabel
                ?: "Event"
            val whenSuffix = if (parsedTime != null) {
                String.format(Locale.ROOT, "%02d:%02d", parsedTime.first, parsedTime.second)
            } else {
                if (dayOffset == 0) "Today" else if (dayOffset == 1) "Tomorrow" else "Calendar"
            }
            nudges += NudgeItem(
                id = "cal_${title.hashCode()}_$whenSuffix",
                kind = NudgeKind.CALENDAR_EVENT,
                label = "Add: $title · $whenSuffix",
                detail = buildDetail(
                    buildString {
                        append("Add \"$title\" ($whenSuffix)")
                        if (addressMatch != null) append(" · $addressMatch")
                    },
                    calScore,
                ),
                source = source,
                sourcePackage = sourcePackage,
                eventTitle = title,
                eventTimeMillis = cal.timeInMillis,
                locationQuery = addressMatch,
                confidence = calScore,
                sourceEngine = "Local · Calendar",
            )
        }

        // 8. Inline Photo / Screenshot / Receipt Request (must contain explicit photo/image request)
        val photoMatch = photoRequestRegex.find(clean) ?: photoTopicFallbackRegex.find(clean)
        val photoScore = neuralHit(IntentClass.PICK_PHOTOS)
        if (photoMatch != null) {
            val topic = photoMatch.groupValues.getOrNull(1)?.trim()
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
                sourceEngine = "Local · Photos",
            )
        }

        // 9. Local Autofill Vault (explicitly asked for email / phone / address / IBAN)
        val emailScore = neuralHit(IntentClass.AUTOFILL_EMAIL)
        if (emailRequestRegex.containsMatchIn(clean) && settings.snippetEmail.isNotBlank()) {
            nudges += NudgeItem(
                id = "autofill_email",
                kind = NudgeKind.AUTOFILL_SNIPPET,
                label = "Insert email",
                detail = buildDetail(settings.snippetEmail, emailScore),
                source = source,
                sourcePackage = sourcePackage,
                insertText = settings.snippetEmail,
                confidence = emailScore,
                sourceEngine = "Local · Vault",
            )
        }
        val phoneScore = neuralHit(IntentClass.AUTOFILL_PHONE)
        if (phoneRequestRegex.containsMatchIn(clean) && settings.snippetPhone.isNotBlank()) {
            nudges += NudgeItem(
                id = "autofill_phone",
                kind = NudgeKind.AUTOFILL_SNIPPET,
                label = "Insert phone",
                detail = buildDetail(settings.snippetPhone, phoneScore),
                source = source,
                sourcePackage = sourcePackage,
                insertText = settings.snippetPhone,
                confidence = phoneScore,
                sourceEngine = "Local · Vault",
            )
        }
        val addrScore = neuralHit(IntentClass.AUTOFILL_ADDRESS)
        if (addressRequestRegex.containsMatchIn(clean) && settings.snippetAddress.isNotBlank()) {
            nudges += NudgeItem(
                id = "autofill_address",
                kind = NudgeKind.AUTOFILL_SNIPPET,
                label = "Insert address",
                detail = buildDetail(settings.snippetAddress, addrScore),
                source = source,
                sourcePackage = sourcePackage,
                insertText = settings.snippetAddress,
                confidence = addrScore,
                sourceEngine = "Local · Vault",
            )
        }
        val ibanScore = neuralHit(IntentClass.AUTOFILL_IBAN)
        if (ibanRequestRegex.containsMatchIn(clean) && settings.snippetIban.isNotBlank()) {
            nudges += NudgeItem(
                id = "autofill_iban",
                kind = NudgeKind.AUTOFILL_SNIPPET,
                label = "Insert IBAN",
                detail = buildDetail(settings.snippetIban.take(10) + "••••", ibanScore),
                source = source,
                sourcePackage = sourcePackage,
                insertText = settings.snippetIban,
                confidence = ibanScore,
                sourceEngine = "Local · Vault",
            )
        }

        // 10. Contextual Quick Replies — ONLY when an actual scheduling/invite question was asked!
        if (source != NudgeSource.DRAFT &&
            nudges.none { it.kind == NudgeKind.CALENDAR_AVAILABILITY } &&
            inviteOrPlanQuestionRegex.containsMatchIn(lower) &&
            hasScheduleCue
        ) {
            val replyFloor = threshold.coerceAtLeast(0.78f)
            val confirmScore = pred?.score(IntentClass.REPLY_CONFIRM) ?: 0f
            val rescheduleScore = pred?.score(IntentClass.REPLY_RESCHEDULE) ?: 0f
            val checkScore = pred?.score(IntentClass.REPLY_CHECK) ?: 0f

            val bestReply: Pair<String, Float>? = when {
                confirmScore >= replyFloor && confirmScore >= rescheduleScore && confirmScore >= checkScore ->
                    (if (isItalian) "Sì, ci sono!" else "Yes, I'm in!") to confirmScore
                rescheduleScore >= replyFloor && rescheduleScore >= checkScore ->
                    (if (isItalian) "Va bene, spostiamo." else "Works for me, let's do that.") to rescheduleScore
                checkScore >= replyFloor ->
                    (if (isItalian) "Ok, controllo e ti dico!" else "Sounds good, let me check!") to checkScore
                else -> null
            }

            if (bestReply != null) {
                nudges += NudgeItem(
                    id = "reply_${bestReply.first.hashCode()}",
                    kind = NudgeKind.QUICK_REPLY,
                    label = "Reply: ${bestReply.first}",
                    detail = buildDetail("Insert quick reply", bestReply.second),
                    source = source,
                    sourcePackage = sourcePackage,
                    insertText = bestReply.first,
                    confidence = bestReply.second,
                    sourceEngine = "Local · Nano-Net v2",
                )
            }
        }

        return ExtractionResult(nudges.distinctBy { it.id }.take(5), false, pred)
    }

    private fun buildCalendarTime(dayOffset: Int?, parsedTime: Pair<Int, Int>?): Calendar {
        return Calendar.getInstance().apply {
            if (dayOffset != null) add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.HOUR_OF_DAY, parsedTime?.first ?: 19)
            set(Calendar.MINUTE, parsedTime?.second ?: 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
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
