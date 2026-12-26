package io.github.nessuno6.opennudge.service

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.core.NudgeSettings
import io.github.nessuno6.opennudge.core.NudgeSource

/**
 * Reads incoming notifications (including MessagingStyle threads) and feeds
 * the zero-tool NudgeExtractor so the keyboard strip can surface immediate nudges.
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
        if (!settings.notificationContextEnabled) return
        if (sbn.isOngoing) return

        val notification = sbn.notification ?: return
        val extras: Bundle = notification.extras ?: return

        val title = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: ""

        // Prefer MessagingStyle messages when present (WhatsApp, Telegram, Signal, Shell messaging)
        val messagingStyle = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        val combinedText = if (messagingStyle != null && messagingStyle.messages.isNotEmpty()) {
            messagingStyle.messages.takeLast(4).joinToString("\n") { msg ->
                val sender = msg.person?.name?.toString()
                if (!sender.isNullOrBlank()) "$sender: ${msg.text}" else msg.text.toString()
            }
        } else {
            val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            listOfNotNull(title.takeIf { it.isNotBlank() }, bigText ?: text).joinToString(" — ")
        }

        if (combinedText.isBlank()) return
        NudgeRepository.ingestContext(
            text = combinedText,
            source = NudgeSource.NOTIFICATION,
            sourcePackage = pkg,
            conversationTitle = title,
        )
    }
}
