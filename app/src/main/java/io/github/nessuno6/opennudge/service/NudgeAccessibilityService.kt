package io.github.nessuno6.opennudge.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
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
 * - Inspects `getBoundsInScreen()` horizontal alignment to distinguish left-aligned incoming
 *   bubbles from right-aligned outgoing bubbles so Suggested Replies clear immediately once the
 *   user sends a message.
 */
class NudgeAccessibilityService : AccessibilityService() {

    enum class BubbleRole { INCOMING, OUTGOING, CENTER_IGNORE }

    private data class MeasuredBubble(
        val text: String,
        val role: BubbleRole,
        val topPx: Int,
    )

    private var lastScanMs = 0L
    private var lastHash = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        NudgeRepository.init(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg in NudgeSettings.HARD_BLOCKED_PACKAGES) return

        val settings = NudgeRepository.settings.value
        if (!settings.showNudgeStrip || !settings.screenContextEnabled) return
        if (pkg !in settings.allowlistedPackages) return

        val now = System.currentTimeMillis()
        if (now - lastScanMs < 450L) return
        lastScanMs = now

        val root = rootInActiveWindow ?: return
        val dm = resources.displayMetrics
        val screenWidth = dm.widthPixels.coerceAtLeast(1)
        val screenHeight = dm.heightPixels.coerceAtLeast(1)
        val bubbles = ArrayList<MeasuredBubble>(20)
        collectMeasuredBubbles(root, bubbles, screenWidth, screenHeight, depth = 0)

        if (bubbles.isEmpty()) {
            NudgeRepository.clearScreenContextIfDifferentPackage(pkg)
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
        val signature = "$pkg|" + recent.joinToString("|") { "${it.role.ordinal}:${it.text}" }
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

        NudgeRepository.ingestConversationTurns(
            sourcePackage = pkg,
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
                    sourcePackage = pkg,
                )
            }
        }
    }

    override fun onInterrupt() = Unit

    private fun collectMeasuredBubbles(
        node: AccessibilityNodeInfo?,
        out: MutableList<MeasuredBubble>,
        screenWidth: Int,
        screenHeight: Int,
        depth: Int,
    ) {
        if (node == null || depth > 14 || out.size >= 24) return
        if (node.isPassword) return
        if (!node.isVisibleToUser) return
        // Never read the user's own compose EditText as a chat bubble
        if (node.isEditable) return

        val t = node.text?.toString()?.trim()
        if (!t.isNullOrBlank() && t.length in 2..260 && !isUiChromeOrTimestamp(t)) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val inChatViewport = rect.width() > 0 &&
                rect.height() > 0 &&
                rect.top >= (screenHeight * 0.11f).toInt() &&
                rect.bottom <= (screenHeight * 0.90f).toInt()
            if (inChatViewport) {
                val role = classifyBubbleAlignment(rect.left, rect.right, screenWidth)
                if (role != BubbleRole.CENTER_IGNORE) {
                    out += MeasuredBubble(text = t, role = role, topPx = rect.top)
                }
            }
        }
        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i)
            collectMeasuredBubbles(child, out, screenWidth, screenHeight, depth + 1)
        }
    }

    private fun isUiChromeOrTimestamp(s: String): Boolean {
        if (TIMESTAMP_ONLY.matches(s)) return true
        val lower = s.lowercase()
        return lower in UI_CHROME_STRINGS
    }

    companion object {
        private const val MAX_CONVERSATION_TURNS = 7
        private val TIMESTAMP_ONLY = Regex("""^\d{1,2}:\d{2}(\s?[ap]m)?$""", RegexOption.IGNORE_CASE)
        private val UI_CHROME_STRINGS = setOf(
            "opened", "delivered", "read", "seen", "sent", "today", "yesterday",
            "oggi", "ieri", "message", "messaggio", "type a message", "scrivi un messaggio",
            "online", "typing...", "sta scrivendo...", "search", "cerca",
        )

        /**
         * Classifies a chat bubble's horizontal bounds relative to [screenWidth]:
         * - Left-aligned bubble -> [BubbleRole.INCOMING]
         * - Right-aligned bubble -> [BubbleRole.OUTGOING]
         * - Centered / full-width banner (date dividers, encryption notices) -> [BubbleRole.CENTER_IGNORE]
         */
        internal fun classifyBubbleAlignment(left: Int, right: Int, screenWidth: Int): BubbleRole {
            if (screenWidth <= 0 || right <= left) return BubbleRole.CENTER_IGNORE
            val width = right - left
            // Full-width banners / system notices span >88% of the screen width
            if (width > screenWidth * 0.88f) return BubbleRole.CENTER_IGNORE

            val leftMargin = left.coerceAtLeast(0).toFloat()
            val rightMargin = (screenWidth - right).coerceAtLeast(0).toFloat()
            val centerX = (left + right) / 2f

            // Clear asymmetry check first (handles long incoming/outgoing bubbles reliably)
            if (rightMargin > leftMargin * 1.45f && leftMargin < screenWidth * 0.25f) {
                return BubbleRole.INCOMING
            }
            if (leftMargin > rightMargin * 1.45f && rightMargin < screenWidth * 0.25f) {
                return BubbleRole.OUTGOING
            }

            // Fallback on center position for compact bubbles
            return when {
                centerX < screenWidth * 0.44f -> BubbleRole.INCOMING
                centerX > screenWidth * 0.56f -> BubbleRole.OUTGOING
                else -> BubbleRole.CENTER_IGNORE
            }
        }
    }
}
