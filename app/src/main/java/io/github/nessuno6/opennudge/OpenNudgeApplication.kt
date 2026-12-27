package io.github.nessuno6.opennudge

import android.content.Context
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.App
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.common.Constants.Separators
import helium314.keyboard.latin.common.Constants.Subtype.ExtraValue
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsSubtype.Companion.toSettingsSubtype
import helium314.keyboard.latin.settings.createPrefKeyForBooleanSettings
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.SubtypeUtilsAdditional
import helium314.keyboard.latin.utils.getSecondaryLocales
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.latin.utils.prefs
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.core.SharedClipboardManager
import io.github.nessuno6.opennudge.updater.GitHubUpdater
import java.util.Locale

/**
 * Application entry point initializing HeliBoard's LatinIME engine (with Samsung One UI 9
 * keyboard theme defaults + simultaneous dual-language IT/EN text prediction),
 * OpenNudge's System Intelligence bridge, Shared Clipboard sync, and GitHub Releases auto-updater.
 */
class OpenNudgeApplication : App() {
    override fun onCreate() {
        super.onCreate()
        applySamsungKeyboardDefaultsOnce()
        applyDualLanguagePredictionDefaultsOnce()
        applyV295FixesOnce()
        NudgeRepository.init(this)
        SharedClipboardManager.init(this)
        GitHubUpdater.ensureNotificationChannel(this)
        GitHubUpdater.scheduleDailyUpdateCheck(this)
    }

    /**
     * One-time upgrade so existing installs automatically get the Samsung Keyboard One UI 9
     * visual style (rounded bordered keycaps, number row, Samsung light/dark colors)
     * while still letting the user customize anything later in Settings.
     */
    private fun applySamsungKeyboardDefaultsOnce() {
        val marker = getSharedPreferences("open_nudge_migrations", Context.MODE_PRIVATE)
        if (marker.getBoolean("samsung_oneui9_theme_v3", false)) return
        runCatching {
            val ed = prefs().edit()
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
            for (i in 0..3) {
                ed.putFloat(createPrefKeyForBooleanSettings(Settings.PREF_KEY_GAP_SCALE_PREFIX, i, 2), 1.0f)
                ed.putFloat(createPrefKeyForBooleanSettings(Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX, i, 2), 1.0f)
                ed.putFloat(createPrefKeyForBooleanSettings(Settings.PREF_BOTTOM_PADDING_SCALE_PREFIX, i, 2), if (i % 2 == 0) 1.0f else 0f)
            }
            for (i in 0..7) {
                ed.putFloat(createPrefKeyForBooleanSettings(Settings.PREF_SIDE_PADDING_SCALE_PREFIX, i, 3), if (i % 2 == 0) 0.185f else 0f)
            }
            ed.apply()
            marker.edit().putBoolean("samsung_oneui9_theme_v3", true).apply()
        }
    }

    /**
     * Enables live dual-language (Italiano + English simultaneously) predictive text out of the box,
     * matching Samsung Keyboard's "Multilanguage text prediction" so typing either Italian or English
     * predicts both languages in real time without manually switching languages.
     */
    private fun applyDualLanguagePredictionDefaultsOnce() {
        val marker = getSharedPreferences("open_nudge_migrations", Context.MODE_PRIVATE)
        if (marker.getBoolean("samsung_dual_lang_pred_v1", false)) return
        runCatching {
            prefs().edit()
                .putBoolean(Settings.PREF_SHOW_SUGGESTIONS, true)
                .putBoolean(Settings.PREF_ALWAYS_SHOW_SUGGESTIONS, true)
                .putBoolean(Settings.PREF_ALWAYS_SHOW_SUGGESTIONS_EXCEPT_WEB_TEXT, false)
                .putBoolean(Settings.PREF_AUTO_CORRECTION, true)
                .apply()
            setDualLanguagePredictionEnabled(this, true)
            marker.edit().putBoolean("samsung_dual_lang_pred_v1", true).apply()
        }
    }

