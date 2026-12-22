// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import android.content.Context
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The person's arrangement of the "+" menu: what is pinned, what was opened last, and the order that makes. */
@RunWith(RobolectricTestRunner::class)
class WidgetShelfTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val all = listOf("a", "b", "c", "d", "e")

    private fun widget(name: String) = KeyboardWidget("$name.html", name, "🧩", KeyboardWidget.Place.STRIP, java.io.File("$name.html"))

    // ---- the order ----

    @Test fun `pinned ones go first in the person's order, then recent ones, then the rest as the app has them`() =
        assertEquals(listOf("d", "b", "e", "a", "c"), WidgetShelf.order(all, pinned = listOf("d", "b"), recent = listOf("e", "b", "a", "c")))

    @Test fun `a widget that is gone is not listed`() =
        assertEquals(listOf("b", "a", "c"), WidgetShelf.order(listOf("a", "b", "c"), pinned = listOf("x", "b"), recent = listOf("y")))

    @Test fun `nothing is listed twice`() =
        assertEquals(listOf("b", "a", "c"), WidgetShelf.order(listOf("a", "b", "c"), pinned = listOf("b", "b"), recent = listOf("b", "a", "a")))

    @Test fun `only three recent ones go ahead of the rest`() =
        assertEquals(listOf("e", "d", "c", "a", "b"), WidgetShelf.order(all, pinned = emptyList(), recent = listOf("e", "d", "c", "b", "a")))

    @Test fun `with nothing pinned or opened the app's order stays`() = assertEquals(all, WidgetShelf.order(all, emptyList(), emptyList()))

    @Test fun `how many stand in the pinned zone and which are shown as recent`() {
        assertEquals(1, WidgetShelf.pinnedCount(all, listOf("x", "b")))
        assertEquals(listOf("e", "a"), WidgetShelf.recentShown(all, pinned = listOf("b"), recent = listOf("e", "b", "x", "a")))
    }

    // ---- opened last ----

    @Test fun `a widget opened again moves to the front`() = assertEquals(listOf("b", "a"), WidgetShelf.opened(listOf("a", "b"), "b"))

    @Test fun `the oldest is forgotten past eight`() {
        val eight = (1..8).map { "w$it" }
        assertEquals(listOf("new") + eight.dropLast(1), WidgetShelf.opened(eight, "new"))
    }

    // ---- kept on the phone ----

    @Test fun `pinning twice leaves nothing pinned`() {
        val w = widget("pin")
        WidgetShelf.togglePin(context, w)
        assertTrue(WidgetShelf.isPinned(context, w))
        WidgetShelf.togglePin(context, w)
        assertFalse(WidgetShelf.isPinned(context, w))
    }

    @Test fun `a newly pinned widget goes after the ones already pinned`() {
        WidgetShelf.setPinned(context, listOf("u:first.html"))
        WidgetShelf.togglePin(context, widget("second"))
        assertEquals(listOf("u:first.html", "u:second.html"), WidgetShelf.pinned(context))
    }

    @Test fun `an opened widget is the first of the recent ones`() {
        WidgetShelf.noteOpened(context, widget("one"))
        WidgetShelf.noteOpened(context, widget("two"))
        assertEquals(listOf("u:two.html", "u:one.html"), WidgetShelf.recent(context).take(2))
    }

    @Test fun `forgetting a widget takes it from the pinned and the recent`() {
        val w = widget("gone")
        WidgetShelf.togglePin(context, w)
        WidgetShelf.noteOpened(context, w)
        WidgetShelf.forget(context, w)
        assertFalse(w.id in WidgetShelf.pinned(context) || w.id in WidgetShelf.recent(context))
    }

    @Test fun `the list comes back in the shelf's order`() {
        val list = listOf(widget("a"), widget("b"), widget("c"))
        WidgetShelf.setPinned(context, listOf("u:c.html"))
        WidgetShelf.noteOpened(context, list[1])
        assertEquals(listOf("c", "b", "a"), WidgetShelf.sorted(context, list).map { it.title })
    }

    @Test fun `a built-in widget and a person's file of the same name are two`() {
        val own = widget("calculator")
        val builtIn = KeyboardWidget("calculator.html", "Калькулятор", "🧮", KeyboardWidget.Place.FULL)
        assertEquals("u:calculator.html", own.id)
        assertEquals("b:calculator.html", builtIn.id)
    }

    // ---- dragging, and the large menu ----

    @Test fun `what stands left of the line is pinned, in that order`() {
        assertEquals(listOf("a", "b"), WidgetShelf.pinnedFrom(listOf("a", "b", null, "c")))
        assertEquals(emptyList(), WidgetShelf.pinnedFrom(listOf(null, "a", "b")))
        assertEquals(listOf("b", "a"), WidgetShelf.pinnedFrom(listOf("b", "a", null)))
    }

    @Test fun `the large menu has the pinned and the recent above and the rest below`() =
        assertEquals(listOf("a", "b") to listOf("c", "d", "e"), WidgetShelf.rows(all, front = 2))

    @Test fun `with nothing pinned or opened the large menu is cut in half`() =
        assertEquals(listOf("a", "b", "c") to listOf("d", "e"), WidgetShelf.rows(all, front = 0))

    @Test fun `with everything in front the lower row is empty`() = assertEquals(all to emptyList(), WidgetShelf.rows(all, front = 5))

    @Test fun `the menu is small until the person asks for the large one`() {
        assertFalse(WidgetShelf.large(context))
        WidgetShelf.setLarge(context, true)
        assertTrue(WidgetShelf.large(context))
    }

    // ---- button widgets in the top bar ----

    private fun button(name: String) = KeyboardWidget("$name.html", name, "🔘", KeyboardWidget.Place.BUTTON, java.io.File("$name.html"))

    @Test fun `the pinned button widgets stand in the bar, in the pinned order`() {
        val list = listOf(button("a"), widget("strip"), button("b"), button("c"))
        assertEquals(listOf("c", "a"), WidgetShelf.buttons(list, pinned = listOf("u:c.html", "u:strip.html", "u:a.html")).map { it.title })
    }

    @Test fun `at most three buttons stand in the bar`() {
        val list = (1..5).map { button("b$it") }
        assertEquals(listOf("b1", "b2", "b3"), WidgetShelf.buttons(list, pinned = list.map { it.id }).map { it.title })
    }

    // ---- a widget that opens by itself in an app ----

    @Test fun `an app has no widget of its own until the person gives it one`() = assertEquals(null, WidgetShelf.autoOpen(context, "org.example.none"))

    @Test fun `an app's widget is kept, replaced by another, and taken away`() {
        WidgetShelf.setAutoOpen(context, "org.example.chat", "u:a.html")
        assertEquals("u:a.html", WidgetShelf.autoOpen(context, "org.example.chat"))
        WidgetShelf.setAutoOpen(context, "org.example.chat", "u:b.html")
        assertEquals("u:b.html", WidgetShelf.autoOpen(context, "org.example.chat"))
        WidgetShelf.setAutoOpen(context, "org.example.chat", null)
        assertEquals(null, WidgetShelf.autoOpen(context, "org.example.chat"))
    }

    @Test fun `no app is asked about when the keyboard does not know where it is`() {
        WidgetShelf.setAutoOpen(context, null, "u:a.html")
        assertEquals(null, WidgetShelf.autoOpen(context, null))
    }

    @Test fun `a deleted widget opens in no app`() {
        val w = widget("auto")
        WidgetShelf.setAutoOpen(context, "org.example.one", w.id)
        WidgetShelf.setAutoOpen(context, "org.example.two", w.id)
        WidgetShelf.setAutoOpen(context, "org.example.other", "u:stays.html")
        WidgetShelf.forget(context, w)
        assertEquals(listOf(null, null, "u:stays.html"), listOf("one", "two", "other").map { WidgetShelf.autoOpen(context, "org.example.$it") })
    }

    // ---- bringing a chip, or a held chip with its actions, into sight ----

    @Test fun `what is in sight is left where it is`() = assertEquals(null, WidgetShelf.scrollFor(left = 100, right = 400, groupStart = null, width = 1000, scrollX = 0, pad = 8))

    @Test fun `a chip past the right edge comes in by its end, one past the left edge by its start`() {
        assertEquals(1508, WidgetShelf.scrollFor(left = 2200, right = 2500, groupStart = null, width = 1000, scrollX = 0, pad = 8))
        assertEquals(92, WidgetShelf.scrollFor(left = 100, right = 400, groupStart = null, width = 1000, scrollX = 600, pad = 8))
    }

    @Test fun `a held chip whose actions fit shows them all`() =
        assertEquals(1308, WidgetShelf.scrollFor(left = 2100, right = 2300, groupStart = 1500, width = 1000, scrollX = 0, pad = 8))

    @Test fun `a held chip whose actions do not fit starts the row, so the reading begins with its name`() =
        assertEquals(1492, WidgetShelf.scrollFor(left = 3200, right = 3400, groupStart = 1500, width = 1000, scrollX = 0, pad = 8))

    @Test fun `the row never scrolls before its start`() =
        assertEquals(0, WidgetShelf.scrollFor(left = 2, right = 300, groupStart = null, width = 1000, scrollX = 500, pad = 8))
}
