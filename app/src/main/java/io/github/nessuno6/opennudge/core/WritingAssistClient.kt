package io.github.nessuno6.opennudge.core

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import io.github.nessuno6.opennudge.ime.NudgeKeyboardService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Keyboard **Writing Assist** client supporting all 6 tools:
 *  - Spelling and grammar
 *  - Writing style (Professional / Casual / Polite / Concise / Emoji)
 *  - Summarise
 *  - Bullet point
 *  - Table
 *  - Composer (with tone + length)
 *
 * Execution priority:
 *  1. **System Intelligence → Google AICore (Gemini Nano)** on-device NPU (zero app RAM bloat)
 *  2. **BES Intelligence Sync Plugin** charging peer offload (handled inside System Intelligence)
 *  3. **Optional Google Gemini API Key** ONLY if enabled by the user AND local/peer engines fail
 */
object WritingAssistClient {

    enum class Mode(val key: String, val label: String) {
        SPELLING_GRAMMAR("spelling_grammar", "Spelling and grammar"),
        WRITING_STYLE("writing_style", "Writing style"),
        SUMMARISE("summarise", "Summarise"),
        BULLET_POINT("bullet_point", "Bullet point"),
        TABLE("table", "Table"),
        COMPOSER("composer", "Composer"),
    }

    val TONES = listOf("Casual", "Professional", "Polite", "Concise", "Emoji")
    val LENGTHS = listOf("Short", "Medium", "Detailed")

    data class Response(
        val ok: Boolean,
        val text: String = "",
        val engine: String = "",
        val error: String = "",
    )

    private val SI_URI: Uri = Uri.parse("content://${NudgeKeyboardService.SI_AUTHORITY}")

    suspend fun run(
        context: Context,
        mode: Mode,
        text: String,
        tone: String = "Casual",
        length: String = "Medium",
        settings: NudgeSettings,
    ): Response = withContext(Dispatchers.IO) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            return@withContext Response(
                ok = false,
                error = if (mode == Mode.COMPOSER) "Type a short topic in the message box first" else "Type or select text first",
            )
        }

        // 1. Primary path: System Intelligence (AICore Gemini Nano first + Intelligence Sync peer fallback)
        var siError = ""
        if (ContextCompat.checkSelfPermission(context, NudgeKeyboardService.SI_PERMISSION) == PackageManager.PERMISSION_GRANTED) {
            val res = runCatching {
                val extras = Bundle().apply {
                    putString("mode", mode.key)
                    putString("text", clean)
                    putString("tone", tone)
                    putString("length", length)
                    putBoolean("allow_peer_offload", settings.intelligenceSyncEnabled)
                    putBoolean("allow_internet_offload", settings.intelligenceSyncAllowInternet)
                }
                context.contentResolver.call(SI_URI, "writing_assist", clean, extras)
            }
            val bundle = res.getOrNull()
            if (bundle != null && bundle.getBoolean("ok", false)) {
                val out = bundle.getString("result").orEmpty().trim()
                if (out.isNotBlank()) {
                    return@withContext Response(
                        ok = true,
                        text = out,
                        engine = bundle.getString("engine").orEmpty().ifBlank { "Gemini Nano (AICore)" },
                    )
                }
            }
            siError = res.exceptionOrNull()?.message
                ?: bundle?.getString("error").orEmpty()
        } else {
            siError = "Connect System Intelligence in OpenNudge → Context & privacy"
        }

        // 2. Last-resort fallback: Optional Google Gemini API Key (OFF by default, PII redacted, store=false)
        if (settings.geminiFallbackEnabled && GeminiFallbackClient.hasApiKey(context)) {
            val fallback = GeminiFallbackClient.queryWritingAssistLastResort(
                context = context,
                mode = mode,
                redactedText = NudgeExtractor.redactPii(clean),
                tone = tone,
                length = length,
                settings = settings,
            )
            if (fallback.ok) return@withContext fallback
        }

        Response(
            ok = false,
            error = siError.ifBlank { "AICore unavailable — approve OpenNudge in System Intelligence → Privacy" },
        )
    }
}
