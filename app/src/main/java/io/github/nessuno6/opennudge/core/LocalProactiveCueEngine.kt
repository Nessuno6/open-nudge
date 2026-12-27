package io.github.nessuno6.opennudge.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import io.github.nessuno6.opennudge.ime.NudgeKeyboardService
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedDeque
import kotlin.math.abs

/**
 * Local-first Magic Cue & Proactive Assistance resolver.
 *
 * Resolves real user data 100% on-device without touching any cloud API:
 *  1. Live Android CalendarProvider free/busy conflict check
 *  2. Local Android ContactsProvider phone/email lookup
 *  3. Travel / flight / train / hotel / tracking recall via RAM cue memory + System Intelligence + Calendar
 *  4. Local math / bill splitting / currency approximation
 *  5. Local timer / reminder extraction
 */
object LocalProactiveCueEngine {

    private data class RamCueEntry(
        val kind: String,
        val summary: String,
        val valueToInsert: String,
        val timestampMs: Long = System.currentTimeMillis(),
    )

    // Strictly RAM-only cue memory for recent bookings/flights/tracking seen in notifications (24h TTL, never written to disk)
    private val ramCues = ConcurrentLinkedDeque<RamCueEntry>()
    private const val RAM_TTL_MS = 24 * 60 * 60 * 1000L

    private val flightCodeRegex = Regex("""\b([A-Z]{2}\s?\d{3,4})\b""")
    private val bookingCodeRegex = Regex("""(?i)\b(?:booking|pnr|confirmation|codice|prenotazione|ref)\s*[:#]?\s*([A-Z0-9]{5,10})\b""")
    private val trackingRegex = Regex("""(?i)\b(?:tracking|spedizione|pacco)\s*[:#]?\s*([A-Z0-9]{8,22})\b""")

    private val timerRegex = Regex(
        """(?i)\b(?:in|for|tra|fra|di|timer)\s+(\d{1,3})\s*(?:min(?:ute)?s?|minuti|m)\b""",
    )
    private val splitBillRegex = Regex(
        """(?i)(\d+(?:[.,]\d{1,2})?)\s*(?:€|eur|euro|usd|\$|gbp)?\s*(?:÷|divided\s+by|diviso|split\s+(?:by|between|in))\s*(\d{1,2})\b""",
    )
    // Only trigger local math when the user explicitly writes an equation ending in '=' (e.g. "96/4=" or "24 + 12 =")
    private val basicMathRegex = Regex("""(?:^|\s)(\d+(?:[.,]\d{1,2})?)\s*([+x*÷/-])\s*(\d+(?:[.,]\d{1,2})?)\s*=(?:\s|$)""")
    private val currencyRegex = Regex("""(?i)\b(\d+(?:[.,]\d{1,2})?)\s*(usd|dollars?|dollari|gbp|pounds?|chf|eur|euro)\s+(?:in|to|a)\s+(eur|euro|usd|dollars?|gbp|chf)\b""")

    /**
     * Passively remembers flight codes, booking refs, or tracking numbers seen in incoming
     * notifications in RAM only (zero disk storage) so Magic Cue can recall them when asked later.
     */
    fun observeIncomingForRamMemory(text: String) {
        val now = System.currentTimeMillis()
        while (ramCues.peekLast()?.let { now - it.timestampMs > RAM_TTL_MS } == true) {
            ramCues.pollLast()
        }
        val lower = text.lowercase(Locale.ROOT)
        if (lower.contains("flight") || lower.contains("volo") || lower.contains("gate") || lower.contains("boarding")) {
            flightCodeRegex.find(text)?.groupValues?.get(1)?.let { code ->
                addRamCue("flight", "Flight $code", code)
            }
        }
        bookingCodeRegex.find(text)?.groupValues?.get(1)?.let { ref ->
            addRamCue("booking", "Booking #$ref", ref)
        }
        trackingRegex.find(text)?.groupValues?.get(1)?.let { trk ->
            addRamCue("tracking", "Tracking $trk", trk)
        }
    }

    private fun addRamCue(kind: String, summary: String, value: String) {
        ramCues.removeIf { it.valueToInsert.equals(value, ignoreCase = true) }
        ramCues.addFirst(RamCueEntry(kind, summary, value))
        while (ramCues.size > 20) ramCues.pollLast()
    }

