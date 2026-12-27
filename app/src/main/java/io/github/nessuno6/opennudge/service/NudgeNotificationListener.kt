package io.github.nessuno6.opennudge.service

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import io.github.nessuno6.opennudge.core.ChatTurn
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.core.NudgeSettings
import io.github.nessuno6.opennudge.core.NudgeSource

/**
 * Reads incoming chat notifications (`MessagingStyle` primary + `CATEGORY_MESSAGE` / reply-action fallback):
 * - Captures the last 5–7 conversation turns with explicit sender vs. self (`isSelf`) roles.
 * - Feeds `NudgeRepository.ingestConversationTurns()` so Suggested Replies ONLY trigger when
 *   the latest message is incoming (and clear immediately if the user replied).
 * - Feeds `NudgeRepository.ingestContext()` for grounded Now Nudge cues on incoming messages only.
 */
class NudgeNotificationListener : NotificationListenerService() {

    override fun onCreate() {
        super.onCreate()
        NudgeRepository.init(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return
        if (pkg in NudgeSettings.HARD_BLOCKED_PACKAGES) return
        val settings = NudgeRepository.settings.value
        if (!settings.showNudgeStrip || !settings.notificationContextEnabled) return
        if (pkg !in settings.allowlistedPackages) return
        if (sbn.isOngoing) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        val extras: Bundle = notification.extras ?: return

        val title = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: ""

        // 1. Primary: MessagingStyle multi-turn chat thread (WhatsApp, Google/Samsung Messages, Signal, etc.)
        val messagingStyle = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        val turns: List<ChatTurn> = if (messagingStyle != null && messagingStyle.messages.isNotEmpty()) {
            val selfUser = messagingStyle.user
            val selfKey = selfUser.key?.takeIf { it.isNotBlank() }
            val selfName = selfUser.name?.toString()?.trim()?.takeIf { it.isNotBlank() }

            messagingStyle.messages.takeLast(MAX_CONVERSATION_TURNS).mapNotNull { msg ->
                val text = msg.text?.toString()?.trim().orEmpty()
                if (text.isEmpty()) return@mapNotNull null
                val person = msg.person
                val senderKey = person?.key?.takeIf { it.isNotBlank() }
                val senderName = person?.name?.toString()?.trim().orEmpty()
                val isSelf = isSelfSender(
                    hasPerson = person != null,
                    senderKey = senderKey,
                    senderName = senderName,
                    selfKey = selfKey,
                    selfName = selfName,
                )
                ChatTurn(
                    sender = if (isSelf) "Me" else senderName.ifBlank { title.ifBlank { "Other" } },
                    text = text,
                    isSelf = isSelf,
                    timestampMs = msg.timestamp.takeIf { it > 0L } ?: System.currentTimeMillis(),
                )
            }
        } else if (isReplyableMessageNotification(notification)) {
            // 2. Fallback for chat apps using InboxStyle / BigTextStyle (Telegram, Instagram, Messenger, Discord)
            extractFallbackTurns(extras, title)
        } else {
            return
        }

        if (turns.isEmpty()) return
        Log.d(TAG, "Captured ${turns.size} turn(s) from $pkg (latest isSelf=${turns.last().isSelf})")

        NudgeRepository.ingestConversationTurns(
            sourcePackage = pkg,
            conversationTitle = title,
            turns = turns,
            source = NudgeSource.NOTIFICATION,
        )

        // Only feed Now Nudge extractor when the latest turn is incoming
        if (!turns.last().isSelf) {
            val incomingContext = turns
                .filterNot { it.isSelf }
                .takeLast(2)
                .joinToString("\n") { "${it.sender}: ${it.text}" }
            if (incomingContext.isNotBlank()) {
                NudgeRepository.ingestContext(
                    text = incomingContext,
                    source = NudgeSource.NOTIFICATION,
                    sourcePackage = pkg,
                    conversationTitle = title,
                )
            }
        }
    }

    private fun isReplyableMessageNotification(notification: Notification): Boolean {
        if (notification.category == Notification.CATEGORY_MESSAGE) return true
        val actions = notification.actions ?: return false
        return actions.any { action -> !action.remoteInputs.isNullOrEmpty() }
    }

    private fun extractFallbackTurns(extras: Bundle, title: String): List<ChatTurn> {
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
            .orEmpty()
        if (lines.isNotEmpty()) {
            return lines.takeLast(MAX_CONVERSATION_TURNS).map { line ->
                val colonIdx = line.indexOf(':')
                if (colonIdx in 1..24) {
                    val sender = line.substring(0, colonIdx).trim()
                    val body = line.substring(colonIdx + 1).trim()
                    val isSelf = sender.equals("You", ignoreCase = true) ||
                        sender.equals("Me", ignoreCase = true) ||
                        sender.equals("Tu", ignoreCase = true)
                    ChatTurn(sender = if (isSelf) "Me" else sender, text = body.ifEmpty { line }, isSelf = isSelf)
                } else {
                    ChatTurn(sender = title.ifBlank { "Other" }, text = line, isSelf = false)
                }
            }
        }
        val body = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (body.isEmpty()) return emptyList()
        return listOf(ChatTurn(sender = title.ifBlank { "Other" }, text = body, isSelf = false))
    }

    companion object {
        private const val TAG = "OpenNudgeReplies"
        private const val MAX_CONVERSATION_TURNS = 7

        /**
         * Determines whether a `MessagingStyle.Message` was sent by the device owner (`Me`).
         * Per Android `MessagingStyle` contract, a `null` person indicates the current user.
         */
        internal fun isSelfSender(
            hasPerson: Boolean,
            senderKey: String?,
            senderName: String,
            selfKey: String?,
            selfName: String?,
        ): Boolean {
            if (!hasPerson) return true
            if (!selfKey.isNullOrBlank() && senderKey == selfKey) return true
            if (!selfName.isNullOrBlank() && senderName.equals(selfName, ignoreCase = true)) return true
            return false
        }
    }
}
