package io.github.nessuno6.opennudge.service

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import io.github.nessuno6.opennudge.core.ChatTurn
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.core.NudgeSettings
import io.github.nessuno6.opennudge.core.NudgeSource

/**
 * Reads incoming `MessagingStyle` chat notifications:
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
        val extras: Bundle = notification.extras ?: return

        val title = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: ""

        // Only ingest real MessagingStyle chat threads (never generic system/promo banners)
        val messagingStyle = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
            ?: return
        val rawMessages = messagingStyle.messages
        if (rawMessages.isEmpty()) return

        val selfUser = messagingStyle.user
        val selfKey = selfUser.key?.takeIf { it.isNotBlank() }
        val selfName = selfUser.name?.toString()?.trim()?.takeIf { it.isNotBlank() }

        val turns = rawMessages.takeLast(MAX_CONVERSATION_TURNS).mapNotNull { msg ->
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
        if (turns.isEmpty()) return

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

    companion object {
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
