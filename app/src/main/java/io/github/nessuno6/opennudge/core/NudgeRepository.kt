package io.github.nessuno6.opennudge.core

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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
            allowlistedPackages = p.getStringSet("allowlist", NudgeSettings.DEFAULT_ALLOWLIST)
                ?.toSet() ?: NudgeSettings.DEFAULT_ALLOWLIST,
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
            _nudges.value = emptyList()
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

    fun clearScreenContextIfDifferentPackage(pkg: String) {
        if (activePackage != pkg) {
            activePackage = pkg
            screenJob?.cancel()
            draftJob?.cancel()
            // Keep ONLY fresh cues belonging to this exact package (never leak across apps)
            _nudges.value = _nudges.value.filter { it.sourcePackage == pkg && !isExpired(it) }
        } else {
            _nudges.value = _nudges.value.filterNot { isExpired(it) }
        }
    }

    private fun isExpired(item: NudgeItem): Boolean =
        System.currentTimeMillis() - item.timestampMs > NUDGE_TTL_MS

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
        _nudges.value = emptyList()
        _lastContextPreview.value = null
    }
}
