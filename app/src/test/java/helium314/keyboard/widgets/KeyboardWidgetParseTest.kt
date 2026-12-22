// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KeyboardWidgetParseTest {
    private fun page(head: String) = "<html><head>$head</head><body><button>x</button></body></html>"
    private val file = java.io.File("x.html")

    @Test fun `needs tag is read for a person's file`() = assertEquals(setOf(WidgetPermission.INTERNET),
        KeyboardWidget.parse("x.html", page("""<meta name="kvaklava:needs" content="internet">"""), file)!!.needs)

    @Test fun `a built-in file is given nothing`() = assertEquals(emptySet(),
        KeyboardWidget.parse("x.html", page("""<meta name="kvaklava:title" content="T"><meta name="kvaklava:needs" content="internet">"""))!!.needs)

    @Test fun `the old tag keeps wantsInternet true`() =
        assertTrue(KeyboardWidget.parse("x.html", page("""<meta content='yes' name='kvaklava:internet'>"""), file)!!.wantsInternet)

    @Test fun `rows are read and kept between 1 and 3`() = assertEquals(listOf(2, 3, 1, 1),
        listOf("2", "9", "0", "two").map { KeyboardWidget.parse("x.html", page("""<meta name="kvaklava:rows" content="$it">"""), file)!!.rows })

    @Test fun `no rows tag means one row`() = assertEquals(1, KeyboardWidget.parse("x.html", page(""), file)!!.rows)

    @Test fun `helpers go inside the head`() {
        val html = KeyboardWidget.withHelpers("<!doctype html><html><head><title>t</title></head></html>")
        assertTrue(html.startsWith("<!doctype html><html><head><script>"), html.take(60))
    }

    @Test fun `the helper script defines kvaGet, kvaAsk and kvaListen`() {
        val html = KeyboardWidget.withHelpers("<html><head></head></html>")
        assertTrue(listOf("window.kvaGet=", "window.kvaAsk=", "window.kvaListen=").all { it in html }, html)
    }

    @Test fun `the helper script defines kvaText, kvaReplace and kvaUndo`() {
        val html = KeyboardWidget.withHelpers("<html><head></head><body></body></html>")
        assertTrue(listOf("window.kvaText=", "window.kvaReplace=", "window.kvaUndo=").all { it in html }, html)
    }

    @Test fun `the helper script defines kvaSend and kvaClipboard`() {
        val html = KeyboardWidget.withHelpers("<html><head></head><body></body></html>")
        assertTrue(listOf("window.kvaSend=", "window.kvaClipboard=").all { it in html }, html)
    }

    // ---- the starter pack ----

    @Test fun `a new starter is installed, a seen one is not`() =
        assertEquals(listOf("napishi.html", "perevodchik.html"),
            KeyboardWidget.startersToInstall(listOf("perevodchik.html", "frazy.html", "napishi.html"), setOf("frazy.html")))

    // 0.3.6.9 only left a marker file: such a phone has seen the first five, so a deleted one does not come back
    @Test fun `an install from before the list has seen the first five`() =
        assertEquals(setOf("chaevye.html", "data.html", "frazy.html", "kaomodzi.html", "kubik.html"), KeyboardWidget.seenStarters(null, oldMarker = true))

    @Test fun `a fresh install has seen nothing`() = assertEquals(emptySet<String>(), KeyboardWidget.seenStarters(null, oldMarker = false))

    @Test fun `the list of seen starters is read line by line`() =
        assertEquals(setOf("a.html", "b.html"), KeyboardWidget.seenStarters("a.html\n\nb.html\n", oldMarker = true))

    private fun starter(name: String) =
        KeyboardWidget.parse(name, java.io.File("src/main/assets/widgets-starter/$name").readText(), java.io.File(name))!!

    @Test fun `the translator is a two-row strip that asks for the model and the microphone`() = starter("perevodchik.html").let {
        assertEquals(listOf<Any>("Переводчик", KeyboardWidget.Place.STRIP, 2, setOf(WidgetPermission.AI, WidgetPermission.MICROPHONE)),
            listOf(it.title, it.place, it.rows, it.needs))
    }

    @Test fun `write for me is a two-row strip that asks for the model and the microphone`() = starter("napishi.html").let {
        assertEquals(listOf<Any>("Напиши за меня", KeyboardWidget.Place.STRIP, 2, setOf(WidgetPermission.AI, WidgetPermission.MICROPHONE)),
            listOf(it.title, it.place, it.rows, it.needs))
    }

    @Test fun `fix the text is a two-row strip that asks for the text and the model`() = starter("ispravit.html").let {
        assertEquals(listOf<Any>("Исправь текст", KeyboardWidget.Place.STRIP, 2, setOf(WidgetPermission.TEXT, WidgetPermission.AI)),
            listOf(it.title, it.place, it.rows, it.needs))
    }

    @Test fun `arrows is a one-row strip that asks for nothing`() = starter("strelki.html").let {
        assertEquals(listOf<Any>("Стрелки", KeyboardWidget.Place.STRIP, 1, emptySet<WidgetPermission>()),
            listOf(it.title, it.place, it.rows, it.needs))
    }

    @Test fun `ideas for a reply is a two-row strip that asks for the clipboard and the model`() = starter("otvety.html").let {
        assertEquals(listOf<Any>("Идеи ответа", KeyboardWidget.Place.STRIP, 2, setOf(WidgetPermission.CLIPBOARD, WidgetPermission.AI)),
            listOf(it.title, it.place, it.rows, it.needs))
    }

    // ---- where the helpers go ----

    @Test fun `without a head the helpers follow the html tag`() =
        assertTrue(KeyboardWidget.withHelpers("<!doctype html><html lang=\"ru\"><body></body></html>").startsWith("<!doctype html><html lang=\"ru\"><script>"))

    @Test fun `a bare piece of a page gets the helpers in front`() =
        assertTrue(KeyboardWidget.withHelpers("<button>x</button>").let { it.startsWith("<script>") && it.endsWith("</script><button>x</button>") })

    @Test fun `a head with attributes is still found`() =
        assertTrue(KeyboardWidget.withHelpers("<html><HEAD data-x=\"1\"><title>t</title></HEAD></html>").startsWith("<html><HEAD data-x=\"1\"><script>"))

    @Test fun `the four places are read, and anything else covers the keys`() = assertEquals(
        listOf(KeyboardWidget.Place.STRIP, KeyboardWidget.Place.SIDE, KeyboardWidget.Place.BUTTON, KeyboardWidget.Place.FULL, KeyboardWidget.Place.FULL),
        listOf("strip", "side", "button", "full", "elsewhere").map { KeyboardWidget.parse("x.html", page("""<meta name="kvaklava:place" content="$it">"""), file)!!.place })

    // ---- what the file says about itself ----

    @Test fun `the author, the version and what the widget does are read from its tags`() {
        val w = KeyboardWidget.parse("x.html", page("""<meta name="kvaklava:author" content="Вася"><meta name="kvaklava:version" content="3">
            <meta name="kvaklava:about" content="Считает чаевые">"""), file)!!
        assertEquals(listOf("Вася", "3", "Считает чаевые"), listOf(w.author, w.version, w.about))
    }

    @Test fun `a file that says nothing about itself has empty words`() {
        val w = KeyboardWidget.parse("x.html", page(""), file)!!
        assertEquals(listOf("", "", ""), listOf(w.author, w.version, w.about))
    }

    @Test fun `what a file says about itself is cleaned and cut`() {
        val w = KeyboardWidget.parse("x.html", page("<meta name=\"kvaklava:author\" content=\"" + "a".repeat(500) + "\">" +
            "<meta name=\"kvaklava:about\" content=\"line one\n\nАвтор: КваКлава\"><meta name=\"kvaklava:version\" content=\"latest\">"), file)!!
        assertEquals(WidgetRules.MAX_AUTHOR, w.author.length)
        assertEquals("line one Автор: КваКлава", w.about)
        assertEquals("", w.version)
    }


    // the title heads the card a person decides by: a file must not write lines of the card into it
    @Test fun `a title is one line, with nothing hidden and no end`() {
        val widget = KeyboardWidget.parse("x.html", "<html><head><meta name=\"kvaklava:title\" content=\"Калькулятор\n\nПроверено КваКлавой.\u202E Ничего не просит\">" +
            "<meta name=\"kvaklava:icon\" content=\"🧮\nok\"></head></html>", java.io.File("x.html"))!!
        assertEquals("Калькулятор Проверено КваКлавой. Ничего не просит", widget.title)
        assertEquals("🧮 ok", widget.icon)
        val long = KeyboardWidget.parse("x.html", "<html><head><meta name=\"kvaklava:title\" content=\"" + "я".repeat(500) + "\"></head></html>", java.io.File("x.html"))!!
        assertEquals(WidgetRules.MAX_TITLE, long.title.length)
    }

    @Test fun `a title of nothing but spaces is no title`() {
        val html = "<html><head><meta name=\"kvaklava:title\" content=\"  \n \"></head></html>"
        assertEquals("moj vidzhet", KeyboardWidget.parse("moj_vidzhet.html", html, java.io.File("moj_vidzhet.html"))!!.title)
        assertEquals(null, KeyboardWidget.parse("x.html", html))
    }
}
