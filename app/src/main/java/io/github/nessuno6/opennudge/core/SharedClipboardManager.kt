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
import java.io.File
import java.io.FileOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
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
 * - Captures copied text and image URIs (with thumbnails) for instant 1-tap Paste suggestions.
 * - Automatically detects sensitive clips (`EXTRA_IS_SENSITIVE`, OTP codes, cards) and keeps
 *   them strictly local (never persisted, never synced across devices, auto-expired in 60s).
 * - Shares non-sensitive clips across paired OpenNudge devices on the local Wi-Fi network
 *   using AES-256-GCM encrypted UDP peer sync (zero cloud servers).
 */
object SharedClipboardManager {

    private const val PREFS = "open_nudge_clipboard_prefs"
    private const val KEY_HISTORY = "clipboard_history_json"
    private const val KEY_SYNC_ENABLED = "clipboard_sync_enabled"
    private const val KEY_SYNC_ROOM = "clipboard_sync_room"
    private const val KEY_LAST_CLIP_SIG = "last_seen_clip_sig"
    private const val MAX_ITEMS = 40
    // Exact Samsung Honeyboard SmartCandidate TTL (0x1D4C0 = 120,000 ms in Llq/c;.b() / Lsq/a;)
    private const val SUGGESTION_TTL_MS = 120_000L
    private const val SENSITIVE_TTL_MS = 60_000L
    private const val SYNC_PORT = 49261

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val otpRegex = Regex("""^\s*\d{4,8}\s*$""")
    private val cardRegex = Regex("""\b\d{4}[\s-]?\d{4}[\s-]?\d{4}[\s-]?\d{4}\b""")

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

        // Attach live Android ClipboardManager listener (matches Samsung Lhq/c; event-driven model)
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.addPrimaryClipChangedListener {
            captureCurrentPrimaryClip(ctx, cm, broadcastToPeers = true, fromListener = true)
        }
        if (cm != null) {
            // Cold-start sync: record current primaryClip into history ONLY if unseen, never re-pop old clip as Paste pill
            captureCurrentPrimaryClip(ctx, cm, broadcastToPeers = false, fromListener = false)
        }

