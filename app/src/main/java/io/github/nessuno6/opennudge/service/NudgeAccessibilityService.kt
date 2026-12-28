package io.github.nessuno6.opennudge.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import io.github.nessuno6.opennudge.core.ChatTurn
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.core.NudgeSettings
import io.github.nessuno6.opennudge.core.NudgeSource

/**
 * Allowlisted screen-context reader for Now Nudge & Samsung-style Suggested Replies.
 * - Strictly ignores all packages outside the user's allowlist (and ignores OpenNudge itself).
 * - Hard-blocks banking/password managers and skips password & editable input fields.
 * - Uses trailing debounce (280 ms) so opening a chat always scans the final settled message frame.
 * - Measures each bubble's `getBoundsInScreen()` relative to its enclosing scrollable chat container
 *   (RecyclerView / ListView), accurately distinguishing left-aligned incoming vs. right-aligned
 *   outgoing bubbles on phones, foldables, split-screen, AND 2-pane tablet layouts.
 */
class NudgeAccessibilityService : AccessibilityService() {

    enum class BubbleRole { INCOMING, OUTGOING, CENTER_IGNORE }

    private data class MeasuredBubble(
        val text: String,
        val role: BubbleRole,
        val topPx: Int,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingScanRunnable: Runnable? = null
    private var pendingPackage: String? = null
    private var lastHash = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        NudgeRepository.init(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg in NudgeSettings.HARD_BLOCKED_PACKAGES) return

        val settings = NudgeRepository.settings.value
        if (!settings.showNudgeStrip || !settings.screenContextEnabled) return
        if (pkg !in settings.allowlistedPackages) return

        // Trailing debounce: coalesce rapid layout bursts and always scan the final settled frame
        pendingPackage = pkg
        pendingScanRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable { scanActiveWindow(pkg) }
        pendingScanRunnable = runnable
        mainHandler.postDelayed(runnable, DEBOUNCE_MS)
    }

    private fun scanActiveWindow(expectedPkg: String) {
        if (pendingPackage != expectedPkg) return
        val root = rootInActiveWindow ?: return
        val rootPkg = root.packageName?.toString() ?: expectedPkg
        if (rootPkg != expectedPkg) return

        val rootBounds = Rect()
        root.getBoundsInScreen(rootBounds)
        val dm = resources.displayMetrics
        val windowLeft = if (rootBounds.width() > 0) rootBounds.left else 0
        val windowRight = if (rootBounds.width() > 0) rootBounds.right else dm.widthPixels.coerceAtLeast(1)
        val windowTop = if (rootBounds.height() > 0) rootBounds.top else 0
        val windowBottom = if (rootBounds.height() > 0) rootBounds.bottom else dm.heightPixels.coerceAtLeast(1)

        val bubbles = ArrayList<MeasuredBubble>(24)
        collectMeasuredBubbles(
            node = root,
            out = bubbles,
            containerLeft = windowLeft,
            containerRight = windowRight,
            viewportTop = windowTop + ((windowBottom - windowTop) * 0.08f).toInt(),
            viewportBottom = windowBottom - ((windowBottom - windowTop) * 0.06f).toInt(),
            depth = 0,
        )

        if (bubbles.isEmpty()) {
            NudgeRepository.clearScreenContextIfDifferentPackage(expectedPkg)
            return
        }

        // Order top-to-bottom (oldest -> newest) and deduplicate consecutive identical nodes
        val ordered = bubbles
            .sortedBy { it.topPx }
            .fold(ArrayList<MeasuredBubble>(bubbles.size)) { acc, item ->
                val prev = acc.lastOrNull()
                if (prev == null || prev.text != item.text || prev.role != item.role) {
                    acc.add(item)
                }
                acc
            }
        val recent = ordered.takeLast(MAX_CONVERSATION_TURNS)
        val signature = "$expectedPkg|" + recent.joinToString("|") { "${it.role.ordinal}:${it.text}" }
        val h = signature.hashCode()
        if (h == lastHash) return
        lastHash = h

        val turns = recent.map { b ->
            ChatTurn(
                sender = if (b.role == BubbleRole.OUTGOING) "Me" else "Other",
                text = b.text,
                isSelf = b.role == BubbleRole.OUTGOING,
            )
        }
        Log.d(TAG, "A11y scanned ${turns.size} bubble(s) in $expectedPkg (latest isSelf=${turns.last().isSelf})")

        NudgeRepository.ingestConversationTurns(
            sourcePackage = expectedPkg,
            conversationTitle = null,
            turns = turns,
            source = NudgeSource.SCREEN_CONTEXT,
        )

        // Only feed Now Nudge when the latest visible message is incoming (not user's own reply)
        if (!turns.last().isSelf) {
            val snippet = turns
                .filterNot { it.isSelf }
                .takeLast(2)
                .joinToString(" ") { it.text }
            if (snippet.isNotBlank()) {
                NudgeRepository.ingestContext(
                    text = snippet,
                    source = NudgeSource.SCREEN_CONTEXT,
                    sourcePackage = expectedPkg,
                )
            }
        }
    }

