// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs

/**
 * The app's icon on the home screen follows the frog's look. There are two launcher entries with the same
 * settings behind them: the old one with the pixel frog, and an alias with the line frog that opens
 * SettingsActivity2. Android closes a screen whose entry is turned off, so a pick is kept and used when the
 * settings are left. Only a pick moves the icon: an update leaves the icon the person has where it is.
 */
object FrogIcon {
    const val PIXEL_ENTRY = "helium314.keyboard.settings.SettingsActivity"
    const val LINES_ENTRY = "helium314.keyboard.settings.LauncherLines"

    private const val PREFS = "kvaklava_frog_icon"
    private const val KEY_CHOSEN = "chosen"

    /** Remembers the look picked in the settings; [applyChosen] moves the icon once they are left. */
    fun choose(context: Context, skin: FrogSkin) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_CHOSEN, skin.name).apply()
    }

    /** Moves the icon to the look picked since the last time, if any. Called when the settings screen stops. */
    fun applyChosen(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val chosen = prefs.getString(KEY_CHOSEN, null) ?: return
        prefs.edit().remove(KEY_CHOSEN).apply()
        apply(context, FrogSkin.byName(chosen))
    }

    /** The entry [skin] turns on and the one it turns off. */
    fun entries(skin: FrogSkin): Pair<String, String> =
        if (skin == FrogSkin.LINES) LINES_ENTRY to PIXEL_ENTRY else PIXEL_ENTRY to LINES_ENTRY

    fun apply(context: Context, skin: FrogSkin) {
        // up to Android 9 the base can hide its icon: a hidden icon stays hidden
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !Settings.readShowSetupWizardIcon(context.prefs(), context)) return
        val (on, off) = entries(skin)
        val pm = context.packageManager
        try {
            pm.setComponentEnabledSetting(ComponentName(context.packageName, on), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            pm.setComponentEnabledSetting(ComponentName(context.packageName, off), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        } catch (e: Exception) {
            // an icon is not worth a crash: the old one stays
        }
    }
}
