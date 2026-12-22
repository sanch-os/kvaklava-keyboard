// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import androidx.core.content.edit
import helium314.keyboard.latin.utils.prefs

/** The hints the strip shows by the frog in the first days, one at a time, in this order. */
enum class KeyHint { TAP, FROGS, SIDE, CROAKS }

/** A hint stops after this many showings, or as soon as the person does what it is about. */
const val HINT_TIMES = 3

/** The hint to show now: the first one shown fewer than [HINT_TIMES] times that [fits] the strip as it is. */
fun nextHint(times: Map<KeyHint, Int>, fits: (KeyHint) -> Boolean): KeyHint? =
    KeyHint.entries.firstOrNull { (times[it] ?: 0) < HINT_TIMES && fits(it) }

/** How many times each hint was shown; a learned one counts as shown enough. */
object KeyHints {
    private fun key(hint: KeyHint) = "kva_hint_" + hint.name.lowercase()

    fun times(context: Context): Map<KeyHint, Int> = KeyHint.entries.associateWith { context.prefs().getInt(key(it), 0) }

    fun shown(context: Context, hint: KeyHint) {
        val prefs = context.prefs()
        prefs.edit { putInt(key(hint), prefs.getInt(key(hint), 0) + 1) }
    }

    /** The person did what [hint] is about, or tapped it: it is not shown again. */
    fun learned(context: Context, hint: KeyHint) {
        val prefs = context.prefs()
        if (prefs.getInt(key(hint), 0) < HINT_TIMES) prefs.edit { putInt(key(hint), HINT_TIMES) }
    }
}
