// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: what the person is shown about a file before it becomes a widget
package helium314.keyboard.widgets

import android.content.Context

/**
 * A widget file from outside is somebody's program. Before it is kept the person sees a card: what the file
 * says it does and who it says made it (both the file's own words), where it opens, what it will ask for,
 * and what adding it would cost them. Everything here only reads: nothing is kept until they say yes.
 */
object WidgetIncoming {
    enum class Kind { PLAIN, WARN }
    data class Line(val text: String, val kind: Kind = Kind.PLAIN)

    /** The file as a widget, without keeping it; null when it is not a page or is too large. */
    fun read(context: Context, name: String, bytes: ByteArray): KeyboardWidget? {
        if (!KeyboardWidget.isPage(bytes)) return null
        val file = KeyboardWidget.userFileFor(context, name)
        return KeyboardWidget.parse(file.name, bytes.toString(Charsets.UTF_8), file)
    }

    /** The title of the person's widget that a file named [name] would take the place of, if there is one. */
    fun replaces(context: Context, name: String): String? {
        val file = KeyboardWidget.userFileFor(context, name).takeIf { it.exists() } ?: return null
        return KeyboardWidget.parse(file.name, file.readText(), file)?.title
    }

    /** True when the person already has a widget titled [title] (in any letter case): a new file would stand beside it under the same name. */
    fun sameTitle(context: Context, title: String): Boolean =
        KeyboardWidget.all(context).any { it.title.trim().equals(title.trim(), ignoreCase = true) }

    /**
     * The card's lines in order. [replaces] is the title of the widget this file would overwrite; [problems] is
     * how many remarks the check has; [sameTitle] says the person already has a widget of this name.
     */
    fun lines(widget: KeyboardWidget, replaces: String?, problems: Int, sameTitle: Boolean = false): List<Line> = buildList {
        // in quotes: the file writes these words itself, and they could pretend to be the card's own lines
        add(Line(if (widget.about.isEmpty()) "Что делает — в файле не написано." else "Что делает (так написано в файле): «${widget.about}»"))
        val version = if (widget.version.isEmpty()) "" else " · версия ${widget.version}"
        // the author is the file's own claim: said as such, so a file cannot borrow a name
        add(Line(if (widget.author.isEmpty()) "Автор не указан" + version.ifEmpty { "." } else "Автор (так написано в файле): ${widget.author}$version"))
        add(Line(when (widget.place) {
            KeyboardWidget.Place.FULL -> "Открывается на месте клавиш."
            KeyboardWidget.Place.SIDE -> "Открывается столбиком сбоку от букв."
            KeyboardWidget.Place.STRIP -> "Открывается полоской над буквами."
            KeyboardWidget.Place.BUTTON -> "Это кнопка в верхней полоске: одно нажатие — одно действие."
        }))
        val asked = WidgetAccess.asked(widget)
        add(Line(if (asked.isEmpty()) "Ничего не просит." else "Просит: " + asked.joinToString(", ") { it.label.lowercase() } + ". Спросим, когда откроешь."))
        for (warning in WidgetPermission.warnings(asked.toSet())) add(Line("Если разрешишь всё: " + warning.replaceFirstChar { it.lowercase() } + ".", Kind.WARN))
        if (replaces != null) add(Line("Заменит твой виджет «$replaces». Его память и разрешения пропадут.", Kind.WARN))
        else if (sameTitle) add(Line("У тебя уже есть виджет с таким названием. Этот встанет рядом."))
        if (problems > 0) add(Line("Проверка нашла замечания: $problems. Виджет может работать не полностью.", Kind.WARN))
        add(Line("Виджет — это программа. Добавляй, если доверяешь тому, кто прислал."))
    }

    /** What is said once the file is kept. */
    fun done(widget: KeyboardWidget): String =
        if (widget.place == KeyboardWidget.Place.BUTTON) "Кнопка «${widget.title}» добавлена. Её значок — в верхней полоске клавиатуры."
        else "Виджет «${widget.title}» добавлен. Нажми «+» в клавиатуре."
}
