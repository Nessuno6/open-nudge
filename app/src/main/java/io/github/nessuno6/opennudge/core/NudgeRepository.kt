package io.github.nessuno6.opennudge.core

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * In-memory reactive store bridging NotificationListener, AccessibilityService,
 * the Companion App Playground, OnDeviceNudgeModel, and NudgeKeyboardService.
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
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val appCtx = context.applicationContext
        val p = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _settings.value = NudgeSettings(
            neuralModelEnabled = p.getBoolean("neural_enabled", true),
            neuralThreshold = p.getFloat("neural_threshold", 0.52f),
            showNudgeStrip = p.getBoolean("show_nudge_strip", true),
            hybridEnabled = p.getBoolean("hybrid_enabled", false),
            remoteEndpointUrl = p.getString("remote_url", "") ?: "",
            remoteModelName = p.getString("remote_model", "qwen2.5:7b") ?: "qwen2.5:7b",
            remoteApiKey = p.getString("remote_key", "") ?: "",
            screenContextEnabled = p.getBoolean("screen_enabled", true),
            notificationContextEnabled = p.getBoolean("notif_enabled", true),
            allowlistedPackages = p.getStringSet("allowlist", NudgeSettings.DEFAULT_ALLOWLIST)
                ?.toSet() ?: NudgeSettings.DEFAULT_ALLOWLIST,
            snippetEmail = p.getString("snippet_email", "me@example.com") ?: "me@example.com",
            snippetPhone = p.getString("snippet_phone", "+39 333 000 0000") ?: "+39 333 000 0000",
            snippetAddress = p.getString("snippet_address", "Via Torino 12, Milano") ?: "Via Torino 12, Milano",
        )
        scope.launch {
            OnDeviceNudgeModel.loadFromAssets(appCtx)
            _telemetry.value = OnDeviceNudgeModel.telemetry()
        }
    }

    fun updateSettings(context: Context, transform: (NudgeSettings) -> NudgeSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit()
            .putBoolean("neural_enabled", next.neuralModelEnabled)
            .putFloat("neural_threshold", next.neuralThreshold)
            .putBoolean("show_nudge_strip", next.showNudgeStrip)
            .putBoolean("hybrid_enabled", next.hybridEnabled)
            .putString("remote_url", next.remoteEndpointUrl)
            .putString("remote_model", next.remoteModelName)
            .putString("remote_key", next.remoteApiKey)
            .putBoolean("screen_enabled", next.screenContextEnabled)
            .putBoolean("notif_enabled", next.notificationContextEnabled)
            .putStringSet("allowlist", next.allowlistedPackages)
            .putString("snippet_email", next.snippetEmail)
            .putString("snippet_phone", next.snippetPhone)
            .putString("snippet_address", next.snippetAddress)
            .apply()
    }

    fun ingestContext(
        text: String,
        source: NudgeSource,
        sourcePackage: String,
        conversationTitle: String? = null,
    ) {
        if (sourcePackage in NudgeSettings.HARD_BLOCKED_PACKAGES) return
        val cfg = _settings.value
        _lastContextPreview.value = "${source.name} · ${text.take(90)}"

        scope.launch {
            val fresh = HybridInferenceRouter.analyze(
                text = text,
                source = source,
                sourcePackage = sourcePackage,
                settings = cfg,
                conversationTitle = conversationTitle,
            )
            _telemetry.value = OnDeviceNudgeModel.telemetry()
            if (fresh.isEmpty()) return@launch
            val merged = (fresh + _nudges.value)
                .distinctBy { it.id }
                .sortedByDescending { it.timestampMs }
                .take(8)
            _nudges.value = merged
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
