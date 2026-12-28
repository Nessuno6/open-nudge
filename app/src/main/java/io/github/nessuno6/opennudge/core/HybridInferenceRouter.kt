package io.github.nessuno6.opennudge.core

import android.content.Context

/**
 * Strictly Local-Only Proactive Cue Router:
 * Runs grounded local Android providers (CalendarProvider, ContactsProvider, MediaStore,
 * System Intelligence semantic index, RAM Cue Memory, local math/timer/autofill engines)
 * with zero peer/cloud LLM escalation. Smart replies are handled separately by the user's
 * personal fine-tuned GGUF model hosted in System Intelligence.
 */
object HybridInferenceRouter {

    suspend fun analyze(
        context: Context?,
        text: String,
        source: NudgeSource,
        sourcePackage: String,
        settings: NudgeSettings,
        conversationTitle: String? = null,
    ): List<NudgeItem> {
        val local = NudgeExtractor.extractDetailed(
            text = text,
            source = source,
            sourcePackage = sourcePackage,
            settings = settings,
            conversationTitle = conversationTitle,
            context = context,
        )
        OnDeviceNudgeModel.recordLocalHit()
        if (local.suppressedAsNoise) {
            return emptyList()
        }
        return local.nudges
    }
}
