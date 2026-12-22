// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the person's arrangement of the "+" menu
package helium314.keyboard.widgets

import android.content.Context

/**
 * What the person arranged, kept by the keyboard and never shown to a widget's page: which widgets are pinned
 * and in what order, and which were opened last. The menu's order follows from it: the pinned ones as the person
 * put them, then a few opened last, then the rest as the app lists them. Widgets are named by [KeyboardWidget.id].
 */
object WidgetShelf {
    /** how many recently opened widgets go ahead of the rest, and how many are remembered */
    const val RECENT_SHOWN = 3
    const val RECENT_KEPT = 8

    /** how many button widgets stand in the top bar: each one takes room from the suggestions */
    const val BUTTONS_SHOWN = 3

    private const val PREFS = "kvaklava_widget_shelf"
    private const val PINNED = "pinned"
    private const val RECENT = "recent"
    private const val LARGE = "large"
    /** before an app's package name: the widget that opens by itself there. The widget's page never sees these names. */
    private const val AUTO = "auto:"

    // ---- the order: plain lists in, plain lists out ----

    /** How many of [all] stand in the pinned zone. */
    fun pinnedCount(all: List<String>, pinned: List<String>): Int = pinned.distinct().count { it in all }

    /** The recently opened ones that go right after the pinned zone: still there, not pinned, at most [RECENT_SHOWN]. */
    fun recentShown(all: List<String>, pinned: List<String>, recent: List<String>): List<String> =
        recent.distinct().filter { it in all && it !in pinned }.take(RECENT_SHOWN)

    /** [all] in the menu's order. A pinned or recent widget that is no longer among [all] is simply not there. */
    fun order(all: List<String>, pinned: List<String>, recent: List<String>): List<String> {
        val front = pinned.distinct().filter { it in all } + recentShown(all, pinned, recent)
        return front + all.filter { it !in front }
    }

    /** [recent] after [id] was opened: it comes first, the oldest past [RECENT_KEPT] is forgotten. */
    fun opened(recent: List<String>, id: String): List<String> = (listOf(id) + recent.filter { it != id }).take(RECENT_KEPT)

    /** The pinned widgets after a drag: whatever stands left of the line (the null in [row]), in that order. */
    fun pinnedFrom(row: List<String?>): List<String> = row.takeWhile { it != null }.filterNotNull()

    /**
     * The two rows of the large menu from the menu's [order]: the first [front] (the pinned and the recent) above,
     * the rest below. With nobody in front the list is cut in half, the upper row getting the odd one.
     */
    fun rows(order: List<String>, front: Int): Pair<List<String>, List<String>> {
        val above = if (front > 0) front.coerceAtMost(order.size) else (order.size + 1) / 2
        return order.take(above) to order.drop(above)
    }

    /** The button widgets that stand in the top bar: the pinned ones, in the pinned order, at most [BUTTONS_SHOWN]. */
    fun buttons(widgets: List<KeyboardWidget>, pinned: List<String>): List<KeyboardWidget> =
        pinned.distinct().mapNotNull { id -> widgets.firstOrNull { it.id == id && it.place == KeyboardWidget.Place.BUTTON } }.take(BUTTONS_SHOWN)

    // ---- kept on the phone ----

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun list(context: Context, key: String): List<String> =
        prefs(context).getString(key, "").orEmpty().split('\n').filter { it.isNotEmpty() }
    private fun put(context: Context, key: String, ids: List<String>) =
        prefs(context).edit().putString(key, ids.distinct().joinToString("\n")).apply()

    fun pinned(context: Context): List<String> = list(context, PINNED)
    fun setPinned(context: Context, ids: List<String>) = put(context, PINNED, ids)
    fun isPinned(context: Context, widget: KeyboardWidget): Boolean = widget.id in pinned(context)

    /** Pins [widget] after the ones already pinned, or takes the pin off. */
    fun togglePin(context: Context, widget: KeyboardWidget) {
        val now = pinned(context)
        setPinned(context, if (widget.id in now) now - widget.id else now + widget.id)
    }

    fun recent(context: Context): List<String> = list(context, RECENT)
    fun noteOpened(context: Context, widget: KeyboardWidget) = put(context, RECENT, opened(recent(context), widget.id))

    /** The large menu: two rows of bigger chips. */
    fun large(context: Context): Boolean = prefs(context).getBoolean(LARGE, false)
    fun setLarge(context: Context, on: Boolean) = prefs(context).edit().putBoolean(LARGE, on).apply()

    /** How many of [all] stand in front in the menu: the pinned and the recent ones shown. */
    fun frontCount(context: Context, all: List<KeyboardWidget>): Int {
        val ids = all.map { it.id }
        val pinned = pinned(context)
        return pinnedCount(ids, pinned) + recentShown(ids, pinned, recent(context)).size
    }

    /** [all] in the menu's order. */
    fun sorted(context: Context, all: List<KeyboardWidget>): List<KeyboardWidget> {
        val byId = all.associateBy { it.id }
        return order(all.map { it.id }, pinned(context), recent(context)).mapNotNull { byId[it] }
    }

    /**
     * Where the menu's row must scroll to so that what was asked for is in sight, or null when it already is.
     * [left]..[right] is the chip to show. A held chip brings its actions with it: [groupStart] is where the held
     * chip begins and [right] where the last action ends. When all of that fits the screen it is shown whole;
     * when it does not, the row starts at the held chip, so the reading begins with the widget's name and not in
     * the middle of an action's words.
     */
    fun scrollFor(left: Int, right: Int, groupStart: Int?, width: Int, scrollX: Int, pad: Int): Int? {
        val to = when {
            groupStart != null && right - groupStart + 2 * pad > width -> groupStart - pad
            right + pad > scrollX + width -> right - width + pad
            left - pad < scrollX -> left - pad
            else -> return null
        }
        return to.coerceAtLeast(0)
    }

    /** The id of the widget that opens by itself in the app [packageName], if the person tied one to it. */
    fun autoOpen(context: Context, packageName: String?): String? =
        if (packageName.isNullOrEmpty()) null else prefs(context).getString(AUTO + packageName, null)

    /** Ties the widget [id] to the app [packageName]; null unties whatever was tied. One widget for an app. */
    fun setAutoOpen(context: Context, packageName: String?, id: String?) {
        if (packageName.isNullOrEmpty()) return
        prefs(context).edit().apply { if (id == null) remove(AUTO + packageName) else putString(AUTO + packageName, id) }.apply()
    }

    /** The widget is deleted: nothing of it stays on the shelf. */
    fun forget(context: Context, widget: KeyboardWidget) {
        setPinned(context, pinned(context) - widget.id)
        put(context, RECENT, recent(context) - widget.id)
        val prefs = prefs(context)
        val tied = prefs.all.filter { it.key.startsWith(AUTO) && it.value == widget.id }.keys
        if (tied.isNotEmpty()) prefs.edit().apply { tied.forEach { remove(it) } }.apply()
    }
}
