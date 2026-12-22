// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava modules: «:адрес» becomes the text the personal dictionary keeps for «адрес»
package helium314.keyboard.widgets

import android.content.Context
import android.provider.UserDictionary
import java.util.Locale

/**
 * Shortcuts from the phone's personal dictionary, where a «shortcut» is what is typed and the «word» is the text
 * it stands for. The base only offers them as suggestions; a word typed with a colon in front, as in «:адрес»,
 * is always replaced when a space or a mark follows. Sets of them travel as small text files ([format], [parse]).
 */
object KvaShortcuts {
    const val MARKER = "# КваКлава: сокращения"
    const val MAX_LINES = 500
    private const val MAX_NAME = 40
    private const val MAX_TEXT = 500

    /** shortcut, in lower case, to its text; filled off the main thread by [refresh] */
    @Volatile private var byName: Map<String, String> = emptyMap()

    /** [before] ends with the word being typed, [typed]: a colon right before it, at the field's start or after a space */
    fun colonWord(before: CharSequence, typed: String): Boolean {
        if (typed.isEmpty() || !before.endsWith(typed)) return false
        val colon = before.length - typed.length - 1
        if (colon < 0 || before[colon] != ':') return false
        return colon == 0 || before[colon - 1].isWhitespace()
    }

    fun expansion(typed: String): String? = byName[typed.lowercase(Locale.ROOT)]

    /** «name = text» lines; the marker, comments, empty and broken lines are skipped; names, texts and the count are cut */
    fun parse(text: String): List<Pair<String, String>> = text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && '=' in it }
        .map { it.substringBefore('=').trim().take(MAX_NAME) to it.substringAfter('=').trim().take(MAX_TEXT) }
        .filter { (name, value) -> name.isNotEmpty() && value.isNotEmpty() && name.none { c -> c.isWhitespace() } }
        .take(MAX_LINES)
        .toList()

    fun format(pairs: List<Pair<String, String>>): String =
        MARKER + "\n" + pairs.joinToString("") { (name, value) -> "$name = ${value.replace('\n', ' ')}\n" }

    /** Every shortcut of the personal dictionary, as (shortcut, text). */
    fun all(context: Context): List<Pair<String, String>> = try {
        context.contentResolver.query(
            UserDictionary.Words.CONTENT_URI, arrayOf(UserDictionary.Words.SHORTCUT, UserDictionary.Words.WORD),
            "${UserDictionary.Words.SHORTCUT} IS NOT NULL AND ${UserDictionary.Words.SHORTCUT} != ''", null, null
        )?.use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) } }.orEmpty()
    } catch (e: Exception) {
        emptyList() // the phone lets only the keyboard in use read it
    }

    /** Reads the shortcuts again, off the main thread: called whenever the keys start in a field. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        Thread { byName = all(app).associate { (name, value) -> name.lowercase(Locale.ROOT) to value } }.start()
    }

    /** Adds the pairs the personal dictionary does not have yet; how many were added. */
    fun add(context: Context, pairs: List<Pair<String, String>>): Int {
        val known = all(context).map { it.first.lowercase(Locale.ROOT) }.toSet()
        var added = 0
        for ((name, value) in pairs) {
            if (name.lowercase(Locale.ROOT) in known) continue
            try {
                UserDictionary.Words.addWord(context, value, 250, name, null)
                added++
            } catch (e: Exception) {
                break
            }
        }
        refresh(context)
        return added
    }

    internal fun setForTest(map: Map<String, String>) { byName = map }
}
