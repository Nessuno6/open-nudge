package io.github.nessuno6.opennudge.core

import android.content.Context

/**
 * Strictly Local-First 3-Tier Proactive Cue Router:
 *
 * - **Tier 1 (Default — Instant On-Device, <2 ms, Zero Network)**:
 *   OpenNudge Nano-Net v2 + local CalendarProvider + ContactsProvider + System Intelligence
 *   + RAM Cue Memory + local math/timer/autofill engines.
 * - **Tier 2 (Intelligence Sync Plugin — Paired Charging Peer / Local SI LLM)**:
 *   Routes via Better Ecosystem Services' Intelligence Sync Plugin (`intel_run_llm` E2EE to your
 *   paired charging Galaxy Tab / PC GPU) or System Intelligence's local Gemini Nano / Qwen.
 *   Only invoked if Tier 1 produced zero cues on a genuine non-noise question.
 * - **Tier 3 (Optional Google Gemini API Key — Strictly Necessary Last Resort)**:
 *   OFF by default. Only called if Tier 1 & Tier 2 produced ZERO cues, the message is not
 *   noise/OTP/prompt-injection, is genuinely ambiguous (>=24 chars with a question/request),
 *   and is within the daily budget. Redacts all PII locally and sends with `store=false`.
 */
object HybridInferenceRouter {

    private val ambiguousAskHint = Regex(
        """(\?|\b(?:can you|could you|please|pls|puoi|riesci|mi dici|fammi sapere|what should|how do)\b)""",
        RegexOption.IGNORE_CASE,
    )

    suspend fun analyze(
        context: Context?,
        text: String,
        source: NudgeSource,
        sourcePackage: String,
        settings: NudgeSettings,
        conversationTitle: String? = null,
    ): List<NudgeItem> {
        // Tier 1: Always run 100% local first
        val local = NudgeExtractor.extractDetailed(
            text = text,
            source = source,
            sourcePackage = sourcePackage,
            settings = settings,
            conversationTitle = conversationTitle,
            context = context,
        )
        if (local.suppressedAsNoise) {
            OnDeviceNudgeModel.recordLocalHit()
            return emptyList()
        }
        if (local.nudges.isNotEmpty()) {
            OnDeviceNudgeModel.recordLocalHit()
            return local.nudges
        }

        // Only escalate past Tier 1 if message is genuinely ambiguous & worth analyzing
        if (text.trim().length < 24 || !ambiguousAskHint.containsMatchIn(text)) {
            OnDeviceNudgeModel.recordLocalHit()
            return emptyList()
        }

        val redacted = NudgeExtractor.redactPii(text).take(500)

        // Tier 2: Better Ecosystem Services Intelligence Sync Plugin (paired charging peer / local SI LLM)
        if (context != null && settings.intelligenceSyncEnabled) {
            val peerCues = runCatching {
                IntelligenceSyncClient.queryPeerOrLocalLlm(
                    context = context,
                    redactedText = redacted,
                    source = source,
                    sourcePackage = sourcePackage,
                    allowInternetRelay = settings.intelligenceSyncAllowInternet,
                )
            }.getOrDefault(emptyList())
            if (peerCues.isNotEmpty()) {
                OnDeviceNudgeModel.recordLocalHit()
                return peerCues.take(4)
            }
        }

        // Tier 3: Optional Google Gemini API key — strictly last resort when local + Intelligence Sync failed
        if (context != null &&
            settings.geminiFallbackEnabled &&
            GeminiFallbackClient.hasApiKey(context)
        ) {
            return runCatching {
                GeminiFallbackClient.queryLastResort(
                    context = context,
                    redactedText = redacted,
                    source = source,
                    sourcePackage = sourcePackage,
                    settings = settings,
                )
            }.getOrDefault(emptyList()).take(4)
        }

        OnDeviceNudgeModel.recordLocalHit()
        return emptyList()
    }
}
