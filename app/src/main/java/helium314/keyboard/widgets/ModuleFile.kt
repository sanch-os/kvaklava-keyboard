// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava modules: what a file that came into the keyboard is
package helium314.keyboard.widgets

/**
 * Every module file comes in through the same door ([WidgetImportActivity]) and gets the same card. This tells
 * the kinds apart: a widget page, a set of shortcuts or of the frog's commands (by their first line), or a
 * keyboard layout. Plain text is never guessed to be a layout: the base would read almost any text as one, so a
 * layout counts only when it was shared from КваКлава (its first line says so) or is the base's JSON format.
 */
object ModuleFile {
    enum class Kind { WIDGET, SHORTCUTS, COMMANDS, LAYOUT, UNKNOWN }

    const val MAX_BYTES = 256_000
    const val LAYOUT_MARKER = "# КваКлава: раскладка"

    /** [isLayout] is the base's own check of a layout text. */
    fun kindOf(name: String, text: String, size: Int, isLayout: (String) -> Boolean): Kind {
        if (size > MAX_BYTES) return Kind.UNKNOWN
        val clean = text.removePrefix("﻿")
        val first = clean.lineSequence().firstOrNull()?.trim().orEmpty()
        return when {
            first == KvaShortcuts.MARKER -> Kind.SHORTCUTS
            first == FrogCommands.MARKER -> Kind.COMMANDS
            first.startsWith(LAYOUT_MARKER) -> if (isLayout(layoutBody(clean))) Kind.LAYOUT else Kind.UNKNOWN
            Regex("<(html|body|button|div|script)\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean) -> Kind.WIDGET
            clean.trimStart().let { it.startsWith("[") || it.startsWith("//") } && isLayout(clean) -> Kind.LAYOUT
            else -> Kind.UNKNOWN
        }
    }

    /** The layout without the first line a shared КваКлава layout carries. */
    fun layoutBody(text: String): String {
        val clean = text.removePrefix("﻿")
        return if (clean.trimStart().startsWith(LAYOUT_MARKER)) clean.substringAfter('\n', "") else clean
    }

    /** The name in «» on the first line, else the file's name without its ending. */
    fun layoutName(text: String, fileName: String): String {
        val first = text.removePrefix("﻿").lineSequence().firstOrNull().orEmpty()
        val quoted = Regex("«([^»]{1,40})»").find(first)?.groupValues?.get(1)?.trim()
        return (quoted?.takeIf { first.trim().startsWith(LAYOUT_MARKER) } ?: fileName.substringBeforeLast('.')).take(40).ifBlank { "Раскладка" }
    }

    fun shareLayout(name: String, body: String): String = "$LAYOUT_MARKER «${name.replace("»", "").take(40)}»\n$body"
}
