package io.github.nessuno6.opennudge

import helium314.keyboard.latin.App
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.updater.GitHubUpdater

/**
 * Application entry point initializing both HeliBoard's LatinIME engine
 * and OpenNudge's on-device neural Nudge repository & GitHub auto-updater.
 */
class OpenNudgeApplication : App() {
    override fun onCreate() {
        super.onCreate()
        NudgeRepository.init(this)
        GitHubUpdater.ensureNotificationChannel(this)
        GitHubUpdater.scheduleDailyUpdateCheck(this)
    }
}