    /**
     * One-time v2.9.5 healing migration:
     * - Repairs invalid negative/zero `PREF_AUTO_CORRECT_CONFIDENCE` values from v2.9.4 (which produced NaN in Math.pow).
     * - Disables HeliBoard's duplicate internal clipboard recorder since OpenNudge's SharedClipboardManager owns history.
     */
    private fun applyV295FixesOnce() {
        val marker = getSharedPreferences("open_nudge_migrations", Context.MODE_PRIVATE)
        if (marker.getBoolean("opennudge_v295_fixes", false)) return
        runCatching {
            val p = prefs()
            val ed = p.edit()
                .putBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, false)
                .putBoolean(Settings.PREF_SUGGEST_CLIPBOARD_CONTENT, false)
            if (p.contains(Settings.PREF_AUTO_CORRECT_CONFIDENCE)) {
                val oldConf = p.getFloat(Settings.PREF_AUTO_CORRECT_CONFIDENCE, 0.24f)
                when {
                    oldConf.isNaN() || oldConf < 0f -> ed.putFloat(Settings.PREF_AUTO_CORRECT_CONFIDENCE, 0.85f)
                    oldConf == 0f -> ed.putFloat(Settings.PREF_AUTO_CORRECT_CONFIDENCE, 0.55f)
                }
            }
            ed.apply()
            marker.edit().putBoolean("opennudge_v295_fixes", true).apply()
        }
    }

    companion object {
        fun isDualLanguagePredictionEnabled(context: Context): Boolean {
            return runCatching {
                val enabled = SubtypeSettings.getEnabledSubtypes(fallback = true)
                enabled.any { getSecondaryLocales(it.extraValue).isNotEmpty() }
            }.getOrDefault(false)
        }

        /**
         * Ensures all enabled subtypes cross-link each other via `ExtraValue.SECONDARY_LOCALES`
         * (with Italian + English always paired if only one is currently enabled), so HeliBoard's
         * DictionaryFacilitator loads both `main_it.dict` and `main_en.dict` simultaneously.
         */
        fun setDualLanguagePredictionEnabled(context: Context, enabled: Boolean) {
            runCatching {
                val p = context.prefs()
                SubtypeSettings.init(context)
                var subtypes = SubtypeSettings.getEnabledSubtypes(fallback = true)

                if (enabled) {
                    // Make sure both Italiano and English are enabled if user has at least one of them
                    val hasIt = subtypes.any { it.locale().language == "it" }
                    val hasEn = subtypes.any { it.locale().language == "en" }
                    if (!hasIt) {
                        val itSub = SubtypeSettings.getResourceSubtypesForLocale(Locale.ITALIAN).firstOrNull()
                            ?: SubtypeUtilsAdditional.createDefaultSubtype(Locale.ITALIAN)
                        SubtypeSettings.addEnabledSubtype(p, itSub)
                    }
                    if (!hasEn) {
                        val enSub = SubtypeSettings.getResourceSubtypesForLocale(Locale.UK).firstOrNull()
                            ?: SubtypeSettings.getResourceSubtypesForLocale(Locale.US).firstOrNull()
                            ?: SubtypeUtilsAdditional.createDefaultSubtype(Locale.UK)
                        SubtypeSettings.addEnabledSubtype(p, enSub)
                    }
                    SubtypeSettings.reloadEnabledSubtypes(context)
                    subtypes = SubtypeSettings.getEnabledSubtypes(fallback = true)
                }

                val distinctLocales = subtypes.map { it.locale() }.distinctBy { it.language }
                subtypes.toList().forEach { sub ->
                    val current = sub.toSettingsSubtype()
                    val updated = if (enabled) {
                        val others = distinctLocales
                            .filter { it.language != current.locale.language }
                            .map { it.toLanguageTag() }
                        if (others.isNotEmpty()) {
                            current.with(ExtraValue.SECONDARY_LOCALES, others.joinToString(Separators.KV))
                        } else {
                            current
                        }
                    } else {
                        current.without(ExtraValue.SECONDARY_LOCALES)
                    }
                    if (updated != current) {
                        SubtypeUtilsAdditional.changeAdditionalSubtype(current, updated, context)
                    }
                }
                if (RichInputMethodManager.isInitialized()) {
                    RichInputMethodManager.getInstance().refreshSubtypeCaches()
                }
                runCatching { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
            }
        }
    }
}