    override fun onInterrupt() {
        pendingScanRunnable?.let { mainHandler.removeCallbacks(it) }
    }

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        pendingScanRunnable?.let { mainHandler.removeCallbacks(it) }
        super.onDestroy()
    }

    /**
     * Synchronously reads the visible chat bubbles from the active window when the user
     * explicitly taps the Galaxy AI sparkle button on the keyboard.
     */
    fun captureVisibleTurnsNow(expectedPkg: String): List<ChatTurn> {
        val root = rootInActiveWindow ?: return emptyList()
        val rootPkg = root.packageName?.toString().orEmpty()
        if (expectedPkg.isNotBlank() && rootPkg.isNotBlank() && rootPkg != expectedPkg) {
            return emptyList()
        }
        val effectivePkg = expectedPkg.ifBlank { rootPkg }
        if (effectivePkg in NudgeSettings.HARD_BLOCKED_PACKAGES) return emptyList()

        val rootBounds = Rect()
        root.getBoundsInScreen(rootBounds)
        val dm = resources.displayMetrics
        val windowLeft = if (rootBounds.width() > 0) rootBounds.left else 0
        val windowRight = if (rootBounds.width() > 0) rootBounds.right else dm.widthPixels.coerceAtLeast(1)
        val windowTop = if (rootBounds.height() > 0) rootBounds.top else 0
        val windowBottom = if (rootBounds.height() > 0) rootBounds.bottom else dm.heightPixels.coerceAtLeast(1)

        val bubbles = ArrayList<MeasuredBubble>(24)
        collectMeasuredBubbles(
            node = root,
            out = bubbles,
            containerLeft = windowLeft,
            containerRight = windowRight,
            viewportTop = windowTop + ((windowBottom - windowTop) * 0.08f).toInt(),
            viewportBottom = windowBottom - ((windowBottom - windowTop) * 0.06f).toInt(),
            depth = 0,
        )
        if (bubbles.isEmpty()) return emptyList()

        val ordered = bubbles
            .sortedBy { it.topPx }
            .fold(ArrayList<MeasuredBubble>(bubbles.size)) { acc, item ->
                val prev = acc.lastOrNull()
                if (prev == null || prev.text != item.text || prev.role != item.role) {
                    acc.add(item)
                }
                acc
            }
        return ordered.takeLast(MAX_CONVERSATION_TURNS).map { b ->
            ChatTurn(
                sender = if (b.role == BubbleRole.OUTGOING) "Me" else "Other",
                text = b.text,
                isSelf = b.role == BubbleRole.OUTGOING,
            )
        }
    }

    private fun collectMeasuredBubbles(
        node: AccessibilityNodeInfo?,
        out: MutableList<MeasuredBubble>,
        containerLeft: Int,
        containerRight: Int,
        viewportTop: Int,
        viewportBottom: Int,
        depth: Int,
    ) {
        if (node == null || depth > 16 || out.size >= 28) return
        if (node.isPassword) return
        if (!node.isVisibleToUser) return
        // Never read the user's own compose EditText as a chat bubble
        if (node.isEditable) return

        var nextLeft = containerLeft
        var nextRight = containerRight
        val cls = node.className?.toString().orEmpty()
        if (node.isScrollable || cls.contains("RecyclerView") || cls.contains("ListView")) {
            val listRect = Rect()
            node.getBoundsInScreen(listRect)
            if (listRect.width() >= 240 && listRect.height() >= 200) {
                nextLeft = listRect.left
                nextRight = listRect.right
            }
        }

        val t = node.text?.toString()?.trim()
        if (!t.isNullOrBlank() && t.length in 2..260 && !isUiChromeOrTimestamp(t)) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val inChatViewport = rect.width() > 0 &&
                rect.height() > 0 &&
                rect.top >= viewportTop &&
                rect.bottom <= viewportBottom
            if (inChatViewport) {
                val role = classifyBubbleAlignmentInContainer(rect.left, rect.right, nextLeft, nextRight)
                if (role != BubbleRole.CENTER_IGNORE) {
                    out += MeasuredBubble(text = t, role = role, topPx = rect.top)
                }
            }
        }
        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i)
            collectMeasuredBubbles(child, out, nextLeft, nextRight, viewportTop, viewportBottom, depth + 1)
        }
    }

    private fun isUiChromeOrTimestamp(s: String): Boolean {
        if (TIMESTAMP_ONLY.matches(s)) return true
        val lower = s.lowercase()
        return lower in UI_CHROME_STRINGS
    }

    companion object {
        @Volatile
        internal var activeInstance: NudgeAccessibilityService? = null

        fun captureLatestTurns(expectedPkg: String): List<ChatTurn> =
            runCatching { activeInstance?.captureVisibleTurnsNow(expectedPkg) }.getOrNull().orEmpty()

        private const val TAG = "OpenNudgeReplies"
        private const val DEBOUNCE_MS = 280L
        private const val MAX_CONVERSATION_TURNS = 7
        private val TIMESTAMP_ONLY = Regex("""^\d{1,2}:\d{2}(\s?[ap]m)?$""", RegexOption.IGNORE_CASE)
        private val UI_CHROME_STRINGS = setOf(
            "opened", "delivered", "read", "seen", "sent", "today", "yesterday",
            "oggi", "ieri", "message", "messaggio", "type a message", "scrivi un messaggio",
            "online", "typing...", "sta scrivendo...", "search", "cerca",
        )

        /** Convenience wrapper for full-width single-pane phone layouts. */
        internal fun classifyBubbleAlignment(left: Int, right: Int, screenWidth: Int): BubbleRole =
            classifyBubbleAlignmentInContainer(left, right, 0, screenWidth)

        /**
         * Classifies a chat bubble's horizontal bounds relative to its enclosing chat list container
         * `[containerLeft, containerRight]` (supports phones, split-screen, and 2-pane tablets):
         * - Left-aligned bubble -> [BubbleRole.INCOMING]
         * - Right-aligned bubble -> [BubbleRole.OUTGOING]
         * - Centered / full-width banner (date dividers, encryption notices) -> [BubbleRole.CENTER_IGNORE]
         */
        internal fun classifyBubbleAlignmentInContainer(
            left: Int,
            right: Int,
            containerLeft: Int,
            containerRight: Int,
        ): BubbleRole {
            val containerWidth = containerRight - containerLeft
            if (containerWidth <= 0 || right <= left) return BubbleRole.CENTER_IGNORE
            val relLeft = (left - containerLeft).coerceAtLeast(0)
            val relRight = (right - containerLeft).coerceAtMost(containerWidth)
            val width = relRight - relLeft
            if (width <= 0) return BubbleRole.CENTER_IGNORE
            // Full-width banners / system notices span >88% of the container width
            if (width > containerWidth * 0.88f) return BubbleRole.CENTER_IGNORE

            val leftMargin = relLeft.toFloat()
            val rightMargin = (containerWidth - relRight).toFloat()
            val centerX = (relLeft + relRight) / 2f

            // Clear asymmetry check first (handles long incoming/outgoing bubbles reliably)
            if (rightMargin > leftMargin * 1.45f && leftMargin < containerWidth * 0.25f) {
                return BubbleRole.INCOMING
            }
            if (leftMargin > rightMargin * 1.45f && rightMargin < containerWidth * 0.25f) {
                return BubbleRole.OUTGOING
            }

            // Fallback on center position for compact bubbles
            return when {
                centerX < containerWidth * 0.44f -> BubbleRole.INCOMING
                centerX > containerWidth * 0.56f -> BubbleRole.OUTGOING
                else -> BubbleRole.CENTER_IGNORE
            }
        }
    }
}
