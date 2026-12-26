package io.github.nessuno6.opennudge

import android.content.Context
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.App
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.core.SharedClipboardManager
import io.github.nessuno6.opennudge.updater.GitHubUpdater

/**
 * Application entry point initializing HeliBoard's LatinIME engine (with Samsung One UI 9
 * keyboard theme defaults), OpenNudge's System Intelligence bridge, Shared Clipboard sync,
 * and GitHub Releases auto-updater.
 */
class OpenNudgeApplication : App() {
    override fun onCreate() {
        super.onCreate()
        applySamsungKeyboardDefaultsOnce()
        NudgeRepository.init(this)
        SharedClipboardManager.init(this)
        GitHubUpdater.ensureNotificationChannel(this)
        GitHubUpdater.scheduleDailyUpdateCheck(this)
    }

    /**
     * One-time upgrade so existing installs automatically get the Samsung Keyboard One UI 9
     * visual style (rounded bordered keycaps, number row, Samsung light/dark colors)
     * while still letting the user customize anything later in HeliBoard Settings.
     */
    private fun applySamsungKeyboardDefaultsOnce() {
        val marker = getSharedPreferences("open_nudge_migrations", Context.MODE_PRIVATE)
        if (marker.getBoolean("samsung_oneui9_theme_v2", false)) return
        runCatching {
            prefs().edit()
                .putString(Settings.PREF_THEME_STYLE, KeyboardTheme.STYLE_MATERIAL)
                .putString(Settings.PREF_THEME_COLORS, KeyboardTheme.THEME_ONEUI_LIGHT)
                .putString(Settings.PREF_THEME_COLORS_NIGHT, KeyboardTheme.THEME_ONEUI_DARK)
                .putBoolean(Settings.PREF_THEME_KEY_BORDERS, true)
                .putBoolean(Settings.PREF_THEME_DAY_NIGHT, true)
                .putBoolean(Settings.PREF_SHOW_NUMBER_ROW, true)
                .putBoolean(Settings.PREF_SHOW_HINTS, false)
                .putBoolean(Settings.PREF_SHOW_LANGUAGE_SWITCH_KEY, true)
                .putString(Settings.PREF_TOOLBAR_MODE, "HIDDEN")
                .putBoolean(Settings.PREF_VIBRATE_ON, true)
                .apply()
            marker.edit().putBoolean("samsung_oneui9_theme_v2", true).apply()
        }
    }
}
