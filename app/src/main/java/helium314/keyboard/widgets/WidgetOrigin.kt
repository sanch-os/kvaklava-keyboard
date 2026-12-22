// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: where each widget came from
package helium314.keyboard.widgets

import android.content.Context

/**
 * A widget is a program, so the person should always be able to see whose it is: one that came with the app,
 * one their frog wrote on this phone, or a file that came from somewhere else. The keyboard writes this down
 * at the moment a file arrives; the file itself has no say in it, and the widget's page never learns it.
 */
object WidgetOrigin {
    enum class Kind { APP, FROG, OUTSIDE, SHOWCASE, UNKNOWN }

    /** [from] is the app an outside file came through, when the phone told; [changedByFrog] is for a widget the frog did not make. */
    data class Origin(val kind: Kind, val changedByFrog: Boolean = false, val from: String? = null)

    private const val PREFS = "kvaklava_widget_origin"
    private const val FROG = "frog"
    private const val OUTSIDE = "outside"
    private const val SHOWCASE = "showcase"
    private const val CHANGED = ":changed"
    private const val FROM = ":from"

    /**
     * Built-in files are the app's. For a person's file what was written down decides; with nothing written
     * down a starter is the app's, and anything else was added before origins were kept.
     */
    fun kindOf(isUser: Boolean, record: String?, isStarter: Boolean): Kind = when {
        !isUser -> Kind.APP
        record == FROG -> Kind.FROG
        record == OUTSIDE -> Kind.OUTSIDE
        record == SHOWCASE -> Kind.SHOWCASE
        isStarter -> Kind.APP
        else -> Kind.UNKNOWN
    }

    /** The words the person reads; they finish the sentence "Откуда: …". */
    fun label(origin: Origin): String {
        val kind = when (origin.kind) {
            Kind.APP -> "из КваКлавы"
            Kind.FROG -> "от жабки"
            Kind.OUTSIDE -> "пришёл извне" + (origin.from?.let { " (из $it)" } ?: "")
            Kind.SHOWCASE -> "из витрины"
            Kind.UNKNOWN -> "откуда — не записано"
        }
        return kind + if (origin.changedByFrog && origin.kind != Kind.FROG) ", жабка меняла" else ""
    }

    fun of(context: Context, widget: KeyboardWidget): Origin {
        val prefs = prefs(context)
        val kind = kindOf(widget.isUser, prefs.getString(widget.id, null), widget.isUser && KeyboardWidget.isStarter(context, widget.file))
        if (!widget.isUser) return Origin(kind)
        return Origin(kind, changedByFrog = kind != Kind.FROG && prefs.getBoolean(widget.id + CHANGED, false),
            from = prefs.getString(widget.id + FROM, null).takeIf { kind == Kind.OUTSIDE })
    }

    /** The frog wrote this file on this phone. */
    fun setMade(context: Context, widget: KeyboardWidget) =
        prefs(context).edit().putString(widget.id, FROG).remove(widget.id + CHANGED).remove(widget.id + FROM).apply()

    /** The file came from outside the keyboard; [from] is the name of the app it came through, if the phone gave one. */
    fun setOutside(context: Context, widget: KeyboardWidget, from: String?) {
        val name = WidgetRules.cleanTag(from, 30).ifEmpty { null }
        prefs(context).edit().putString(widget.id, OUTSIDE).remove(widget.id + CHANGED)
            .apply { if (name == null) remove(widget.id + FROM) else putString(widget.id + FROM, name) }.apply()
    }

    /** The file came from the showcase, approved there by the owner. */
    fun setShowcase(context: Context, widget: KeyboardWidget) =
        prefs(context).edit().putString(widget.id, SHOWCASE).remove(widget.id + CHANGED).remove(widget.id + FROM).apply()

    /** The frog changed the file. */
    fun markChanged(context: Context, widget: KeyboardWidget) = prefs(context).edit().putBoolean(widget.id + CHANGED, true).apply()

    fun forget(context: Context, widget: KeyboardWidget) =
        prefs(context).edit().remove(widget.id).remove(widget.id + CHANGED).remove(widget.id + FROM).apply()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
