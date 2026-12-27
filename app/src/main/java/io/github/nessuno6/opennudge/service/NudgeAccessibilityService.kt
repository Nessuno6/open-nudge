package io.github.nessuno6.opennudge.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.core.NudgeSettings
import io.github.nessuno6.opennudge.core.NudgeSource

/**
 * Allowlisted screen-context reader for Now Nudge (Option A).
 * - Strictly ignores all packages outside the user's allowlist.
 * - Hard-blocks banking/password managers and skips password fields.
 * - Debounced to avoid battery/CPU churn.
 */
class NudgeAccessibilityService : AccessibilityService() {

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
        val collected = ArrayList<String>(16)
        collectVisibleText(root, collected, depth = 0)
        if (collected.isEmpty()) {
            NudgeRepository.clearScreenContextIfDifferentPackage(pkg)
            return
        }

        // Only inspect the latest 2 real message bubbles (never dump 12 UI nodes / timestamps)
        val snippet = collected.takeLast(2).joinToString(" ")
        val h = (pkg + "|" + snippet).hashCode()
        if (h == lastHash) return
        lastHash = h

        NudgeRepository.ingestContext(
            text = snippet,
            source = NudgeSource.SCREEN_CONTEXT,
            sourcePackage = pkg,
        )
    }

    override fun onInterrupt() = Unit

    private fun collectVisibleText(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > 14 || out.size >= 16) return
        if (node.isPassword) return
        if (!node.isVisibleToUser) return
        // Never read the user's own input EditText as an incoming message
        if (node.isEditable) return

        val t = node.text?.toString()?.trim()
        if (!t.isNullOrBlank() && t.length in 6..260 && !isUiChromeOrTimestamp(t)) {
            out += t
        }
        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i)
            collectVisibleText(child, out, depth + 1)
        }
    }

    private fun isUiChromeOrTimestamp(s: String): Boolean {
        if (TIMESTAMP_ONLY.matches(s)) return true
        val lower = s.lowercase()
        return lower in UI_CHROME_STRINGS
    }

    companion object {
        private val TIMESTAMP_ONLY = Regex("""^\d{1,2}:\d{2}(\s?[ap]m)?$""", RegexOption.IGNORE_CASE)
        private val UI_CHROME_STRINGS = setOf(
            "opened", "delivered", "read", "seen", "sent", "today", "yesterday",
            "oggi", "ieri", "message", "messaggio", "type a message", "scrivi un messaggio",
            "online", "typing...", "sta scrivendo...", "search", "cerca",
        )
    }
}
