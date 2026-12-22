// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: what is wrong with a widget file, found by reading it
package helium314.keyboard.widgets

import java.io.File

/**
 * The mistakes a model makes most when it writes a widget blind, each found in the text of the file and said
 * in a sentence the model can act on. [WidgetChecker] adds what the page throws when it actually runs.
 */
object WidgetCheck {
    /** every call the keyboard gives a widget: the list of [WidgetApi] */
    val BRIDGE: Set<String> = WidgetApi.names
    const val MAX = 8
    private val ic = RegexOption.IGNORE_CASE

    /** what a script uses, the name to call it by, and the word that must stand in kvaklava:needs for it */
    private val HELPERS = WidgetApi.calls.filter { it.needs != null }.groupBy { it.needs!! }.map { (permission, calls) ->
        val used = calls.flatMap { listOfNotNull(it.helper?.let { helper -> "\\b$helper\\b" }, "KvaKlava\\.${it.name}\\b") }
        Triple(Regex(used.joinToString("|")), calls.first().helper ?: "KvaKlava.${calls.first().name}", permission)
    }
    private val TYPED = setOf("text", "search", "number", "email", "password", "url", "tel")

    fun problems(html: String): List<String> {
        val found = mutableListOf<String>()
        if (KeyboardWidget.meta(html, "title").isNullOrBlank()) found += "There is no <meta name=\"kvaklava:title\" content=\"…\"> in <head>."
        val button = KeyboardWidget.meta(html, "place")?.trim()?.lowercase() == "button"
        if (button) {
            if ("onKvaKlavaPress" !in html) found += "A button widget must define window.onKvaKlavaPress = function() {…}: the keyboard calls it on each tap of the icon."
            if ("KvaKlava.close" !in html) found += "A button widget must call KvaKlava.close() when its action is done."
            if (Regex("\\bKvaKlava\\.typing\\b").containsMatchIn(html)) found += "A button widget cannot take the keys: remove KvaKlava.typing."
        } else {
            if ("KvaKlava.close" !in html) found += "There is no button that calls KvaKlava.close()."
            if (Regex("\\bKvaKlava\\.note\\b").containsMatchIn(html)) found += "KvaKlava.note is only for a button widget: show the words in the page."
        }
        Regex("\\bKvaKlava\\.([A-Za-z_$][\\w$]*)").findAll(html).map { it.groupValues[1] }.distinct().filter { it !in BRIDGE }
            .forEach { found += "KvaKlava.$it does not exist." }

        val words = KeyboardWidget.meta(html, "needs").orEmpty().lowercase().split(Regex("[,;\\s]+")).filter { it.isNotEmpty() }
        for (word in words) {
            val permission = WidgetPermission.entries.firstOrNull { it.word == word }
            if (permission == null) found += "kvaklava:needs has the unknown word \"$word\"."
            else if (!permission.available) found += "The keyboard cannot give \"$word\" yet: remove it from kvaklava:needs and do without it."
        }
        val needs = KeyboardWidget.parse("x.html", html, File("x.html"))?.needs.orEmpty()
        for ((used, name, permission) in HELPERS)
            if (permission !in needs && used.containsMatchIn(html)) found += "$name is used but kvaklava:needs lacks the word ${permission.word}."

        if (Regex("\\b(localStorage|sessionStorage)\\b").containsMatchIn(html))
            found += "localStorage does not work here: use KvaKlava.save(key, text) and KvaKlava.load(key)."
        if (Regex("(?<![.\\w$])fetch\\s*\\(|\\bXMLHttpRequest\\b").containsMatchIn(html))
            found += "fetch and XMLHttpRequest do not work here: use kvaGet(url)."
        if (Regex("(?<![.\\w$])(alert|prompt|confirm)\\s*\\(").containsMatchIn(html))
            found += "alert, prompt and confirm do not work here: show the words in the page."
        val typedInput = Regex("<input\\b[^>]*>", ic).findAll(html).any { tag ->
            (Regex("\\btype\\s*=\\s*[\"']?([a-z-]+)", ic).find(tag.value)?.groupValues?.get(1)?.lowercase() ?: "text") in TYPED
        }
        if (typedInput || Regex("<textarea\\b", ic).containsMatchIn(html))
            found += "The person cannot type into <input> or <textarea>: use KvaKlava.typing(true) and window.onKvaKlavaKey."
        if (Regex("<script\\b[^>]*\\bsrc\\s*=", ic).containsMatchIn(html) || Regex("<link\\b[^>]*\\brel\\s*=\\s*[\"']?stylesheet", ic).containsMatchIn(html))
            found += "External scripts and stylesheets are not loaded: put everything inside the file."
        return found.take(MAX)
    }
}
