package io.github.nessuno6.opennudge.core

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.Size
import androidx.core.content.FileProvider
import io.github.nessuno6.opennudge.ime.ImeImageCommitHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class ClipboardEntry(
    val id: String,
    val text: String = "",
    val imageUri: String? = null,
    val localImageFile: String? = null,
    val mimeType: String = "text/plain",
    val timestampMs: Long = System.currentTimeMillis(),
    val pinned: Boolean = false,
    val sensitive: Boolean = false,
    val sourceDevice: String = "This device",
    val syncedFromPeer: Boolean = false,
)

/**
 * Privacy-first **Clipboard History + Samsung-style Paste Suggestion + Cross-Device Sync**.
 *
 * - Immediately copies captured image bytes into private storage (`filesDir/clip_images/<id>.<ext>`)
 *   while the temporary Android clipboard grant is active and serves them through OpenNudge's own
 *   `FileProvider` (`${applicationId}.fileprovider`), cleaning up deleted/evicted files automatically.
 * - Detects sensitive clips (`EXTRA_IS_SENSITIVE`, OTP codes, cards, IBANs, bearer tokens) and keeps
 *   them strictly local & ephemeral (never persisted to SharedPreferences, never synced, auto-expired in 60s).
 * - Integrates with Better Ecosystem Services (`IntelligenceSyncClient`) status and uses AES-256-GCM
 *   encrypted LAN peer sync as clean local fallback when BES is unavailable.
 */
object SharedClipboardManager {

    private const val PREFS = "open_nudge_clipboard_prefs"
    private const val KEY_HISTORY = "clipboard_history_json"
    private const val KEY_SYNC_ENABLED = "clipboard_sync_enabled"
    private const val KEY_SYNC_ROOM = "clipboard_sync_room"
    private const val KEY_LAST_CLIP_SIG = "last_seen_clip_sig"
    internal const val MAX_ITEMS = 40
    // Exact Samsung Honeyboard SmartCandidate TTL (0x1D4C0 = 120,000 ms)
    internal const val SUGGESTION_TTL_MS = 120_000L
    internal const val SENSITIVE_TTL_MS = 60_000L
    private const val SYNC_PORT = 49261

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val otpRegex = Regex("""^\s*\d{4,8}\s*$""")
    private val cardRegex = Regex("""\b\d{4}[\s-]?\d{4}[\s-]?\d{4}[\s-]?\d{4}\b""")
    private val ibanRegex = Regex("""(?i)^\s*[A-Z]{2}\d{2}[A-Z0-9]{11,26}\s*$""")
    private val bearerRegex = Regex("""\bBearer\s+[A-Za-z0-9._-]{12,}\b""")

    private val _history = MutableStateFlow<List<ClipboardEntry>>(emptyList())
    val history: StateFlow<List<ClipboardEntry>> = _history.asStateFlow()

    private val _suggestion = MutableStateFlow<ClipboardEntry?>(null)
    val suggestion: StateFlow<ClipboardEntry?> = _suggestion.asStateFlow()

    private val _syncEnabled = MutableStateFlow(true)
    val syncEnabled: StateFlow<Boolean> = _syncEnabled.asStateFlow()

    private val _syncRoomKey = MutableStateFlow("opennudge-private-lan")
    val syncRoomKey: StateFlow<String> = _syncRoomKey.asStateFlow()

    private val _lastSyncStatus = MutableStateFlow("Ready on local Wi-Fi")
    val lastSyncStatus: StateFlow<String> = _lastSyncStatus.asStateFlow()

    private val deviceId: String = "${Build.MODEL}-${Build.DEVICE}".take(28)
    private val thumbnails = LinkedHashMap<String, Bitmap>()

