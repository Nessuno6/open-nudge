package io.github.nessuno6.opennudge.core

import kotlinx.serialization.Serializable

@Serializable
enum class NudgeKind {
    CALENDAR_EVENT,
    CALENDAR_AVAILABILITY,
    OPEN_MAPS,
    PICK_PHOTOS,
    CONTACT_INFO,
    BOOKING_RECALL,
    SET_TIMER,
    MATH_RESULT,
    AUTOFILL_SNIPPET,
    QUICK_REPLY,
}

enum class NudgeSource {
    NOTIFICATION,
    SCREEN_CONTEXT,
    PLAYGROUND,
    DRAFT,
}

data class NudgeItem(
    val id: String,
    val kind: NudgeKind,
    val label: String,
    val detail: String,
    val source: NudgeSource,
    val sourcePackage: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val eventTitle: String? = null,
    val eventTimeMillis: Long? = null,
    val locationQuery: String? = null,
    val photoQuery: String? = null,
    val insertText: String? = null,
    val timerMinutes: Int? = null,
    val confidence: Float? = null,
    val sourceEngine: String = "Local",
)

data class NudgeSettings(
    val neuralModelEnabled: Boolean = true,
    val neuralThreshold: Float = 0.50f,
    val showNudgeStrip: Boolean = true,
    // Tier 2: Optional self-hosted LAN/WireGuard server
    val hybridEnabled: Boolean = false,
    val remoteEndpointUrl: String = "",
    val remoteModelName: String = "qwen2.5:7b",
    val remoteApiKey: String = "",
    // Tier 3: Optional Google Gemini API key — strictly last-resort when all local engines cannot resolve
    val geminiFallbackEnabled: Boolean = false,
    val geminiModel: String = "gemini-helium",
    val geminiDailyLimit: Int = 15,
    // Context sources
    val screenContextEnabled: Boolean = true,
    val notificationContextEnabled: Boolean = true,
    val allowlistedPackages: Set<String> = DEFAULT_ALLOWLIST,
    // Local-only autofill vault (never sent to cloud)
    val snippetEmail: String = "me@example.com",
    val snippetPhone: String = "+39 333 000 0000",
    val snippetAddress: String = "Via Torino 12, Milano",
    val snippetIban: String = "",
) {
    companion object {
        val DEFAULT_ALLOWLIST = setOf(
            "io.github.nessuno6.opennudge",
            "com.whatsapp",
            "org.telegram.messenger",
            "org.thoughtcrime.securesms",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.google.android.gm",
            "com.android.shell",
        )

        /** Packages that are ALWAYS blocked from screen/notification reading. */
        val HARD_BLOCKED_PACKAGES = setOf(
            "com.android.systemui",
            "com.samsung.android.samsungpass",
            "com.x8bit.bitwarden",
            "keepass2android.keepass2android",
            "com.kunzisoft.keepass.free",
            "com.google.android.apps.authenticator2",
            "com.beemdevelopment.aegis",
        )
    }
}
