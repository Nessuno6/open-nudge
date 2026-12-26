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
        if (pkg in NudgeSettings.HARD_BLOCKED_PACKAGES) return

        val settings = NudgeRepository.settings.value
        if (!settings.screenContextEnabled) return
        if (pkg !in settings.allowlistedPackages) return

        val now = System.currentTimeMillis()
        if (now - lastScanMs < 450L) return
        lastScanMs = now

        val root = rootInActiveWindow ?: return
        val collected = ArrayList<String>(16)
        collectVisibleText(root, collected, depth = 0)
        if (collected.isEmpty()) return

        val snippet = collected.takeLast(12).joinToString("\n")
        val h = snippet.hashCode()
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
        if (node == null || depth > 14 || out.size >= 24) return
        if (node.isPassword) return
        if (!node.isVisibleToUser) return

        val t = node.text?.toString()?.trim()
        if (!t.isNullOrBlank() && t.length in 6..280) {
            out += t
        }
        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i)
            collectVisibleText(child, out, depth + 1)
        }
    }
}
