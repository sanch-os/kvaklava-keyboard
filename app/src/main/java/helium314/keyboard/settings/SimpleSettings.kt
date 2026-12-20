// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.SharedPreferences
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.settings.screens.KVA_LICENSES
import helium314.keyboard.settings.screens.KVA_PRIVACY

/**
 * AI-Klava: most of HeliBoard's ~150 settings are hidden until "Advanced settings" is switched on in About.
 * Nothing is removed: hidden settings keep working with their saved or default values.
 */
object SimpleSettings {
    const val PREF_ADVANCED_SETTINGS = "kva_advanced_settings"

    fun isAdvanced(prefs: SharedPreferences): Boolean = prefs.getBoolean(PREF_ADVANCED_SETTINGS, false)

    /** What stays visible in the simple view. Screens not built from keys (AI, languages, dictionaries) are not listed. */
    private val simpleKeys = setOf(
        // look
        Settings.PREF_THEME_DAY_NIGHT, Settings.PREF_FONT_SCALE, Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX,
        SettingsWithoutKey.BACKGROUND_IMAGE,
        // typing
        Settings.PREF_SHOW_NUMBER_ROW, Settings.PREF_VIBRATE_ON, Settings.PREF_SOUND_ON,
        Settings.PREF_ENABLE_CLIPBOARD_HISTORY,
        Settings.PREF_AUTO_CORRECTION, Settings.PREF_AUTO_CAP, Settings.PREF_KEY_USE_DOUBLE_SPACE_PERIOD,
        Settings.PREF_SHOW_SUGGESTIONS, Settings.PREF_SUGGEST_EMOJIS, SettingsWithoutKey.EDIT_PERSONAL_DICTIONARY,
        Settings.PREF_GESTURE_INPUT,
        // about. What happens to the user's data and whose work is inside are for everyone, not only for the curious
        SettingsWithoutKey.APP, SettingsWithoutKey.VERSION, KVA_PRIVACY, SettingsWithoutKey.LICENSE, KVA_LICENSES,
        SettingsWithoutKey.GITHUB, SettingsWithoutKey.SAVE_LOG, SettingsWithoutKey.BACKUP_RESTORE, PREF_ADVANCED_SETTINGS,
    )

    fun isVisible(key: String, advanced: Boolean): Boolean = advanced || key in simpleKeys

    /**
     * [items] as the settings screens build them: a setting key, an Int for a category title, or null for a
     * setting that does not apply right now. Hidden settings are dropped, and so is a title left with nothing under it.
     */
    fun visibleItems(items: List<Any?>, advanced: Boolean): List<Any?> {
        if (advanced) return items
        val kept = items.filter { it !is String || it in simpleKeys }
        return kept.filterIndexed { index, item ->
            item !is Int || kept.drop(index + 1).takeWhile { it !is Int }.any { it is String }
        }
    }
}