    @Volatile private var initialized = false
    @Volatile private var appContext: Context? = null
    @Volatile private var lastBroadcastSignature: String = ""
    @Volatile private var lastSeenClipSignature: String = ""
    @Volatile private var suggestionExpiryJob: Job? = null
    @Volatile private var listenerStarted = false
    @Volatile private var suppressCaptureUntilMs: Long = 0L
    @Volatile private var activeSyncSocket: DatagramSocket? = null

    @Serializable
    private data class SyncWirePacket(
        val sender: String,
        val id: String,
        val text: String,
        val timestampMs: Long,
    )

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (initialized) return
        initialized = true

        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _syncEnabled.value = p.getBoolean(KEY_SYNC_ENABLED, true)
        _syncRoomKey.value = p.getString(KEY_SYNC_ROOM, "opennudge-private-lan") ?: "opennudge-private-lan"
        lastSeenClipSignature = p.getString(KEY_LAST_CLIP_SIG, "") ?: ""

        val saved = p.getString(KEY_HISTORY, null)
        if (!saved.isNullOrBlank()) {
            runCatching {
                _history.value = json.decodeFromString(ListSerializer(ClipboardEntry.serializer()), saved)
                    .filterNot { it.sensitive }
                    .take(MAX_ITEMS)
            }
        }

        // Sweep orphaned clip_images / clip_thumbs files not referenced by persisted history
        scope.launch {
            sweepOrphanedFiles(ctx, _history.value)
            refreshSyncStatusFromEcosystem(ctx)
        }

        // Attach live Android ClipboardManager listener
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.addPrimaryClipChangedListener {
            if (isCaptureSuppressed()) return@addPrimaryClipChangedListener
            captureCurrentPrimaryClip(ctx, cm, broadcastToPeers = true, fromListener = true)
        }
        if (cm != null) {
            // Cold-start sync: record current primaryClip into history ONLY if unseen, never re-pop old clip as Paste pill
            captureCurrentPrimaryClip(ctx, cm, broadcastToPeers = false, fromListener = false)
        }

