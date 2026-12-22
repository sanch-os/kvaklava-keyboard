// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: what each widget was allowed, and what it remembers
package helium314.keyboard.widgets

import android.content.Context
import android.content.SharedPreferences

/**
 * Per-widget state kept by the keyboard, never by the widget's own page:
 *  - the person's answer to each thing the widget asked for (see [WidgetPermission]);
 *  - its memory: a few named strings that survive closing the widget;
 *  - how many times it asked the model (see [AiBudget]).
 * All are forgotten when the widget is deleted or its file is replaced from outside.
 */
object WidgetAccess {
    private const val ANSWERS = "kvaklava_widget_access"
    /** where the answer about the internet lived before there was a list of permissions; still read */
    private const val OLD_NET = "kvaklava_widget_net"
    private const val AI = "kvaklava_widget_ai"
    private const val MAX_KEYS = 50
    private const val MAX_KEY = 100
    private const val MAX_VALUE = 50_000

    /** true or false once the person answered; null while they have not been asked */
    fun answer(context: Context, widget: KeyboardWidget, permission: WidgetPermission): Boolean? {
        val answers = context.getSharedPreferences(ANSWERS, Context.MODE_PRIVATE)
        val key = key(widget, permission)
        if (answers.contains(key)) return answers.getBoolean(key, false)
        if (permission != WidgetPermission.INTERNET) return null
        val old = context.getSharedPreferences(OLD_NET, Context.MODE_PRIVATE)
        return if (old.contains(id(widget))) old.getBoolean(id(widget), false) else null
    }

    fun setAnswer(context: Context, widget: KeyboardWidget, permission: WidgetPermission, allowed: Boolean) =
        context.getSharedPreferences(ANSWERS, Context.MODE_PRIVATE).edit().putBoolean(key(widget, permission), allowed).apply()

    /** The three conditions together: the file asks for it, the keyboard can give it, the person said yes. */
    fun allowed(context: Context, widget: KeyboardWidget, permission: WidgetPermission): Boolean =
        permission in widget.needs && permission.available && answer(context, widget, permission) == true

    /** What the person can be asked about for this widget, in a fixed order. */
    fun asked(widget: KeyboardWidget): List<WidgetPermission> = WidgetPermission.entries.filter { it in widget.needs && it.available }

    /** What they have not been asked yet: the card shows these before the widget first opens. */
    fun unanswered(context: Context, widget: KeyboardWidget): List<WidgetPermission> =
        asked(widget).filter { answer(context, widget, it) == null }

    fun internet(context: Context, widget: KeyboardWidget): Boolean? = answer(context, widget, WidgetPermission.INTERNET)

    fun setInternet(context: Context, widget: KeyboardWidget, allowed: Boolean) = setAnswer(context, widget, WidgetPermission.INTERNET, allowed)

    fun online(context: Context, widget: KeyboardWidget): Boolean = allowed(context, widget, WidgetPermission.INTERNET)

    fun load(context: Context, widget: KeyboardWidget, key: String): String = memory(context, widget).getString(key, "") ?: ""

    fun save(context: Context, widget: KeyboardWidget, key: String, value: String): Boolean {
        if (key.isEmpty() || key.length > MAX_KEY || value.length > MAX_VALUE) return false
        val memory = memory(context, widget)
        if (!memory.contains(key) && memory.all.size >= MAX_KEYS) return false
        memory.edit().putString(key, value).apply()
        return true
    }

    fun memoryCount(context: Context, widget: KeyboardWidget): Int = memory(context, widget).all.size

    fun clearMemory(context: Context, widget: KeyboardWidget) = memory(context, widget).edit().clear().apply()

    /** What the widget has spent on the model, as it stands on [day]. */
    fun aiBudget(context: Context, widget: KeyboardWidget, day: Long = dayNumber()): AiBudget =
        AiBudget.parse(context.getSharedPreferences(AI, Context.MODE_PRIVATE).getString(id(widget), null)).on(day)

    /** Counts one request to the model. False, and nothing counted, once the day's requests are used up. */
    @Synchronized
    fun spendAi(context: Context, widget: KeyboardWidget, day: Long = dayNumber()): Boolean {
        val budget = aiBudget(context, widget, day)
        if (!budget.canSpend()) return false
        // commit, not apply: two requests in a row must each see the other's count
        context.getSharedPreferences(AI, Context.MODE_PRIVATE).edit().putString(id(widget), budget.spend().format()).commit()
        return true
    }

    /** Every answer and the memory go: a new file under an old name starts from nothing. */
    fun forget(context: Context, widget: KeyboardWidget) {
        val answers = context.getSharedPreferences(ANSWERS, Context.MODE_PRIVATE).edit()
        WidgetPermission.entries.forEach { answers.remove(key(widget, it)) }
        answers.apply()
        context.getSharedPreferences(OLD_NET, Context.MODE_PRIVATE).edit().remove(id(widget)).apply()
        context.getSharedPreferences(AI, Context.MODE_PRIVATE).edit().remove(id(widget)).apply()
        clearMemory(context, widget)
    }

    /**
     * The widget's own memory. Its file is named by the widget's whole name (as a fingerprint), so no two widgets
     * can share one. It used to be named by a short number of the name, which a file from outside could choose
     * its name to match, and then read another widget's memory; what was kept under that number moves over the
     * first time its widget is seen, and the old place is emptied.
     */
    @Synchronized
    private fun memory(context: Context, widget: KeyboardWidget): SharedPreferences {
        val old = "kvaklava_widget_mem_" + Integer.toHexString(id(widget).hashCode())
        val memory = context.getSharedPreferences(old + "_" + fingerprint(id(widget)), Context.MODE_PRIVATE)
        val before = context.getSharedPreferences(old, Context.MODE_PRIVATE)
        val kept = before.all
        if (kept.isNotEmpty()) {
            val edit = memory.edit()
            for ((key, value) in kept) if (value is String && !memory.contains(key)) edit.putString(key, value)
            // commit, and in this order: the old place is emptied only once the new one holds everything
            if (edit.commit()) before.edit().clear().commit()
        }
        return memory
    }

    private fun fingerprint(text: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).take(12).joinToString("") { "%02x".format(it) }

    // a built-in widget and a person's file may share a name; they must not share an answer or a memory
    private fun id(widget: KeyboardWidget) = widget.id

    private fun key(widget: KeyboardWidget, permission: WidgetPermission) = id(widget) + "|" + permission.name
}

/** The number of the day where the person lives, so a widget's requests come back at their midnight. */
internal fun dayNumber(nowMs: Long = System.currentTimeMillis(), zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Long =
    Math.floorDiv(nowMs + zone.getOffset(nowMs), 86_400_000L)