    /** Queries local CalendarProvider to check whether the user is free or busy around [startMillis]. */
    fun checkCalendarAvailability(
        context: Context?,
        startMillis: Long,
        isItalian: Boolean,
        source: NudgeSource,
        sourcePackage: String,
    ): NudgeItem? {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val timeLabel = fmt.format(Date(startMillis))

        if (context == null ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED
        ) {
            val reply = if (isItalian) "Controllo il calendario e ti dico!" else "Let me check my calendar!"
            return NudgeItem(
                id = "cal_check_$timeLabel",
                kind = NudgeKind.CALENDAR_AVAILABILITY,
                label = "Check $timeLabel",
                detail = "Grant Calendar access in OpenNudge for live conflict checks",
                source = source,
                sourcePackage = sourcePackage,
                insertText = reply,
                sourceEngine = "Local · Calendar",
            )
        }

        val endMillis = startMillis + 60 * 60 * 1000L
        val conflicts = mutableListOf<Triple<String, Long, Long>>()
        runCatching {
            val projection = arrayOf(
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
            )
            CalendarContract.Instances.query(
                context.contentResolver,
                projection,
                startMillis - 15 * 60 * 1000L,
                endMillis,
            )?.use { c ->
                while (c.moveToNext()) {
                    val allDay = c.getInt(3) == 1
                    if (allDay) continue
                    val title = c.getString(0)?.takeIf { it.isNotBlank() } ?: "Busy"
                    conflicts += Triple(title, c.getLong(1), c.getLong(2))
                }
            }
        }

        return if (conflicts.isEmpty()) {
            val reply = if (isItalian) "Sì, alle $timeLabel sono libero!" else "Yes, I'm free at $timeLabel!"
            NudgeItem(
                id = "cal_free_$timeLabel",
                kind = NudgeKind.CALENDAR_AVAILABILITY,
                label = "Free at $timeLabel",
                detail = "No calendar conflicts · Tap to reply \"$reply\"",
                source = source,
                sourcePackage = sourcePackage,
                insertText = reply,
                sourceEngine = "Local · Calendar",
            )
        } else {
            val (evTitle, evStart, evEnd) = conflicts.first()
            val nextSlot = fmt.format(Date(evEnd))
            val reply = if (isItalian) {
                "Ho $evTitle fino alle $nextSlot, facciamo dopo?"
            } else {
                "I have $evTitle until $nextSlot, can we do after?"
            }
            NudgeItem(
                id = "cal_busy_${evTitle.hashCode()}_$timeLabel",
                kind = NudgeKind.CALENDAR_AVAILABILITY,
                label = "Busy: ${evTitle.take(16)} (${fmt.format(Date(evStart))})",
                detail = "Tap to reply \"$reply\"",
                source = source,
                sourcePackage = sourcePackage,
                insertText = reply,
                sourceEngine = "Local · Calendar",
            )
        }
    }

