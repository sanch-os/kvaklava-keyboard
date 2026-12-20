// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.latin.utils

import android.app.AlertDialog
import android.os.IBinder
import android.view.WindowManager
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.utils.SubtypeLocaleUtils.displayName

/**
 * AI-Klava: the language picker lists only this keyboard's own languages, never other keyboard apps
 * (those stay reachable through the system's keyboard switcher), and ends with "add a language".
 */
fun createInputMethodPickerDialog(latinIme: LatinIME, richImm: RichInputMethodManager, windowToken: IBinder): AlertDialog {
    val current = richImm.currentSubtype.rawSubtype
    val subtypes = SubtypeSettings.getEnabledSubtypes(true).filterNot { it.isAuxiliary }.sortedBy { it.displayName() }
    val items = subtypes.map { it.displayName() } + latinIme.getString(R.string.kva_add_language)

    val dialog = AlertDialog.Builder(getPlatformDialogThemeContext(latinIme))
        .setTitle(R.string.kva_choose_language)
        .setSingleChoiceItems(items.toTypedArray(), subtypes.indexOf(current)) { di, i ->
            di.dismiss()
            if (i < subtypes.size) latinIme.switchToSubtype(subtypes[i])
            else createAddLanguageDialog(latinIme, windowToken).show()
        }
        .create()
    return dialog.attachedTo(windowToken)
}

/** Every language the keyboard has a layout for and that is not switched on yet; a tap adds it and switches to it. */
private fun createAddLanguageDialog(latinIme: LatinIME, windowToken: IBinder): AlertDialog {
    val enabled = SubtypeSettings.getEnabledSubtypes(true)
    val available = SubtypeSettings.getAllAvailableSubtypes()
        .filterNot { it in enabled || it.isAuxiliary }
        .distinctBy { it.displayName() }
        .sortedBy { it.displayName() }
    val dialog = AlertDialog.Builder(getPlatformDialogThemeContext(latinIme))
        .setTitle(R.string.kva_add_language)
        .setItems(available.map { it.displayName() }.toTypedArray()) { di, i ->
            di.dismiss()
            val prefs = latinIme.prefs()
            // with nothing chosen yet the keyboard follows the system languages; keep those when the first one is added
            if (SubtypeSettings.getEnabledSubtypes(false).isEmpty()) enabled.forEach { SubtypeSettings.addEnabledSubtype(prefs, it) }
            SubtypeSettings.addEnabledSubtype(prefs, available[i])
            latinIme.switchToSubtype(available[i])
        }
        .setNegativeButton(android.R.string.cancel, null)
        .create()
    return dialog.attachedTo(windowToken)
}

/** A dialog shown from the keyboard has no activity; it hangs on the keyboard's window instead. */
private fun AlertDialog.attachedTo(windowToken: IBinder): AlertDialog {
    val layoutParams = window?.attributes
    layoutParams?.token = windowToken
    layoutParams?.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
    window?.attributes = layoutParams
    window?.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
    return this
}
