package io.github.nessuno6.opennudge

import android.app.Application
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.updater.GitHubUpdater

class OpenNudgeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        NudgeRepository.init(this)
        GitHubUpdater.ensureNotificationChannel(this)
        GitHubUpdater.scheduleDailyUpdateCheck(this)
    }
}
