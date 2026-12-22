// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: a widget is one HTML file; where the files live and what their tags say

package helium314.keyboard.widgets

import android.content.Context
import android.webkit.WebView
import java.io.File

/**
 * A keyboard widget is one HTML file. Everything the keyboard needs to know about it sits in its <meta> tags:
 *   <meta name="kvaklava:title" content="Калькулятор">
 *   <meta name="kvaklava:icon"  content="🧮">
 *   <meta name="kvaklava:place" content="full">   full = over all the keys, side = a column beside them, strip = a row above the keys,
 *                                                  button = no page at all: an icon in the top bar, one tap does one thing
 *   <meta name="kvaklava:rows"  content="2">      a strip two (or three) rows tall
 *   <meta name="kvaklava:about" content="…">      what it does, in a sentence; kvaklava:author and kvaklava:version beside it
 * So a person (or an AI writing it for them) makes a widget without touching Android at all.
 *
 * Built-in widgets live in the app's assets; the person's own ones are copied into [userDir].
 */
data class KeyboardWidget(
    val file: String,
    val title: String,
    val icon: String,
    val place: Place,
    /** the copy in the app's storage for a person's own widget; null for a built-in one */
    val userFile: File? = null,
    /** what the file says it needs; the person still has to allow each one, see [WidgetAccess] */
    val needs: Set<WidgetPermission> = emptySet(),
    /** how many 52 dp rows a strip widget takes, 1 to 3; the other places do not use it */
    val rows: Int = 1,
    /** what the file says about itself, cleaned by [WidgetRules.cleanTag]; empty when it says nothing. Its own words, never checked. */
    val about: String = "",
    val author: String = "",
    val version: String = "",
) {
    enum class Place { FULL, SIDE, STRIP, BUTTON }

    val isUser get() = userFile != null

    /** One name for the widget wherever the keyboard keeps something about it. A built-in widget and a person's file may share a file name. */
    val id: String get() = (if (isUser) "u:" else "b:") + file
    val wantsInternet get() = WidgetPermission.INTERNET in needs

    /** The widget's page as text: the person's file, or the app's own for a built-in one. */
    fun html(context: Context): String = userFile?.readText() ?: context.assets.open("$DIR/$file").bufferedReader().use { it.readText() }

    /** Puts the widget into [web]. A person's file is loaded as text, never as a file:// address. */
    fun loadInto(web: WebView) {
        if (userFile == null) web.loadUrl("file:///android_asset/$DIR/$file")
        else web.loadDataWithBaseURL(null, withHelpers(userFile.readText()), "text/html", "utf-8", null)
    }

    companion object {
        private const val DIR = "widgets"
        private const val STARTERS = "widgets-starter"
        private const val MAX_BYTES = 1_000_000
        private const val HELPERS = "<script>(function(){var n=0;" +
            // once(r): a one-time global function for the keyboard to call back, which resolves the Promise
            "function once(r){var c='__kvaCb'+(++n);window[c]=function(x){delete window[c];r(x)};return c}" +
            "window.kvaGet=function(u){return new Promise(function(r){" +
            "try{KvaKlava.fetch(String(u),once(r))}catch(e){r({ok:false,status:0,text:'',error:String(e)})}})};" +
            "window.kvaAsk=function(p,s){return new Promise(function(r){" +
            "try{KvaKlava.ask(String(p),String(s||''),once(r))}catch(e){r({ok:false,text:'',error:String(e)})}})};" +
            // kvaListen(onPartial): the same callback is called many times while speaking, once more at the end
            "window.kvaListen=function(p){return new Promise(function(r){var c='__kvaCb'+(++n);" +
            "window[c]=function(x){if(x&&x.partial){try{p&&p(x.text)}catch(e){}return}delete window[c];r(x)};" +
            "try{KvaKlava.listen(c)}catch(e){r({ok:false,text:'',error:String(e)})}})};" +
            // kvaText(), kvaReplace(text), kvaUndo(): the person's text, by their tap
            "window.kvaText=function(){return new Promise(function(r){" +
            "try{KvaKlava.readText(once(r))}catch(e){r({ok:false,text:'',selected:false,error:String(e)})}})};" +
            "window.kvaReplace=function(t){return new Promise(function(r){" +
            "try{KvaKlava.replaceText(String(t),once(r))}catch(e){r({ok:false,error:String(e)})}})};" +
            "window.kvaUndo=function(){return new Promise(function(r){" +
            "try{KvaKlava.undoReplace(once(r))}catch(e){r({ok:false,error:String(e)})}})};" +
            "window.kvaSend=function(){return new Promise(function(r){" +
            "try{KvaKlava.send(once(r))}catch(e){r({ok:false,error:String(e)})}})};" +
            "window.kvaClipboard=function(){return new Promise(function(r){" +
            "try{KvaKlava.readClipboard(once(r))}catch(e){r({ok:false,text:'',error:String(e)})}})};" +
            "window.kvaBusy=function(d){return new Promise(function(r){" +
            "try{KvaKlava.busy(String(d),once(r))}catch(e){r({ok:false,busy:[],error:String(e)})}})};" +
            "})();</script>"

        /**
         * kvaGet(url), kvaAsk(prompt, system), kvaListen(onPartial), kvaText(), kvaReplace(text), kvaUndo(), kvaSend()
         * and kvaClipboard() for the widget's script: Promises around the KvaKlava calls that answer through a callback.
         * It goes right after <head> (or <html>), never before the doctype: a script up there switches the page
         * to the browser's old layout rules.
         */
        internal fun withHelpers(html: String): String {
            val tag = Regex("<head\\b[^>]*>", RegexOption.IGNORE_CASE).find(html) ?: Regex("<html\\b[^>]*>", RegexOption.IGNORE_CASE).find(html)
            val at = tag?.range?.last?.plus(1) ?: return HELPERS + html
            return html.substring(0, at) + HELPERS + html.substring(at)
        }

        private fun userDir(context: Context) = File(context.filesDir, DIR).apply { mkdirs() }

        /** Built-in widgets first, then the person's own, each group by name. */
        fun all(context: Context): List<KeyboardWidget> {
            installStarters(context)
            return builtIn(context) + user(context)
        }

        /**
         * The starter pack: widgets that come with the app but are not built in. Each is copied once into the
         * person's own widgets, so it can be deleted like any other, and a deleted one stays deleted. A newer
         * version of the app may bring new starters: those arrive on the next look, the old ones are left alone.
         */
        private fun installStarters(context: Context) {
            val available = (context.assets.list(STARTERS) ?: emptyArray()).toList()
            val seenFile = File(context.filesDir, "widgets_starters_seen")
            val seen = seenStarters(if (seenFile.exists()) seenFile.readText() else null, File(context.filesDir, "widgets_starters_v1").exists())
            val new = startersToInstall(available, seen)
            if (new.isEmpty() && seenFile.exists()) return
            val dir = userDir(context)
            for (name in new) {
                val target = File(dir, name)
                if (!target.exists()) context.assets.open("$STARTERS/$name").use { input -> target.outputStream().use { input.copyTo(it) } }
            }
            seenFile.writeText((seen + available).sorted().joinToString("\n"))
        }

        /** the starters of the first pack: a phone that only has the old marker file has seen exactly these */
        private val FIRST_STARTERS = setOf("chaevye.html", "data.html", "frazy.html", "kaomodzi.html", "kubik.html")

        /** Starters this phone was already given: the lines of [seenText], or the first pack when only the [oldMarker] is there. */
        internal fun seenStarters(seenText: String?, oldMarker: Boolean): Set<String> = when {
            seenText != null -> seenText.lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            oldMarker -> FIRST_STARTERS
            else -> emptySet()
        }

        /** Of the starters the app carries ([available]), the ones this phone has not been given yet. */
        internal fun startersToInstall(available: List<String>, seen: Set<String>): List<String> = available.filter { it !in seen }.sorted()

        private fun builtIn(context: Context): List<KeyboardWidget> =
            (context.assets.list(DIR) ?: emptyArray()).filter { it.endsWith(".html") }.sorted().mapNotNull { file ->
                val html = context.assets.open("$DIR/$file").bufferedReader().use { it.readText() }
                parse(file, html)
            }

        private fun user(context: Context): List<KeyboardWidget> =
            (userDir(context).listFiles() ?: emptyArray()).filter { it.name.endsWith(".html") }.sortedBy { it.name }.mapNotNull { f ->
                parse(f.name, f.readText(), f)
            }

        /**
         * Keeps a copy of a widget file. Returns the widget, or null when the bytes are not a page.
         * A file without the kvaklava tags still works: it gets its file name as a title and covers the keys.
         */
        fun addUserWidget(context: Context, originalName: String, bytes: ByteArray, keepAccess: Boolean = false): KeyboardWidget? {
            if (!isPage(bytes)) return null
            val html = bytes.toString(Charsets.UTF_8)
            val file = userFileFor(context, originalName) // the same name again replaces the old copy: that is how an edit arrives
            val isNew = !file.exists()
            file.writeBytes(bytes)
            // a file from outside under an old name is a new widget: it is asked about the internet again
            return parse(file.name, html, file)?.also {
                if (!keepAccess) WidgetAccess.forget(context, it)
                // a button widget is its icon in the top bar, and only the pinned ones stand there: a new one is pinned,
                // or nothing would show that it was added. One the person took off the bar stays off.
                if (isNew && it.place == Place.BUTTON && !WidgetShelf.isPinned(context, it)) WidgetShelf.togglePin(context, it)
            }
        }

        /** True when the bytes could be a widget at all: small enough, and a page. */
        fun isPage(bytes: ByteArray): Boolean = bytes.size <= MAX_BYTES &&
            Regex("<(html|body|button|div|script)\\b", RegexOption.IGNORE_CASE).containsMatchIn(bytes.toString(Charsets.UTF_8))

        /** Where a person's widget added under [originalName] is kept. */
        fun userFileFor(context: Context, originalName: String): File {
            val base = originalName.substringBeforeLast('.').replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").take(40).ifEmpty { "widget" }
            return File(userDir(context), "$base.html")
        }

        fun delete(context: Context, widget: KeyboardWidget) {
            widget.userFile?.let { WidgetHistory(it).clear() }
            widget.userFile?.delete()
            WidgetAccess.forget(context, widget)
            WidgetShelf.forget(context, widget)
            WidgetOrigin.forget(context, widget)
        }

        /** True when a person's file of this name is one the app brought as a starter. */
        fun isStarter(context: Context, file: String): Boolean = (context.assets.list(STARTERS) ?: emptyArray()).contains(file)

        /** The content of the page's `kvaklava:[name]` tag, or null when it has none. */
        internal fun meta(html: String, name: String): String? {
            val ic = RegexOption.IGNORE_CASE
            return Regex("<meta\\b[^>]*>", ic).findAll(html).map { it.value }
                .firstOrNull { Regex("name\\s*=\\s*[\"']kvaklava:$name[\"']", ic).containsMatchIn(it) }
                ?.let { Regex("content\\s*=\\s*[\"']([^\"']*)[\"']", ic).find(it)?.groupValues?.get(1) }
        }

        fun parse(file: String, html: String, userFile: File? = null): KeyboardWidget? {
            // lenient on purpose: files written by people or by an AI put the attributes in any order and quote style
            fun meta(name: String): String? = meta(html, name)
            // the title and the icon head the card a person decides by: one line each, nothing hidden, never a line of the card's own
            val title = WidgetRules.cleanTag(meta("title"), WidgetRules.MAX_TITLE).ifEmpty { null }
                ?: if (userFile != null) file.substringBeforeLast('.').replace('_', ' ') else return null
            val place = when (meta("place")?.trim()?.lowercase()) { "strip" -> Place.STRIP; "side" -> Place.SIDE; "button" -> Place.BUTTON; else -> Place.FULL }
            // a built-in file is part of the app and is given nothing: it has no reason to ask
            val needs = if (userFile == null) emptySet() else WidgetPermission.parse(meta("needs"), meta("internet"))
            val rows = (meta("rows")?.trim()?.toIntOrNull() ?: 1).coerceIn(1, 3)
            return KeyboardWidget(file, title, WidgetRules.cleanTag(meta("icon"), WidgetRules.MAX_ICON).ifEmpty { "🧩" }, place, userFile, needs, rows,
                about = WidgetRules.cleanTag(meta("about"), WidgetRules.MAX_ABOUT),
                author = WidgetRules.cleanTag(meta("author"), WidgetRules.MAX_AUTHOR),
                version = WidgetRules.cleanVersion(meta("version")))
        }
    }
}