        startPeerSyncListener()
    }

    fun refreshFromSystem(context: Context) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        captureCurrentPrimaryClip(context.applicationContext, cm, broadcastToPeers = false, fromListener = false)
        pruneExpired()
    }

    fun thumbnailFor(entryId: String): Bitmap? = synchronized(thumbnails) { thumbnails[entryId] }

    fun isFromRemoteDevice(entry: ClipboardEntry): Boolean {
        if (entry.syncedFromPeer) return true
        val src = entry.sourceDevice.trim()
        return src.isNotEmpty() && src != "This device" && src != Build.MODEL
    }

    suspend fun loadThumbnail(context: Context, entry: ClipboardEntry): Bitmap? {
        synchronized(thumbnails) { thumbnails[entry.id] }?.let { return it }
        val uriStr = entry.imageUri ?: return null
        return withContext(Dispatchers.IO) {
            val cacheFile = File(File(context.cacheDir, "clip_thumbs"), "${entry.id}.jpg")
            if (cacheFile.exists()) {
                runCatching { BitmapFactory.decodeFile(cacheFile.absolutePath) }.getOrNull()?.let { bmp ->
                    cacheThumbInMemory(entry.id, bmp)
                    return@withContext bmp
                }
            }
            val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return@withContext null
            val bmp = decodeThumbnailFromUri(context, uri) ?: return@withContext null
            cacheThumbInMemory(entry.id, bmp)
            persistThumbToDisk(context, entry.id, bmp)
            bmp
        }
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
            val dir = File(context.cacheDir, "clip_thumbs").apply { mkdirs() }
            FileOutputStream(File(dir, "$entryId.jpg")).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
        }
    }

    fun setSyncEnabled(context: Context, enabled: Boolean) {
        _syncEnabled.value = enabled
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SYNC_ENABLED, enabled).apply()
        if (enabled) startPeerSyncListener()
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

    /** Samsung Clipboard Pin-mode batch apply: toggles pin on selected items (if all selected are already pinned, unpins them; otherwise pins all selected). */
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
        _history.value = _history.value.filterNot { it.id in ids }
        if (_suggestion.value?.id in ids) _suggestion.value = null
        synchronized(thumbnails) { ids.forEach { thumbnails.remove(it) } }
        appContext?.let { ctx ->
            val dir = File(ctx.cacheDir, "clip_thumbs")
            ids.forEach { id -> runCatching { File(dir, "$id.jpg").delete() } }
        }
        persistHistory()
    }

    fun deleteEntry(id: String) {
        deleteEntries(setOf(id))
    }

    fun clearUnpinned() {
        _history.value = _history.value.filter { it.pinned }
        if (_suggestion.value?.pinned != true) _suggestion.value = null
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
        // Match Samsung Honeyboard (Lhq/c; + Llq/c;): NEVER re-trigger a Paste pill for an already-seen clip!
        if (sig == lastSeenClipSignature) return
        lastSeenClipSignature = sig
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LAST_CLIP_SIG, sig).apply()

        val now = System.currentTimeMillis()
        val effectiveTs = if (clipTimestamp > 0L && clipTimestamp <= now) clipTimestamp else now
        val isFreshEnough = fromListener || (clipTimestamp > 0L && now - clipTimestamp <= SUGGESTION_TTL_MS)

        if (uri != null && (desc?.hasMimeType("image/*") == true || uri.toString().contains("image", true))) {
            val mime = (0 until (desc?.mimeTypeCount ?: 0))
                .mapNotNull { desc?.getMimeType(it) }
                .firstOrNull { it.startsWith("image/") } ?: "image/png"
            val entry = ClipboardEntry(
                id = UUID.randomUUID().toString(),
                text = "Image",
                imageUri = uri.toString(),
                mimeType = mime,
                timestampMs = effectiveTs,
                sensitive = isSensitiveFlag,
                sourceDevice = Build.MODEL,
            )
            scope.launch {
                val bmp = decodeThumbnailFromUri(context, uri)
                if (bmp != null) {
                    cacheThumbInMemory(entry.id, bmp)
                    persistThumbToDisk(context, entry.id, bmp)
                }
            }
            insertEntry(entry, showSuggestion = isFreshEnough)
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

    private fun insertEntry(entry: ClipboardEntry, showSuggestion: Boolean) {
        val current = _history.value
        val deduped = current.filterNot {
            (entry.imageUri != null && it.imageUri == entry.imageUri) ||
                (entry.imageUri == null && it.imageUri == null && it.text == entry.text)
        }
        val next = (listOf(entry) + deduped)
            .sortedWith(compareByDescending<ClipboardEntry> { it.pinned }.thenByDescending { it.timestampMs })
            .take(MAX_ITEMS)
        _history.value = next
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
                }
            } else {
                _suggestion.value = null
            }
        }
        persistHistory()
    }

    private fun pruneExpired() {
        val now = System.currentTimeMillis()
        _history.value = _history.value.filterNot { it.sensitive && now - it.timestampMs > SENSITIVE_TTL_MS }
        val sug = _suggestion.value
        if (sug != null) {
            val ttl = if (sug.sensitive) SENSITIVE_TTL_MS else SUGGESTION_TTL_MS
            if (now - sug.timestampMs > ttl) _suggestion.value = null
        }
    }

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
        return otpRegex.matches(text) || cardRegex.containsMatchIn(text)
    }

    // -------------------------------------------------------------------------
    // AES-256-GCM Encrypted LAN Peer Clipboard Sync (Zero Cloud)
    // -------------------------------------------------------------------------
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
        if (entry.text.isBlank() || entry.text.length > 3200) return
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

    private fun startPeerSyncListener() {
        if (listenerStarted) return
        listenerStarted = true
        scope.launch {
            runCatching {
                DatagramSocket(SYNC_PORT).use { sock ->
                    sock.broadcast = true
                    val buf = ByteArray(8192)
                    while (true) {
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
                        // Also mirror to Android system clipboard when safe so pasting in other apps works too
                        appContext?.let { ctx ->
                            runCatching {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("OpenNudge Sync", entry.text))
                            }
                        }
                    }
                }
            }.onFailure {
                listenerStarted = false
            }
        }
    }
}
