// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import android.content.Context
import android.content.Intent
import helium314.keyboard.widgets.WidgetOrigin.Kind
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The copy of a widget that leaves the phone when the person shares it. */
@RunWith(RobolectricTestRunner::class)
class WidgetShareTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val page = "<html><head><meta name=\"kvaklava:title\" content=\"T\"></head><body><button onclick=\"KvaKlava.close()\">x</button></body></html>"
    private fun author(html: String) = KeyboardWidget.parse("x.html", html, java.io.File("x.html"))!!.author

    // ---- the file's name ----

    @Test fun `the file is named after the widget`() = assertEquals("Чаевые_и_счёт.html", WidgetShare.fileName("Чаевые и счёт"))

    @Test fun `a title with nothing to name a file by gives a plain name`() =
        assertEquals(listOf("widget.html", "widget.html", "widget.html"), listOf("🙂🙂", "../../..", "").map { WidgetShare.fileName(it) })

    @Test fun `a long title is cut and a path in it is no path`() {
        assertEquals(40 + ".html".length, WidgetShare.fileName("я".repeat(200)).length)
        assertTrue('/' !in WidgetShare.fileName("a/b\\c") && ".." !in WidgetShare.fileName("../x"))
    }

    // ---- whose name goes on it ----

    @Test fun `a widget the frog made here is signed with the person's name`() =
        assertEquals("Саня", author(WidgetShare.page(page, hasAuthor = false, kind = Kind.FROG, ownName = " Саня\n")))

    @Test fun `no name set, nothing is signed`() = assertEquals(page, WidgetShare.page(page, hasAuthor = false, kind = Kind.FROG, ownName = "  "))

    @Test fun `a widget that names its author keeps it`() {
        val signed = WidgetMaker.withMeta(page, "author", "Вася")
        assertEquals(signed, WidgetShare.page(signed, hasAuthor = true, kind = Kind.FROG, ownName = "Саня"))
    }

    @Test fun `somebody else's widget is never signed with the person's name`() {
        for (kind in listOf(Kind.OUTSIDE, Kind.APP, Kind.UNKNOWN))
            assertEquals(page, WidgetShare.page(page, hasAuthor = false, kind = kind, ownName = "Саня"), kind.name)
    }

    // ---- the words that go with the file ----

    @Test fun `the words sent with the file say what it is and how to open it`() = assertEquals(
        "Виджет «Чаевые» для клавиатуры КваКлава. Открой файл: «Открыть с помощью» → «Добавить в КваКлаву».", WidgetShare.caption("Чаевые"))

    // ---- the person's name ----

    @Test fun `the person's name is kept clean and can be taken away`() {
        assertEquals("", WidgetShare.ownName(context))
        WidgetShare.setOwnName(context, "  Саня‮  Н. ")
        assertEquals("Саня Н.", WidgetShare.ownName(context))
        WidgetShare.setOwnName(context, "я".repeat(100))
        assertEquals(WidgetRules.MAX_AUTHOR, WidgetShare.ownName(context).length)
        WidgetShare.setOwnName(context, " ")
        assertEquals("", WidgetShare.ownName(context))
    }

    // ---- the copy ----

    @Test fun `the copy is written apart from the widget and the old copies are gone`() {
        val w = KeyboardWidget.addUserWidget(context, "sh-one.html", page.replace("\"T\"", "\"Один\"").toByteArray())!!
        WidgetOrigin.setMade(context, w)
        WidgetShare.setOwnName(context, "Саня")
        val first = WidgetShare.copy(context, w)!!
        assertEquals("Один.html", first.name)
        assertEquals("Саня", author(first.readText()))
        assertEquals("", author(w.userFile!!.readText())) // the person's own file is not touched
        val other = KeyboardWidget.addUserWidget(context, "sh-two.html", page.replace("\"T\"", "\"Два\"").toByteArray())!!
        WidgetShare.copy(context, other)
        assertEquals(listOf("Два.html"), first.parentFile!!.list()!!.toList())
        WidgetShare.setOwnName(context, "")
    }

    @Test fun `a built-in widget is not shared`() = assertEquals(null, WidgetShare.copy(context, KeyboardWidget.all(context).first { !it.isUser }))

    @Test fun `the share is a file with its words, readable by whoever receives it`() {
        val w = KeyboardWidget.addUserWidget(context, "sh-int.html", page.replace("\"T\"", "\"Три\"").toByteArray())!!
        val send = WidgetShare.sendIntent(w, android.net.Uri.parse("content://x/shared_widgets/Три.html"))
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/html", send.type)
        assertEquals(WidgetShare.caption("Три"), send.getStringExtra(Intent.EXTRA_TEXT))
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals("content://x/shared_widgets/Три.html", send.clipData!!.getItemAt(0).uri.toString())
    }
}
