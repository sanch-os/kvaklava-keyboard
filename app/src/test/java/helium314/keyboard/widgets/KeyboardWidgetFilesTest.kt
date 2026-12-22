// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class KeyboardWidgetFilesTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val dir get() = File(context.filesDir, "widgets")
    private fun page(title: String, needs: String = "") =
        "<!doctype html><html><head><meta name=\"kvaklava:title\" content=\"$title\">$needs</head><body><button>x</button></body></html>"

    @Test fun `a file name keeps letters of any alphabet and loses the rest`() = assertEquals(
        listOf("Мой_виджет_.html", "tip-calc_2.html", "widget.html", "a".repeat(40) + ".html"),
        listOf("Мой виджет!.html", "tip-calc_2.html", ".html", "a".repeat(60) + ".html").map { KeyboardWidget.userFileFor(context, it).name })

    @Test fun `a name with a path in it stays in the widgets folder`() {
        val file = KeyboardWidget.userFileFor(context, "../../shared_prefs/ai_klava.html")
        assertEquals(dir.canonicalPath, file.parentFile!!.canonicalPath)
        assertFalse(file.name.contains('/') || file.name.contains(".."))
    }

    @Test fun `words that are not a page are not kept`() {
        assertNull(KeyboardWidget.addUserWidget(context, "note.html", "just some words".toByteArray()))
        assertFalse(File(dir, "note.html").exists())
    }

    @Test fun `a file over a megabyte is not kept`() {
        val big = (page("Big") + " ".repeat(1_000_001)).toByteArray()
        assertNull(KeyboardWidget.addUserWidget(context, "big.html", big))
        assertFalse(File(dir, "big.html").exists())
    }

    @Test fun `a page is kept and listed among the person's widgets`() {
        val widget = KeyboardWidget.addUserWidget(context, "Котики.html", page("Котики").toByteArray())!!
        assertTrue(widget.isUser && widget.userFile!!.exists())
        assertTrue(KeyboardWidget.all(context).any { it.isUser && it.title == "Котики" })
    }

    @Test fun `a page without the tags is called by its file name`() =
        assertEquals("my tool", KeyboardWidget.addUserWidget(context, "my_tool.html", "<html><body><div>x</div></body></html>".toByteArray())!!.title)

    @Test fun `a file from outside under an old name is asked about the internet again`() {
        val needs = "<meta name=\"kvaklava:needs\" content=\"internet\">"
        val first = KeyboardWidget.addUserWidget(context, "Погода.html", page("Погода", needs).toByteArray())!!
        WidgetAccess.setAnswer(context, first, WidgetPermission.INTERNET, true)
        val second = KeyboardWidget.addUserWidget(context, "Погода.html", page("Погода", needs).toByteArray())!!
        assertNull(WidgetAccess.answer(context, second, WidgetPermission.INTERNET))
    }

    @Test fun `the frog's own change keeps the answers`() {
        val needs = "<meta name=\"kvaklava:needs\" content=\"internet\">"
        val first = KeyboardWidget.addUserWidget(context, "Курс.html", page("Курс", needs).toByteArray())!!
        WidgetAccess.setAnswer(context, first, WidgetPermission.INTERNET, true)
        val second = KeyboardWidget.addUserWidget(context, "Курс.html", page("Курс", needs).toByteArray(), keepAccess = true)!!
        assertEquals(true, WidgetAccess.answer(context, second, WidgetPermission.INTERNET))
    }

    @Test fun `deleting a widget takes its file, its history and its answers`() {
        val needs = "<meta name=\"kvaklava:needs\" content=\"internet\">"
        val widget = KeyboardWidget.addUserWidget(context, "Заметки.html", page("Заметки", needs).toByteArray())!!
        WidgetAccess.setAnswer(context, widget, WidgetPermission.INTERNET, true)
        WidgetHistory(widget.userFile!!).push()
        KeyboardWidget.delete(context, widget)
        assertFalse(widget.userFile!!.exists())
        assertEquals(0, WidgetHistory(widget.userFile!!).steps())
        assertNull(WidgetAccess.answer(context, widget, WidgetPermission.INTERNET))
    }

    @Test fun `deleting a widget takes it off the shelf`() {
        val widget = KeyboardWidget.addUserWidget(context, "Полка.html", page("Полка").toByteArray())!!
        WidgetShelf.togglePin(context, widget)
        WidgetShelf.noteOpened(context, widget)
        KeyboardWidget.delete(context, widget)
        assertFalse(widget.id in WidgetShelf.pinned(context))
        assertFalse(widget.id in WidgetShelf.recent(context))
    }

    private fun buttonPage(title: String) = "<!doctype html><html><head><meta name=\"kvaklava:title\" content=\"$title\">" +
        "<meta name=\"kvaklava:place\" content=\"button\"></head><body><script>window.onKvaKlavaPress=function(){KvaKlava.close()}</script></body></html>"

    @Test fun `a new button widget is pinned, so its icon is in the bar at once`() {
        val widget = KeyboardWidget.addUserWidget(context, "Кнопка.html", buttonPage("Кнопка").toByteArray())!!
        assertEquals(KeyboardWidget.Place.BUTTON, widget.place)
        assertTrue(WidgetShelf.isPinned(context, widget))
    }

    @Test fun `a button widget the person took off the bar stays off when its file comes again`() {
        val widget = KeyboardWidget.addUserWidget(context, "Снятая.html", buttonPage("Снятая").toByteArray())!!
        WidgetShelf.togglePin(context, widget)
        KeyboardWidget.addUserWidget(context, "Снятая.html", buttonPage("Снятая").toByteArray())
        assertFalse(WidgetShelf.isPinned(context, widget))
    }

    @Test fun `a widget with a page is not pinned by itself`() {
        val widget = KeyboardWidget.addUserWidget(context, "Обычный.html", page("Обычный").toByteArray())!!
        assertFalse(WidgetShelf.isPinned(context, widget))
    }
}
