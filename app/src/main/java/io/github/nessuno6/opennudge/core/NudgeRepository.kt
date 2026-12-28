package io.github.nessuno6.opennudge.core

import android.content.Context
import io.github.nessuno6.opennudge.service.NudgeAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory reactive store bridging NotificationListener, AccessibilityService,
 * the Companion App Playground, OnDeviceNudgeModel, LocalProactiveCueEngine,
 * IntelligenceSyncClient, and NudgeKeyboardService.
 * Raw chat/screen messages are NEVER written to disk.
 */
object NudgeRepository {

    private const val PREFS = "open_nudge_prefs"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _nudges = MutableStateFlow<List<NudgeItem>>(emptyList())
    val nudges: StateFlow<List<NudgeItem>> = _nudges.asStateFlow()

    private val _suggestedReplies = MutableStateFlow<SuggestedRepliesState?>(null)
    val suggestedReplies: StateFlow<SuggestedRepliesState?> = _suggestedReplies.asStateFlow()

    private val _lastReplyStatus = MutableStateFlow("Idle · waiting for incoming chat")
    val lastReplyStatus: StateFlow<String> = _lastReplyStatus.asStateFlow()

    private val _settings = MutableStateFlow(NudgeSettings())
    val settings: StateFlow<NudgeSettings> = _settings.asStateFlow()

    private val _lastContextPreview = MutableStateFlow<String?>(null)
    val lastContextPreview: StateFlow<String?> = _lastContextPreview.asStateFlow()

