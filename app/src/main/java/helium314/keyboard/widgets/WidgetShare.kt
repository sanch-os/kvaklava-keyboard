// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: a widget leaves the phone as its file, through the system's share sheet
package helium314.keyboard.widgets

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Sharing a widget is sending its one HTML file. The keyboard sends nothing itself: it writes a copy of the
 * file into its cache and hands that to the phone's share sheet, where the person picks the app and the
 * recipient. The copy carries the file and nothing else of the widget: not what it remembers, not what it
 * was allowed, not where it came from.
 */
object WidgetShare {
    private const val PREFS = "kvaklava_widget_share"
    private const val NAME = "name"
    private const val DIR = "shared_widgets"

    /** A file name from the widget's title: letters and digits of any language, nothing that could be a path. */
    fun fileName(title: String): String =
        title.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").trim('_').take(40).trim('_').ifEmpty { "widget" } + ".html"

    /**
     * The page as it is sent. The person's name goes on it as the author only when the frog wrote the widget on
     * this phone, the file names nobody and the person gave a name: somebody else's work is never signed as theirs.
     */
    fun page(html: String, hasAuthor: Boolean, kind: WidgetOrigin.Kind, ownName: String): String {
        val name = WidgetRules.cleanTag(ownName, WidgetRules.MAX_AUTHOR)
        return if (kind == WidgetOrigin.Kind.FROG && !hasAuthor && name.isNotEmpty()) WidgetMaker.withMeta(html, "author", name) else html
    }

    /** The words that go with the file: what it is and how the one who gets it opens it. */
    fun caption(title: String): String =
        "Виджет «$title» для клавиатуры КваКлава. Открой файл: «Открыть с помощью» → «Добавить в КваКлаву»."

    /** The name the person signs their own widgets with; empty until they give one. It stays on the phone. */
    fun ownName(context: Context): String = prefs(context).getString(NAME, "") ?: ""

    fun setOwnName(context: Context, name: String) {
        val clean = WidgetRules.cleanTag(name, WidgetRules.MAX_AUTHOR)
        prefs(context).edit().apply { if (clean.isEmpty()) remove(NAME) else putString(NAME, clean) }.apply()
    }

    /** Writes the copy to send, in place of any copy sent before; null for a widget built into the app. */
    fun copy(context: Context, widget: KeyboardWidget): File? {
        val own = widget.userFile ?: return null
        val dir = File(context.cacheDir, DIR)
        dir.deleteRecursively()
        dir.mkdirs()
        return File(dir, fileName(widget.title)).apply {
            writeText(page(own.readText(), widget.author.isNotEmpty(), WidgetOrigin.of(context, widget).kind, ownName(context)))
        }
    }

    /** The request to send the copy at [uri]: a file with its words, which the receiving app is let read. */
    fun sendIntent(widget: KeyboardWidget, uri: Uri): Intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/html"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "Виджет «${widget.title}» для КваКлавы")
        putExtra(Intent.EXTRA_TEXT, caption(widget.title))
        clipData = ClipData.newRawUri(widget.title, uri) // the grant below travels with this through the share sheet
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** The share sheet for [widget], ready to start from the keyboard or from the settings; null when it cannot be shared. */
    fun intent(context: Context, widget: KeyboardWidget): Intent? {
        val file = copy(context, widget) ?: return null
        val uri = FileProvider.getUriForFile(context, context.packageName + ".widgetshare", file)
        return Intent.createChooser(sendIntent(widget, uri), "Поделиться виджетом")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /**
     * The share sheet for a module that is a plain text (a set of shortcuts, the frog's commands, a layout): the
     * text is written as [fileName] into the same one-copy place a widget goes through.
     */
    fun textIntent(context: Context, fileName: String, text: String, title: String): Intent {
        val dir = File(context.cacheDir, DIR)
        dir.deleteRecursively()
        dir.mkdirs()
        val file = File(dir, fileName).apply { writeText(text) }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".widgetshare", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "$title для КваКлавы")
            putExtra(Intent.EXTRA_TEXT, "$title для клавиатуры КваКлава. Открой файл: «Открыть с помощью» → «Добавить в КваКлаву».")
            clipData = ClipData.newRawUri(title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Поделиться").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Lets the app chosen in the share sheet read the one copy being sent, and nothing else of the keyboard's files. */
class WidgetShareProvider : FileProvider()
