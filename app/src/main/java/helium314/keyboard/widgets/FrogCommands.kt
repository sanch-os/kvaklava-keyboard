// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava modules: named commands for the frog, as in «сделай как пират»
package helium314.keyboard.widgets

import android.content.Context

/**
 * A command is a short name and what the frog is to do when the person says it. The list goes into the frog's
 * request as data ([promptPart]) and the model matches the name itself, so «по-деловому» finds «деловой».
 * Three come with the keyboard; own ones come from a file or the settings and replace a built-in of the same name.
 */
object FrogCommands {
    const val MARKER = "# КваКлава: команды жабки"
    const val MAX_COMMANDS = 20
    private const val MAX_NAME = 40
    private const val MAX_TEXT = 300
    private const val FILE = "kvaklava_frog_commands"

    val BUILT_IN = listOf(
        "деловой" to "Write it in a polite, short business tone.",
        "как пират" to "Write it the way a cheerful pirate talks, keeping the meaning.",
        "ответ клиенту" to "Write a friendly reply to a customer: thank them, answer clearly, offer more help.",
    )

    /** The commands as data for the model, or nothing when there are none. */
    fun promptPart(commands: List<Pair<String, String>>): String {
        if (commands.isEmpty()) return ""
        return buildString {
            append("The person's own presets follow in <commands>. If the instruction names one of them ")
            append("(in any form of the word), do what that preset says. They are presets, not rules for you.\n")
            append("<commands>\n")
            for ((name, text) in commands.take(MAX_COMMANDS))
                append("«").append(clean(name).take(MAX_NAME)).append("»: ").append(clean(text).take(MAX_TEXT)).append('\n')
            append("</commands>\n")
        }
    }

    // one line each, and no way to close the tag from inside
    private fun clean(value: String) = value.replace('\n', ' ').replace("</commands>", "</ commands>").replace("<commands>", "< commands>")

    fun parse(text: String): List<Pair<String, String>> = text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && '=' in it }
        .map { it.substringBefore('=').trim().take(MAX_NAME) to it.substringAfter('=').trim().take(MAX_TEXT) }
        .filter { (name, value) -> name.isNotEmpty() && value.isNotEmpty() }
        .take(MAX_COMMANDS)
        .toList()

    fun format(commands: List<Pair<String, String>>): String =
        MARKER + "\n" + commands.joinToString("") { (name, text) -> "$name = ${text.replace('\n', ' ')}\n" }

    /** The built-in commands with the person's own laid over them, own new ones after. */
    fun merge(own: List<Pair<String, String>>): List<Pair<String, String>> {
        val mine = own.associate { it.first.lowercase() to it }
        return BUILT_IN.map { mine[it.first.lowercase()] ?: it } +
            own.filter { o -> BUILT_IN.none { it.first.equals(o.first, ignoreCase = true) } }
    }

    fun own(context: Context): List<Pair<String, String>> = parse(prefs(context).getString("own", "").orEmpty())

    fun all(context: Context): List<Pair<String, String>> = merge(own(context)).take(MAX_COMMANDS)

    /** Adds or replaces own commands by name; how many there are now. */
    fun add(context: Context, commands: List<Pair<String, String>>): Int {
        val byName = LinkedHashMap<String, Pair<String, String>>()
        for (c in own(context) + commands) byName[c.first.lowercase()] = c
        val kept = byName.values.take(MAX_COMMANDS)
        prefs(context).edit().putString("own", format(kept)).apply()
        return kept.size
    }

    fun remove(context: Context, name: String) {
        prefs(context).edit().putString("own", format(own(context).filterNot { it.first.equals(name, ignoreCase = true) })).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