    /** Queries local ContactsProvider when someone asks for another person's number or email. */
    fun lookupContactCue(
        context: Context?,
        text: String,
        source: NudgeSource,
        sourcePackage: String,
    ): NudgeItem? {
        val name = extractPersonName(text) ?: return null
        val wantEmail = text.contains("mail", ignoreCase = true)

        if (context == null ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED
        ) {
            return NudgeItem(
                id = "contact_perm_${name.lowercase(Locale.ROOT)}",
                kind = NudgeKind.CONTACT_INFO,
                label = "Find $name",
                detail = "Grant Contacts permission in OpenNudge for instant lookup",
                source = source,
                sourcePackage = sourcePackage,
                sourceEngine = "Local · Contacts",
            )
        }

        val found: Pair<String, String>? = runCatching {
            if (wantEmail) {
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Email.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Email.ADDRESS,
                    ),
                    "${ContactsContract.CommonDataKinds.Email.DISPLAY_NAME} LIKE ?",
                    arrayOf("%$name%"),
                    null,
                )?.use { c ->
                    if (c.moveToFirst()) c.getString(0) to c.getString(1) else null
                }
            } else {
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ),
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                    arrayOf("%$name%"),
                    null,
                )?.use { c ->
                    if (c.moveToFirst()) c.getString(0) to c.getString(1) else null
                }
            }
        }.getOrNull()

        val (displayName, value) = found ?: return null
        if (value.isBlank()) return null

        return NudgeItem(
            id = "contact_${displayName.hashCode()}_${value.hashCode()}",
            kind = NudgeKind.CONTACT_INFO,
            label = "${displayName.take(12)}: ${value.take(16)}",
            detail = "Insert $displayName's ${if (wantEmail) "email" else "number"} from Contacts",
            source = source,
            sourcePackage = sourcePackage,
            insertText = value,
            sourceEngine = "Local · Contacts",
        )
    }

    /**
     * Recalls flight numbers, hotel bookings, train times, or tracking codes locally from:
     *  1. RAM recent notification cue cache
     *  2. System Intelligence indexed emails/PDFs/notes
     *  3. Upcoming 30-day Android Calendar events
     */
    fun recallTravelOrBooking(
        context: Context?,
        text: String,
        source: NudgeSource,
        sourcePackage: String,
    ): NudgeItem? {
        val lower = text.lowercase(Locale.ROOT)
        val queryKeyword = when {
            lower.contains("flight") || lower.contains("volo") || lower.contains("gate") -> "flight"
            lower.contains("train") || lower.contains("treno") -> "train"
            lower.contains("hotel") || lower.contains("airbnb") || lower.contains("check-in") -> "hotel"
            lower.contains("tracking") || lower.contains("package") || lower.contains("pacco") -> "tracking"
            else -> "booking"
        }

        // 1. RAM recent cue cache
        ramCues.firstOrNull { it.kind == queryKeyword || queryKeyword == "booking" }?.let { cue ->
            return NudgeItem(
                id = "ram_cue_${cue.valueToInsert.hashCode()}",
                kind = NudgeKind.BOOKING_RECALL,
                label = cue.summary.take(26),
                detail = "Recalled from recent notification (RAM only) · Tap to insert",
                source = source,
                sourcePackage = sourcePackage,
                insertText = cue.valueToInsert,
                sourceEngine = "Local · Cue Memory",
            )
        }

        // 2. System Intelligence local semantic index (emails, PDFs, notes, receipts)
        if (context != null &&
            ContextCompat.checkSelfPermission(context, NudgeKeyboardService.SI_PERMISSION) == PackageManager.PERMISSION_GRANTED
        ) {
            val siHit = runCatching {
                val uri = Uri.parse("content://${NudgeKeyboardService.SI_AUTHORITY}/search").buildUpon()
                    .appendQueryParameter("q", queryKeyword)
                    .appendQueryParameter("semantic", "true")
                    .appendQueryParameter("limit", "3")
                    .build()
                context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val titleIdx = c.getColumnIndex("title")
                    val snippetIdx = c.getColumnIndex("snippet")
                    if (c.moveToFirst()) {
                        val title = if (titleIdx >= 0) c.getString(titleIdx).orEmpty() else ""
                        val snippet = if (snippetIdx >= 0) c.getString(snippetIdx).orEmpty() else ""
                        val combined = listOf(title, snippet).filter { it.isNotBlank() }.joinToString(" · ")
                        combined.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                }
            }.getOrNull()

            if (siHit != null) {
                return NudgeItem(
                    id = "si_booking_${siHit.hashCode()}",
                    kind = NudgeKind.BOOKING_RECALL,
                    label = siHit.take(26),
                    detail = "Found locally in System Intelligence · Tap to insert",
                    source = source,
                    sourcePackage = sourcePackage,
                    insertText = siHit.take(120),
                    sourceEngine = "Local · System Intelligence",
                )
            }
        }

        // 3. Upcoming 30-day Android Calendar events matching travel/booking
        if (context != null &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        ) {
            val now = System.currentTimeMillis()
            val horizon = now + 30L * 24 * 60 * 60 * 1000L
            val keywords = listOf("flight", "volo", "train", "treno", "hotel", "airbnb", "booking", "prenotazione", "reservation", "check-in")
            val hit = runCatching {
                CalendarContract.Instances.query(
                    context.contentResolver,
                    arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.EVENT_LOCATION),
                    now,
                    horizon,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val title = c.getString(0).orEmpty()
                        val loc = c.getString(2).orEmpty()
                        val hay = "$title $loc".lowercase(Locale.ROOT)
                        if (keywords.any { hay.contains(it) }) {
                            val fmt = SimpleDateFormat("EEE HH:mm", Locale.getDefault())
                            val whenStr = fmt.format(Date(c.getLong(1)))
                            return@use "$title ($whenStr)"
                        }
                    }
                    null
                }
            }.getOrNull()

            if (hit != null) {
                return NudgeItem(
                    id = "cal_travel_${hit.hashCode()}",
                    kind = NudgeKind.BOOKING_RECALL,
                    label = hit.take(26),
                    detail = "Upcoming calendar reservation · Tap to insert",
                    source = source,
                    sourcePackage = sourcePackage,
                    insertText = hit,
                    sourceEngine = "Local · Calendar",
                )
            }
        }

        return null
    }

    /** Evaluates bill splits, quick arithmetic, or rough currency conversions 100% locally. */
    fun evaluateMathOrCurrency(
        text: String,
        source: NudgeSource,
        sourcePackage: String,
    ): NudgeItem? {
        splitBillRegex.find(text)?.let { m ->
            val total = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            val people = m.groupValues[2].toIntOrNull()?.takeIf { it in 2..50 } ?: return null
            val each = total / people
            val formatted = String.format(Locale.US, "%.2f", each)
            return NudgeItem(
                id = "math_split_${formatted.hashCode()}",
                kind = NudgeKind.MATH_RESULT,
                label = "= $formatted each",
                detail = "$total ÷ $people = $formatted · Tap to insert",
                source = source,
                sourcePackage = sourcePackage,
                insertText = "$formatted each",
                sourceEngine = "Local · Math",
            )
        }

        currencyRegex.find(text)?.let { m ->
            val amount = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            val from = normalizeCurrency(m.groupValues[2])
            val to = normalizeCurrency(m.groupValues[3])
            if (from != to) {
                val eurValue = amount / eurRate(from)
                val converted = eurValue * eurRate(to)
                val formatted = String.format(Locale.US, "%.2f %s", converted, to)
                return NudgeItem(
                    id = "fx_${formatted.hashCode()}",
                    kind = NudgeKind.MATH_RESULT,
                    label = "≈ $formatted",
                    detail = "Offline estimate ($amount $from → $to) · Tap to insert",
                    source = source,
                    sourcePackage = sourcePackage,
                    insertText = "≈ $formatted",
                    sourceEngine = "Local · Currency",
                )
            }
        }

        basicMathRegex.find(text)?.let { m ->
            val a = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            val op = m.groupValues[2]
            val b = m.groupValues[3].replace(',', '.').toDoubleOrNull() ?: return null
            // Ignore date/time patterns like 12/05 or 12-05
            if (op == "/" && b == 0.0) return null
            val res = when (op) {
                "+" -> a + b
                "-" -> a - b
                "*", "x" -> a * b
                "/", "÷" -> if (b == 0.0) return null else a / b
                else -> return null
            }
            val formatted = if (abs(res - res.toLong()) < 1e-6) res.toLong().toString() else String.format(Locale.US, "%.2f", res)
            return NudgeItem(
                id = "math_basic_${formatted.hashCode()}",
                kind = NudgeKind.MATH_RESULT,
                label = "= $formatted",
                detail = "$a $op $b = $formatted · Tap to insert",
                source = source,
                sourcePackage = sourcePackage,
                insertText = formatted,
                sourceEngine = "Local · Math",
            )
        }
        return null
    }

    /** Extracts a timer / reminder duration in minutes from natural EN/IT text. */
    fun extractTimerCue(
        text: String,
        source: NudgeSource,
        sourcePackage: String,
    ): NudgeItem? {
        val m = timerRegex.find(text) ?: return null
        val mins = m.groupValues[1].toIntOrNull()?.takeIf { it in 1..240 } ?: return null
        return NudgeItem(
            id = "timer_$mins",
            kind = NudgeKind.SET_TIMER,
            label = "Timer: ${mins}m",
            detail = "Start a $mins minute timer locally",
            source = source,
            sourcePackage = sourcePackage,
            timerMinutes = mins,
            sourceEngine = "Local · Clock",
        )
    }

    internal fun extractPersonName(text: String): String? {
        // English possessive: "Giulia's number", "Marco's email"
        Regex("""\b([A-ZÀ-ÿ][a-zà-ÿ]{2,18})'s\s+(?:phone|mobile|cell|number|e-?mail|mail|contact)\b""")
            .find(text)?.groupValues?.get(1)?.let { return it }
        // Italian "di <Name>": "numero di Luca", "mail di Giulia"
        Regex("""(?i)\b(?:numero|cellulare|contatto|mail|e-?mail)\s+di\s+([A-ZÀ-ÿa-zà-ÿ]{2,18})\b""")
            .find(text)?.groupValues?.get(1)?.let { return it.replaceFirstChar { ch -> ch.uppercaseChar() } }
        return null
    }

    private fun normalizeCurrency(raw: String): String = when (raw.lowercase(Locale.ROOT)) {
        "usd", "dollar", "dollars", "dollari" -> "USD"
        "gbp", "pound", "pounds" -> "GBP"
        "chf" -> "CHF"
        else -> "EUR"
    }

    private fun eurRate(code: String): Double = when (code) {
        "USD" -> 1.08
        "GBP" -> 0.85
        "CHF" -> 0.95
        else -> 1.0
    }
}
