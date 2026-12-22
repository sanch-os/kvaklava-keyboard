// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import android.content.Context
import helium314.keyboard.widgets.WidgetOrigin.Kind
import helium314.keyboard.widgets.WidgetOrigin.Origin
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where a widget came from: with the app, from the frog, or from outside the phone's keyboard. */
@RunWith(RobolectricTestRunner::class)
class WidgetOriginTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private fun page(title: String) = "<html><head><meta name=\"kvaklava:title\" content=\"$title\"></head><body><button onclick=\"KvaKlava.close()\">x</button></body></html>"
    private fun added(name: String) = KeyboardWidget.addUserWidget(context, "$name.html", page(name).toByteArray())!!

    // ---- which kind ----

    @Test fun `a widget built into the app is the app's`() = assertEquals(Kind.APP, WidgetOrigin.kindOf(isUser = false, record = null, isStarter = false))

    @Test fun `a starter nobody replaced is the app's`() = assertEquals(Kind.APP, WidgetOrigin.kindOf(isUser = true, record = null, isStarter = true))

    @Test fun `what is on record wins over the file's name`() {
        assertEquals(Kind.OUTSIDE, WidgetOrigin.kindOf(isUser = true, record = "outside", isStarter = true))
        assertEquals(Kind.FROG, WidgetOrigin.kindOf(isUser = true, record = "frog", isStarter = false))
    }

    @Test fun `a person's file with nothing on record is of unknown origin`() =
        assertEquals(Kind.UNKNOWN, WidgetOrigin.kindOf(isUser = true, record = null, isStarter = false))

    // ---- the words ----

    @Test fun `each kind has its words`() = assertEquals(
        listOf("из КваКлавы", "от жабки", "пришёл извне", "из витрины", "откуда — не записано"),
        Kind.entries.map { WidgetOrigin.label(Origin(it)) })

    @Test fun `a widget the frog changed but did not make says so`() {
        assertEquals("пришёл извне, жабка меняла", WidgetOrigin.label(Origin(Kind.OUTSIDE, changedByFrog = true)))
        assertEquals("из КваКлавы, жабка меняла", WidgetOrigin.label(Origin(Kind.APP, changedByFrog = true)))
        assertEquals("от жабки", WidgetOrigin.label(Origin(Kind.FROG, changedByFrog = true)))
    }

    @Test fun `the app a file came through is named when it is known`() =
        assertEquals("пришёл извне (из Telegram), жабка меняла", WidgetOrigin.label(Origin(Kind.OUTSIDE, changedByFrog = true, from = "Telegram")))

    // ---- kept by the keyboard ----

    @Test fun `a file added with nothing said about it is of unknown origin`() = assertEquals(Origin(Kind.UNKNOWN), WidgetOrigin.of(context, added("o-plain")))

    @Test fun `a file from outside is kept as such, with the app it came through`() {
        val w = added("o-out")
        WidgetOrigin.setOutside(context, w, " Telegram\n")
        assertEquals(Origin(Kind.OUTSIDE, from = "Telegram"), WidgetOrigin.of(context, w))
    }

    @Test fun `the frog's change is marked on a widget it did not make, and not on its own`() {
        val out = added("o-changed")
        WidgetOrigin.setOutside(context, out, null)
        WidgetOrigin.markChanged(context, out)
        assertEquals(Origin(Kind.OUTSIDE, changedByFrog = true), WidgetOrigin.of(context, out))
        val own = added("o-own")
        WidgetOrigin.setMade(context, own)
        WidgetOrigin.markChanged(context, own)
        assertEquals(Origin(Kind.FROG), WidgetOrigin.of(context, own))
    }

    @Test fun `a new file under an old name starts again`() {
        val w = added("o-again")
        WidgetOrigin.setOutside(context, w, "Telegram")
        WidgetOrigin.markChanged(context, w)
        WidgetOrigin.setMade(context, w)
        assertEquals(Origin(Kind.FROG), WidgetOrigin.of(context, w))
    }

    @Test fun `a deleted widget leaves nothing on record`() {
        val w = added("o-gone")
        WidgetOrigin.setOutside(context, w, "Telegram")
        KeyboardWidget.delete(context, w)
        assertEquals(Origin(Kind.UNKNOWN), WidgetOrigin.of(context, added("o-gone")))
    }

    @Test fun `the two built into the app and the starters are the app's`() {
        val all = KeyboardWidget.all(context)
        assertEquals(Kind.APP, WidgetOrigin.of(context, all.first { !it.isUser }).kind)
        assertEquals(Kind.APP, WidgetOrigin.of(context, all.first { it.isUser && it.file == "frazy.html" }).kind)
    }

    @Test fun `a starter replaced by a file from outside is from outside`() {
        KeyboardWidget.all(context)
        val w = KeyboardWidget.addUserWidget(context, "frazy.html", page("Чужие фразы").toByteArray())!!
        WidgetOrigin.setOutside(context, w, null)
        assertEquals(Kind.OUTSIDE, WidgetOrigin.of(context, w).kind)
    }

    // ---- the frog ----

    @Test fun `a widget the frog made is the frog's`() {
        val w = WidgetMaker.save(context, page("o-frog"))!!
        assertEquals(Origin(Kind.FROG), WidgetOrigin.of(context, w))
    }

    @Test fun `a widget from outside that the frog changed keeps its origin and says so`() {
        val w = added("o-frogged")
        WidgetOrigin.setOutside(context, w, null)
        val changed = WidgetMaker.saveChange(context, w, page("o-frogged").replace(">x<", ">y<"))!!
        assertEquals(Origin(Kind.OUTSIDE, changedByFrog = true), WidgetOrigin.of(context, changed))
    }
}