    private val _telemetry = MutableStateFlow(OnDeviceNudgeModel.ModelTelemetry())
    val telemetry: StateFlow<OnDeviceNudgeModel.ModelTelemetry> = _telemetry.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        appContext = context.applicationContext
        if (initialized) return
        initialized = true
        val ctx = context.applicationContext
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _settings.value = NudgeSettings(
            neuralModelEnabled = p.getBoolean("neural_enabled", true),
            neuralThreshold = p.getFloat("neural_threshold", 0.50f),
            showNudgeStrip = p.getBoolean("show_nudge_strip", true),
            intelligenceSyncEnabled = p.getBoolean("intel_sync_enabled", true),
            intelligenceSyncAllowInternet = p.getBoolean("intel_sync_allow_internet", true),
            geminiFallbackEnabled = p.getBoolean("gemini_fallback_enabled", false),
            geminiModel = p.getString("gemini_model", "gemini-helium") ?: "gemini-helium",
            geminiDailyLimit = p.getInt("gemini_daily_limit", 15),
            screenContextEnabled = p.getBoolean("screen_enabled", true),
            notificationContextEnabled = p.getBoolean("notif_enabled", true),
            allowlistedPackages = (
                p.getStringSet("allowlist", NudgeSettings.DEFAULT_ALLOWLIST)?.toSet()
                    ?: NudgeSettings.DEFAULT_ALLOWLIST
                ) + NudgeSettings.DEFAULT_ALLOWLIST,
            snippetEmail = p.getString("snippet_email", "") ?: "",
            snippetPhone = p.getString("snippet_phone", "") ?: "",
            snippetAddress = p.getString("snippet_address", "") ?: "",
            snippetIban = p.getString("snippet_iban", "") ?: "",
        )
        scope.launch {
            OnDeviceNudgeModel.loadFromAssets(ctx)
            _telemetry.value = OnDeviceNudgeModel.telemetry()
        }
    }

    fun updateSettings(context: Context, transform: (NudgeSettings) -> NudgeSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        if (!next.showNudgeStrip) {
            screenJob?.cancel()
            draftJob?.cancel()
            replyJob?.cancel()
            _nudges.value = emptyList()
            _suggestedReplies.value = null
        }
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit()
            .putBoolean("neural_enabled", next.neuralModelEnabled)
            .putFloat("neural_threshold", next.neuralThreshold)
            .putBoolean("show_nudge_strip", next.showNudgeStrip)
            .putBoolean("intel_sync_enabled", next.intelligenceSyncEnabled)
            .putBoolean("intel_sync_allow_internet", next.intelligenceSyncAllowInternet)
            .putBoolean("gemini_fallback_enabled", next.geminiFallbackEnabled)
            .putString("gemini_model", next.geminiModel)
            .putInt("gemini_daily_limit", next.geminiDailyLimit)
            .putBoolean("screen_enabled", next.screenContextEnabled)
            .putBoolean("notif_enabled", next.notificationContextEnabled)
            .putStringSet("allowlist", next.allowlistedPackages)
            .putString("snippet_email", next.snippetEmail)
            .putString("snippet_phone", next.snippetPhone)
            .putString("snippet_address", next.snippetAddress)
            .putString("snippet_iban", next.snippetIban)
            .apply()
    }

    private const val NUDGE_TTL_MS = 45_000L

    @Volatile
    private var activePackage: String? = null

    @Volatile
    private var screenJob: Job? = null

    @Volatile
    private var draftJob: Job? = null

    @Volatile
    private var replyJob: Job? = null

    @Volatile
    private var inFlightReplyPkg: String? = null

    @Volatile
    private var inFlightReplyHash: Int = 0

    // RAM-only recent conversation turns per package so tapping the Galaxy AI icon can
    // immediately ask the fine-tuned model for 3 replies even if no new event just fired.
    private val recentTurnsByPackage = ConcurrentHashMap<String, Pair<String?, List<ChatTurn>>>()
    @Volatile
    private var lastConversationPackage: String? = null

    fun clearScreenContextIfDifferentPackage(pkg: String) {
        if (activePackage != pkg) {
            activePackage = pkg
            screenJob?.cancel()
            draftJob?.cancel()
            // Keep ONLY fresh cues belonging to this exact package (never leak across apps)
            _nudges.value = _nudges.value.filter { it.sourcePackage == pkg && !isExpired(it) }
            val currentReplies = _suggestedReplies.value
            if (currentReplies != null && (currentReplies.sourcePackage != pkg || isRepliesExpired(currentReplies))) {
                _suggestedReplies.value = null
            }
        } else {
            _nudges.value = _nudges.value.filterNot { isExpired(it) }
            val currentReplies = _suggestedReplies.value
            if (currentReplies != null && isRepliesExpired(currentReplies)) {
                _suggestedReplies.value = null
            }
        }
    }

    private fun isExpired(item: NudgeItem): Boolean =
        System.currentTimeMillis() - item.timestampMs > NUDGE_TTL_MS

    private fun isRepliesExpired(state: SuggestedRepliesState): Boolean =
        System.currentTimeMillis() - state.timestampMs > SuggestedRepliesEngine.REPLY_TTL_MS

    /**
     * Ingests a multi-turn chat thread (last 5–7 turns with `isSelf` roles) for Samsung-style
     * Suggested Replies. Immediately clears replies when the latest turn is outgoing (`isSelf == true`).
     */
    fun ingestConversationTurns(
        sourcePackage: String,
        conversationTitle: String?,
        turns: List<ChatTurn>,
        source: NudgeSource,
    ) {
        if (sourcePackage in NudgeSettings.HARD_BLOCKED_PACKAGES) return
        val cfg = _settings.value
        if (!cfg.showNudgeStrip) return
        if (source != NudgeSource.PLAYGROUND && sourcePackage !in cfg.allowlistedPackages) return

        if (turns.isNotEmpty()) {
            recentTurnsByPackage[sourcePackage] = conversationTitle to turns
            lastConversationPackage = sourcePackage
        }

        val lastTurn = turns.lastOrNull()
        if (lastTurn == null || lastTurn.isSelf) {
            // User already replied -> clear Suggested Replies immediately
            if (_suggestedReplies.value?.sourcePackage == sourcePackage || inFlightReplyPkg == sourcePackage) {
                replyJob?.cancel()
                inFlightReplyPkg = null
                inFlightReplyHash = 0
                _suggestedReplies.value = null
                _lastReplyStatus.value = "Cleared (latest turn is outgoing)"
            }
            return
        }

        if (!SuggestedRepliesEngine.shouldGenerateReplies(turns)) {
            _lastReplyStatus.value = "Skipped (sensitive/noise)"
            return
        }

        val incomingHash = SuggestedRepliesEngine.computeLastIncomingHash(turns)
        val existing = _suggestedReplies.value
        if (existing != null &&
            existing.sourcePackage == sourcePackage &&
            existing.lastIncomingHash == incomingHash &&
            !isRepliesExpired(existing)
        ) {
            return
        }
        // Do NOT cancel an identical in-flight generation (e.g. NotificationListener + AccessibilityService overlap)
        if (replyJob?.isActive == true &&
            inFlightReplyPkg == sourcePackage &&
            inFlightReplyHash == incomingHash
        ) {
            return
        }

        replyJob?.cancel()
        inFlightReplyPkg = sourcePackage
        inFlightReplyHash = incomingHash
        _lastReplyStatus.value = "Generating personal replies..."
        replyJob = scope.launch {
            val outcome = SuggestedRepliesEngine.generateDetailed(
                context = appContext,
                packageName = sourcePackage,
                conversationTitle = conversationTitle,
                turns = turns,
                settings = cfg,
            )
            _lastReplyStatus.value = outcome.status
            val generated = outcome.state
            if (generated != null && generated.replies.isNotEmpty()) {
                val activePkg = activePackage
                if (activePkg == null || activePkg == sourcePackage || source == NudgeSource.NOTIFICATION || source == NudgeSource.PLAYGROUND) {
                    _suggestedReplies.value = generated
                }
            }
            if (inFlightReplyPkg == sourcePackage && inFlightReplyHash == incomingHash) {
                inFlightReplyPkg = null
                inFlightReplyHash = 0
            }
        }
    }

    /** Directly sets replies for Playground testing when AICore/SI isn't connected on-device. */
    fun setSimulatedSuggestedReplies(
        sourcePackage: String,
        replies: List<String>,
        engine: String = "Playground preview",
    ) {
        if (replies.isEmpty()) return
        _suggestedReplies.value = SuggestedRepliesState(
            sourcePackage = sourcePackage,
            lastIncomingHash = replies.hashCode(),
            replies = replies.take(3),
            engine = engine,
        )
    }

    /**
     * Explicit on-demand 3-reply generation triggered when the user taps the Galaxy AI icon
     * on the keyboard toolbar. Captures the live visible chat via AccessibilityService (falling
     * back to the latest notification turns) and asks System Intelligence's fine-tuned GGUF model
     * for 3 fresh replies.
     */
    suspend fun generateRepliesOnDemand(
        context: Context,
        sourcePackage: String,
        forceRefresh: Boolean = true,
    ): SuggestedRepliesEngine.GenerationOutcome {
        init(context)
        val pkg = sourcePackage.ifBlank { activePackage ?: lastConversationPackage.orEmpty() }
        if (pkg in NudgeSettings.HARD_BLOCKED_PACKAGES) {
            return SuggestedRepliesEngine.GenerationOutcome(null, "Blocked in sensitive app")
        }

        val liveTurns = NudgeAccessibilityService.captureLatestTurns(pkg)
        val cachedPair = recentTurnsByPackage[pkg]
            ?: lastConversationPackage?.let { recentTurnsByPackage[it] }

        val title = cachedPair?.first
        val rawTurns = when {
            liveTurns.isNotEmpty() -> {
                if (pkg.isNotBlank()) {
                    recentTurnsByPackage[pkg] = title to liveTurns
                    lastConversationPackage = pkg
                }
                liveTurns
            }
            !cachedPair?.second.isNullOrEmpty() -> cachedPair!!.second
            else -> emptyList()
        }

        // If user explicitly tapped the AI button after already sending a reply, still use
        // the conversation up to the last incoming message so the model can generate 3 answers.
        val effectiveTurns = rawTurns.dropLastWhile { it.isSelf }
        if (effectiveTurns.isEmpty()) {
            val msg = "No incoming chat message found yet — open a chat and enable Accessibility or Notification access in Permissions"
            _lastReplyStatus.value = msg
            return SuggestedRepliesEngine.GenerationOutcome(null, msg)
        }

        replyJob?.cancel()
        inFlightReplyPkg = null
        inFlightReplyHash = 0
        _lastReplyStatus.value = "Generating 3 replies..."

        val outcome = SuggestedRepliesEngine.generateDetailed(
            context = context.applicationContext,
            packageName = pkg.ifBlank { context.packageName },
            conversationTitle = title,
            turns = effectiveTurns,
            settings = _settings.value,
            bypassCache = forceRefresh,
        )
        _lastReplyStatus.value = outcome.status
        outcome.state?.takeIf { it.replies.isNotEmpty() }?.let { state ->
            _suggestedReplies.value = state
        }
        return outcome
    }

    fun dismissSuggestedReplies() {
        replyJob?.cancel()
        inFlightReplyPkg = null
        inFlightReplyHash = 0
        _suggestedReplies.value = null
    }

    fun ingestContext(
        text: String,
        source: NudgeSource,
        sourcePackage: String,
        conversationTitle: String? = null,
    ) {
        if (sourcePackage in NudgeSettings.HARD_BLOCKED_PACKAGES) return
        val cfg = _settings.value
        if (!cfg.showNudgeStrip) return
        _lastContextPreview.value = "${source.name} · ${text.take(90)}"

        val job = scope.launch {
            val fresh = HybridInferenceRouter.analyze(
                context = appContext,
                text = text,
                source = source,
                sourcePackage = sourcePackage,
                settings = cfg,
                conversationTitle = conversationTitle,
            )
            _telemetry.value = OnDeviceNudgeModel.telemetry()

            if (source == NudgeSource.SCREEN_CONTEXT || source == NudgeSource.DRAFT) {
                val currentPkg = activePackage
                if (currentPkg != null && currentPkg != sourcePackage && source != NudgeSource.SCREEN_CONTEXT) {
                    return@launch
                }
                activePackage = sourcePackage
                // Grounded live screen context replaces stale screen/draft cues immediately
                val recentNotifs = _nudges.value.filter {
                    it.source == NudgeSource.NOTIFICATION &&
                        it.sourcePackage == sourcePackage &&
                        !isExpired(it)
                }
                _nudges.value = (fresh + recentNotifs)
                    .distinctBy { it.id }
                    .sortedByDescending { it.timestampMs }
                    .take(5)
                return@launch
            }

            if (fresh.isEmpty()) {
                _nudges.value = _nudges.value.filterNot { isExpired(it) }
                return@launch
            }
            val merged = (fresh + _nudges.value.filterNot { isExpired(it) })
                .distinctBy { it.id }
                .sortedByDescending { it.timestampMs }
                .take(6)
            _nudges.value = merged
        }

        when (source) {
            NudgeSource.SCREEN_CONTEXT -> {
                screenJob?.cancel()
                screenJob = job
            }
            NudgeSource.DRAFT -> {
                draftJob?.cancel()
                draftJob = job
            }
            else -> Unit
        }
    }

    fun dismiss(id: String) {
        _nudges.value = _nudges.value.filterNot { it.id == id }
    }

    fun clearAll() {
        replyJob?.cancel()
        _nudges.value = emptyList()
        _suggestedReplies.value = null
        _lastContextPreview.value = null
    }
}