        if (_syncEnabled.value) {
            startPeerSyncListener()
        }
    }

    /**
     * Runs [block] while temporarily suppressing `OnPrimaryClipChangedListener` capture,
     * used for fallback image paste (`ClipData.newUri`) and peer-sync mirroring so internal
     * writes never trigger self-echo or re-pop the Paste pill.
     */
    fun <T> runWithSuppressedCapture(holdMs: Long = 350L, block: () -> T): T {
        suppressCaptureUntilMs = System.currentTimeMillis() + holdMs
        return try {
            block()
        } finally {
            suppressCaptureUntilMs = maxOf(suppressCaptureUntilMs, System.currentTimeMillis() + 180L)
        }
    }

    private fun isCaptureSuppressed(): Boolean = System.currentTimeMillis() < suppressCaptureUntilMs

    fun refreshFromSystem(context: Context) {
        if (!isCaptureSuppressed()) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (cm != null) {
                captureCurrentPrimaryClip(context.applicationContext, cm, broadcastToPeers = false, fromListener = false)
            }
        }
        pruneExpired()
    }

    fun getOwnedImageFile(context: Context, entry: ClipboardEntry): File? {
        val fileName = entry.localImageFile?.takeIf { it.isNotBlank() } ?: return null
        val file = File(clipImagesDir(context), fileName)
        return if (file.isFile && file.length() > 0L) file else null
    }

    fun getOwnedImageUri(context: Context, entry: ClipboardEntry): Uri? {
        val file = getOwnedImageFile(context, entry) ?: return null
        return runCatching {
            FileProvider.getUriForFile(context, ImeImageCommitHelper.fileProviderAuthority(context.packageName), file)
        }.getOrNull()
    }

    fun thumbnailFor(entryId: String): Bitmap? = synchronized(thumbnails) { thumbnails[entryId] }

    fun isFromRemoteDevice(entry: ClipboardEntry): Boolean {
        if (entry.syncedFromPeer) return true
        val src = entry.sourceDevice.trim()
        return src.isNotEmpty() && src != "This device" && src != Build.MODEL
    }

    suspend fun loadThumbnail(context: Context, entry: ClipboardEntry): Bitmap? {
        synchronized(thumbnails) { thumbnails[entry.id] }?.let { return it }
        if (entry.imageUri == null && entry.localImageFile == null) return null
        return withContext(Dispatchers.IO) {
            val cacheFile = File(clipThumbsDir(context), "${entry.id}.jpg")
            if (!entry.sensitive && cacheFile.exists()) {
                runCatching { BitmapFactory.decodeFile(cacheFile.absolutePath) }.getOrNull()?.let { bmp ->
                    cacheThumbInMemory(entry.id, bmp)
                    return@withContext bmp
                }
            }
            val ownedFile = getOwnedImageFile(context, entry)
            val bmp = if (ownedFile != null) {
                decodeThumbnailFromFile(ownedFile)
            } else {
                val uri = entry.imageUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
                uri?.let { decodeThumbnailFromUri(context, it) }
            } ?: return@withContext null

            cacheThumbInMemory(entry.id, bmp)
            if (!entry.sensitive) {
                persistThumbToDisk(context, entry.id, bmp)
            }
            bmp
        }
    }

    private fun decodeThumbnailFromFile(file: File): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            if (maxDim > 320) {
                while (maxDim / (sample * 2) >= 256) sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }

    private fun decodeThumbnailFromUri(context: Context, uri: Uri): Bitmap? {
        runCatching {
            context.contentResolver.loadThumbnail(uri, Size(256, 256), null)
        }.getOrNull()?.let { return it }

        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            if (maxDim > 320) {
                while (maxDim / (sample * 2) >= 256) sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        }.getOrNull()
    }

    private fun cacheThumbInMemory(entryId: String, bmp: Bitmap) {
        synchronized(thumbnails) {
            thumbnails[entryId] = bmp
            if (thumbnails.size > 24) {
                val oldest = thumbnails.keys.firstOrNull()
                if (oldest != null) thumbnails.remove(oldest)
            }
        }
    }

    private fun persistThumbToDisk(context: Context, entryId: String, bmp: Bitmap) {
        runCatching {
            val dir = clipThumbsDir(context).apply { mkdirs() }
            FileOutputStream(File(dir, "$entryId.jpg")).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
        }
    }

    fun setSyncEnabled(context: Context, enabled: Boolean) {
        _syncEnabled.value = enabled
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SYNC_ENABLED, enabled).apply()
        if (enabled) {
            startPeerSyncListener()
            scope.launch { refreshSyncStatusFromEcosystem(context.applicationContext) }
        } else {
            stopPeerSyncListener()
            _lastSyncStatus.value = "Sync off (local only)"
        }
    }

    fun setSyncRoomKey(context: Context, room: String) {
        val clean = room.trim().ifBlank { "opennudge-private-lan" }
        _syncRoomKey.value = clean
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_SYNC_ROOM, clean).apply()
    }

    fun dismissSuggestion() {
        suggestionExpiryJob?.cancel()
        suggestionExpiryJob = null
        _suggestion.value = null
    }

    fun togglePin(id: String) {
        val updated = _history.value.map {
            if (it.id == id) it.copy(pinned = !it.pinned) else it
        }.sortedWith(compareByDescending<ClipboardEntry> { it.pinned }.thenByDescending { it.timestampMs })
        _history.value = updated
        persistHistory()
    }

    /** Samsung Clipboard Pin-mode batch apply: toggles pin on selected items (unpins if all pinned, else pins all). */
    fun applyPinSelection(ids: Set<String>) {
        if (ids.isEmpty()) return
        val current = _history.value
        val allPinned = current.filter { it.id in ids }.all { it.pinned }
        val targetPinned = !allPinned
        _history.value = current.map {
            if (it.id in ids) it.copy(pinned = targetPinned) else it
        }.sortedWith(compareByDescending<ClipboardEntry> { it.pinned }.thenByDescending { it.timestampMs })
        persistHistory()
    }

    fun deleteEntries(ids: Set<String>) {
        if (ids.isEmpty()) return
        val removed = _history.value.filter { it.id in ids }
        _history.value = _history.value.filterNot { it.id in ids }
        if (_suggestion.value?.id in ids) dismissSuggestion()
        cleanupMediaForEntries(removed)
        persistHistory()
    }

    fun deleteEntry(id: String) {
        deleteEntries(setOf(id))
    }

    fun clearUnpinned() {
        val removed = _history.value.filterNot { it.pinned }
        _history.value = _history.value.filter { it.pinned }
        if (_suggestion.value?.pinned != true) dismissSuggestion()
        cleanupMediaForEntries(removed)
        persistHistory()
    }

    fun addManualOrTestClip(text: String, sourceDevice: String = Build.MODEL, syncedFromPeer: Boolean = false) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val sensitive = isSensitiveText(clean)
        val entry = ClipboardEntry(
            id = UUID.randomUUID().toString(),
            text = clean.take(4000),
            timestampMs = System.currentTimeMillis(),
            sensitive = sensitive,
            sourceDevice = sourceDevice,
            syncedFromPeer = syncedFromPeer,
        )
        insertEntry(entry, showSuggestion = true)
        if (!sensitive && !syncedFromPeer && _syncEnabled.value) {
            broadcastEntryToPeers(entry)
        }
    }

    private fun captureCurrentPrimaryClip(
        context: Context,
        cm: ClipboardManager,
        broadcastToPeers: Boolean = true,
        fromListener: Boolean = true,
    ) {
        if (isCaptureSuppressed()) return
        val clip = runCatching { cm.primaryClip }.getOrNull() ?: return
        if (clip.itemCount == 0) return
        val desc = clip.description
        val clipTimestamp = if (Build.VERSION.SDK_INT >= 26) desc?.timestamp ?: 0L else 0L
        val isSensitiveFlag = if (Build.VERSION.SDK_INT >= 33) {
            desc?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
        } else {
            false
        }
        val item = clip.getItemAt(0)
        val uri = item.uri
        val rawText = runCatching { item.coerceToText(context)?.toString() }.getOrNull().orEmpty().trim()

        val sig = "$clipTimestamp|${uri?.toString() ?: rawText.hashCode()}"
        // Match Samsung Honeyboard: NEVER re-trigger a Paste pill for an already-seen clip
        if (sig == lastSeenClipSignature) return
        lastSeenClipSignature = sig
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LAST_CLIP_SIG, sig).apply()

        val now = System.currentTimeMillis()
        val effectiveTs = if (clipTimestamp > 0L && clipTimestamp <= now) clipTimestamp else now
        val isFreshEnough = fromListener || (clipTimestamp > 0L && now - clipTimestamp <= SUGGESTION_TTL_MS)

        if (uri != null && isImageClip(desc, uri)) {
            val rawMime = (0 until (desc?.mimeTypeCount ?: 0))
                .mapNotNull { desc?.getMimeType(it) }
                .firstOrNull { it.startsWith("image/", ignoreCase = true) }
                ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
                ?: "image/png"
            val normalizedMime = ImeImageCommitHelper.normalizeImageMime(rawMime)
            val entryId = UUID.randomUUID().toString()
            val fileName = "$entryId.${ImeImageCommitHelper.extensionForMime(normalizedMime)}"
            val destFile = File(clipImagesDir(context), fileName)

            // Open the InputStream SYNCHRONOUSLY while the temporary clipboard URI grant is guaranteed active,
            // then stream-copy the bytes off the main thread on Dispatchers.IO.
            val openStream: InputStream? = runCatching {
                context.contentResolver.openInputStream(uri)
            }.getOrNull()

            val initialEntry = ClipboardEntry(
                id = entryId,
                text = "Image",
                imageUri = uri.toString(),
                localImageFile = null,
                mimeType = normalizedMime,
                timestampMs = effectiveTs,
                sensitive = isSensitiveFlag,
                sourceDevice = Build.MODEL,
            )
            insertEntry(initialEntry, showSuggestion = isFreshEnough)

            scope.launch {
                val copied = if (openStream != null) {
                    openStream.use { stream ->
                        ImeImageCommitHelper.copyStreamBounded(stream, destFile)
                    }
                } else {
                    false
                }

                if (copied && destFile.isFile && destFile.length() > 0L) {
                    val ownedUri = runCatching {
                        FileProvider.getUriForFile(
                            context,
                            ImeImageCommitHelper.fileProviderAuthority(context.packageName),
                            destFile,
                        )
                    }.getOrNull()
                    if (ownedUri != null) {
                        updateEntryImageFile(entryId, fileName, ownedUri.toString())
                    }
                    val bmp = decodeThumbnailFromFile(destFile)
                    if (bmp != null) {
                        cacheThumbInMemory(entryId, bmp)
                        if (!isSensitiveFlag) {
                            persistThumbToDisk(context, entryId, bmp)
                        }
                    }
                } else {
                    destFile.delete()
                    val bmp = decodeThumbnailFromUri(context, uri)
                    if (bmp != null) {
                        cacheThumbInMemory(entryId, bmp)
                        if (!isSensitiveFlag) {
                            persistThumbToDisk(context, entryId, bmp)
                        }
                    }
                }
            }
            return
        }

        if (rawText.isEmpty()) return

        val sensitive = isSensitiveFlag || isSensitiveText(rawText)
        val entry = ClipboardEntry(
            id = UUID.randomUUID().toString(),
            text = rawText.take(4000),
            timestampMs = effectiveTs,
            sensitive = sensitive,
            sourceDevice = Build.MODEL,
        )
        insertEntry(entry, showSuggestion = isFreshEnough)
        if (broadcastToPeers && !sensitive && _syncEnabled.value) {
            broadcastEntryToPeers(entry)
        }
    }

    private fun isImageClip(desc: ClipDescription?, uri: Uri): Boolean {
        if (desc?.hasMimeType("image/*") == true) return true
        val count = desc?.mimeTypeCount ?: 0
        for (i in 0 until count) {
            if (desc?.getMimeType(i)?.startsWith("image/", ignoreCase = true) == true) return true
        }
        val s = uri.toString().lowercase()
        return s.contains("image") || s.endsWith(".png") || s.endsWith(".jpg") || s.endsWith(".jpeg") || s.endsWith(".webp")
    }

    private fun updateEntryImageFile(entryId: String, localFileName: String, ownedUri: String) {
        val current = _history.value
        val updated = current.map { entry ->
            if (entry.id == entryId) {
                entry.copy(imageUri = ownedUri, localImageFile = localFileName)
            } else {
                entry
            }
        }
        _history.value = updated
        val sug = _suggestion.value
        if (sug?.id == entryId) {
            _suggestion.value = sug.copy(imageUri = ownedUri, localImageFile = localFileName)
        }
        persistHistory()
    }

    private fun insertEntry(entry: ClipboardEntry, showSuggestion: Boolean) {
        val current = _history.value
        val (next, evicted) = mergeHistoryWithEviction(current, entry, MAX_ITEMS)
        _history.value = next
        if (evicted.isNotEmpty()) {
            cleanupMediaForEntries(evicted)
        }
        if (showSuggestion) {
            _suggestion.value = entry
            val ttl = if (entry.sensitive) SENSITIVE_TTL_MS else SUGGESTION_TTL_MS
            val remaining = (ttl - (System.currentTimeMillis() - entry.timestampMs)).coerceAtLeast(0L)
            suggestionExpiryJob?.cancel()
            if (remaining > 0L) {
                suggestionExpiryJob = scope.launch {
                    delay(remaining)
                    if (_suggestion.value?.id == entry.id) {
                        _suggestion.value = null
                    }
                    if (entry.sensitive) {
                        pruneExpired()
                    }
                }
            } else {
                _suggestion.value = null
            }
        }
        persistHistory()
    }

    internal fun pruneExpired(nowMs: Long = System.currentTimeMillis()) {
        val expiredSensitive = _history.value.filter { it.sensitive && nowMs - it.timestampMs > SENSITIVE_TTL_MS }
        if (expiredSensitive.isNotEmpty()) {
            val expiredIds = expiredSensitive.map { it.id }.toSet()
            _history.value = _history.value.filterNot { it.id in expiredIds }
            cleanupMediaForEntries(expiredSensitive)
        }
        val sug = _suggestion.value
        if (sug != null) {
            val ttl = if (sug.sensitive) SENSITIVE_TTL_MS else SUGGESTION_TTL_MS
            if (nowMs - sug.timestampMs > ttl) {
                dismissSuggestion()
            }
        }
    }

    private fun cleanupMediaForEntries(entries: List<ClipboardEntry>) {
        if (entries.isEmpty()) return
        synchronized(thumbnails) {
            entries.forEach { thumbnails.remove(it.id) }
        }
        val ctx = appContext ?: return
        val thumbDir = clipThumbsDir(ctx)
        val imgDir = clipImagesDir(ctx)
        scope.launch {
            entries.forEach { entry ->
                runCatching { File(thumbDir, "${entry.id}.jpg").delete() }
                entry.localImageFile?.takeIf { it.isNotBlank() }?.let { fileName ->
                    runCatching { File(imgDir, fileName).delete() }
                }
                // Also clean up any matching <id>.* image file even if localImageFile wasn't set yet
                imgDir.listFiles { _, name -> name.startsWith("${entry.id}.") }?.forEach {
                    runCatching { it.delete() }
                }
            }
        }
    }

    private fun sweepOrphanedFiles(context: Context, retained: List<ClipboardEntry>) {
        val retainedIds = retained.map { it.id }.toSet()
        val retainedFiles = retained.mapNotNull { it.localImageFile }.toSet()
        clipThumbsDir(context).listFiles()?.forEach { file ->
            val id = file.name.removeSuffix(".jpg")
            if (id !in retainedIds) runCatching { file.delete() }
        }
        clipImagesDir(context).listFiles()?.forEach { file ->
            val prefixId = file.name.substringBefore('.')
            if (file.name !in retainedFiles && prefixId !in retainedIds) {
                runCatching { file.delete() }
            }
        }
    }

    private fun clipImagesDir(context: Context): File =
        File(context.filesDir, ImeImageCommitHelper.CLIP_IMAGES_DIR)

    private fun clipThumbsDir(context: Context): File =
        File(context.cacheDir, "clip_thumbs")

    private fun persistHistory() {
        val ctx = appContext ?: return
        val safeList = _history.value.filterNot { it.sensitive }.take(MAX_ITEMS)
        val encoded = runCatching {
            json.encodeToString(ListSerializer(ClipboardEntry.serializer()), safeList)
        }.getOrNull() ?: return
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_HISTORY, encoded).apply()
    }

    internal fun isSensitiveText(text: String): Boolean {
        return otpRegex.matches(text) ||
            cardRegex.containsMatchIn(text) ||
            ibanRegex.matches(text) ||
            bearerRegex.containsMatchIn(text)
    }

    /**
     * Pure Samsung Honeyboard SmartCandidate visibility policy (unit-testable):
     * - Field must allow clipboard suggestions (not password / `disableSmartCandidate`) and be empty.
     * - Entry must not be expired (120s normal, 60s sensitive).
     * - Image clips only appear when the active editor advertises a matching image MIME type.
     */
    internal fun isPastePillEligible(
        entry: ClipboardEntry?,
        clipTextAllowedForField: Boolean,
        isFieldEmptyForClip: Boolean,
        acceptedMimeTypes: List<String>,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (entry == null || !clipTextAllowedForField || !isFieldEmptyForClip) return false
        val ttl = if (entry.sensitive) SENSITIVE_TTL_MS else SUGGESTION_TTL_MS
        if (nowMs - entry.timestampMs > ttl) return false
        if (entry.imageUri != null || entry.localImageFile != null) {
            return when (ImeImageCommitHelper.negotiateTargetMime(entry.mimeType, acceptedMimeTypes)) {
                is ImeImageCommitHelper.MimeDecision.KeepOriginal,
                is ImeImageCommitHelper.MimeDecision.Transcode -> true
                is ImeImageCommitHelper.MimeDecision.FallbackOnly -> false
            }
        }
        return entry.text.isNotBlank()
    }

    /** Pure deduplication + pin-first sort + MAX_ITEMS eviction helper (returns retained & evicted lists). */
    internal fun mergeHistoryWithEviction(
        current: List<ClipboardEntry>,
        incoming: ClipboardEntry,
        maxItems: Int = MAX_ITEMS,
    ): Pair<List<ClipboardEntry>, List<ClipboardEntry>> {
        val duplicates = current.filter {
            it.id == incoming.id ||
                (incoming.imageUri != null && it.imageUri == incoming.imageUri) ||
                (incoming.imageUri == null && it.imageUri == null && it.text == incoming.text)
        }
        val preservedPin = incoming.pinned || duplicates.any { it.pinned }
        val effectiveIncoming = if (preservedPin != incoming.pinned) incoming.copy(pinned = preservedPin) else incoming
        val deduped = current.filterNot { it in duplicates }
        val sorted = (listOf(effectiveIncoming) + deduped)
            .sortedWith(compareByDescending<ClipboardEntry> { it.pinned }.thenByDescending { it.timestampMs })
        val retained = sorted.take(maxItems)
        val overflow = sorted.drop(maxItems)
        val evicted = (duplicates.filterNot { it.id == effectiveIncoming.id } + overflow).distinctBy { it.id }
        return retained to evicted
    }

    // -------------------------------------------------------------------------
    // Ecosystem Integration (BES Intelligence Sync) + AES-256-GCM LAN Peer Sync
    // -------------------------------------------------------------------------
    private fun refreshSyncStatusFromEcosystem(context: Context) {
        if (!_syncEnabled.value) {
            _lastSyncStatus.value = "Sync off (local only)"
            return
        }
        val intel = runCatching { IntelligenceSyncClient.queryStatus(context, allowInternet = false) }.getOrNull()
        _lastSyncStatus.value = when {
            intel?.paired == true && intel.peerName.isNotBlank() ->
                "Intelligence Sync (${intel.peerName}) + LAN fallback"
            intel?.paired == true ->
                "Intelligence Sync paired + LAN fallback"
            else ->
                "Ready on local Wi-Fi (AES-256-GCM)"
        }
    }

    private fun deriveAesKey(room: String): SecretKeySpec {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest("opennudge-clip-v1:$room".toByteArray(Charsets.UTF_8))
        return SecretKeySpec(hash, "AES")
    }

    private fun encryptPacket(plainJson: String, room: String): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveAesKey(room), GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
        return iv + ct
    }

    private fun decryptPacket(payload: ByteArray, length: Int, room: String): String? {
        if (length <= 28) return null
        return runCatching {
            val iv = payload.copyOfRange(0, 12)
            val ct = payload.copyOfRange(12, length)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveAesKey(room), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun broadcastEntryToPeers(entry: ClipboardEntry) {
        if (entry.sensitive || entry.text.isBlank() || entry.text.length > 3200) return
        val sig = "${entry.text.hashCode()}_${entry.timestampMs / 2000}"
        if (sig == lastBroadcastSignature) return
        lastBroadcastSignature = sig

        scope.launch {
            runCatching {
                val wire = json.encodeToString(
                    SyncWirePacket.serializer(),
                    SyncWirePacket(
                        sender = deviceId,
                        id = entry.id,
                        text = entry.text,
                        timestampMs = entry.timestampMs,
                    ),
                )
                val enc = encryptPacket(wire, _syncRoomKey.value)
                val b64 = "ONCLIP1:" + Base64.encodeToString(enc, Base64.NO_WRAP)
                val bytes = b64.toByteArray(Charsets.UTF_8)
                DatagramSocket().use { sock ->
                    sock.broadcast = true
                    val packet = DatagramPacket(
                        bytes,
                        bytes.size,
                        InetAddress.getByName("255.255.255.255"),
                        SYNC_PORT,
                    )
                    sock.send(packet)
                }
                _lastSyncStatus.value = "Shared clip on local Wi-Fi"
            }
        }
    }

    private fun stopPeerSyncListener() {
        runCatching { activeSyncSocket?.close() }
        activeSyncSocket = null
        listenerStarted = false
    }

    private fun startPeerSyncListener() {
        if (listenerStarted || !_syncEnabled.value) return
        listenerStarted = true
        scope.launch {
            runCatching {
                DatagramSocket(SYNC_PORT).use { sock ->
                    activeSyncSocket = sock
                    sock.broadcast = true
                    val buf = ByteArray(8192)
                    while (_syncEnabled.value && !sock.isClosed) {
                        val packet = DatagramPacket(buf, buf.size)
                        sock.receive(packet)
                        if (!_syncEnabled.value) continue
                        val raw = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        if (!raw.startsWith("ONCLIP1:")) continue
                        val enc = runCatching {
                            Base64.decode(raw.removePrefix("ONCLIP1:"), Base64.NO_WRAP)
                        }.getOrNull() ?: continue
                        val plain = decryptPacket(enc, enc.size, _syncRoomKey.value) ?: continue
                        val msg = runCatching {
                            json.decodeFromString(SyncWirePacket.serializer(), plain)
                        }.getOrNull() ?: continue
                        if (msg.sender == deviceId || msg.text.isBlank()) continue
                        if (isSensitiveText(msg.text)) continue
                        val entry = ClipboardEntry(
                            id = msg.id,
                            text = msg.text.take(4000),
                            timestampMs = System.currentTimeMillis(),
                            sensitive = false,
                            sourceDevice = msg.sender,
                            syncedFromPeer = true,
                        )
                        insertEntry(entry, showSuggestion = true)
                        _lastSyncStatus.value = "Synced from ${msg.sender}"
                        // Mirror to Android system clipboard with capture suppressed so OnPrimaryClipChangedListener
                        // does NOT overwrite sourceDevice/syncedFromPeer or echo the clip back to LAN peers.
                        appContext?.let { ctx ->
                            runCatching {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                if (cm != null) {
                                    runWithSuppressedCapture(holdMs = 500L) {
                                        cm.setPrimaryClip(ClipData.newPlainText("OpenNudge Sync", entry.text))
                                    }
                                    val newTs = if (Build.VERSION.SDK_INT >= 26) {
                                        runCatching { cm.primaryClip?.description?.timestamp ?: 0L }.getOrDefault(0L)
                                    } else {
                                        0L
                                    }
                                    val newSig = "$newTs|${entry.text.hashCode()}"
                                    lastSeenClipSignature = newSig
                                    ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                                        .edit().putString(KEY_LAST_CLIP_SIG, newSig).apply()
                                }
                            }
                        }
                    }
                }
            }.onFailure {
                // Socket closed or port unavailable; allow clean restart later
            }
            activeSyncSocket = null
            listenerStarted = false
        }
    }
}
