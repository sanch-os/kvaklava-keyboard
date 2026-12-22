// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WidgetCheckTest {
    /** a correct small widget, with [head] and [script] added */
    private fun page(head: String = "", script: String = "", body: String = "") = """
        <!doctype html><html><head><meta name="kvaklava:title" content="T">$head</head>
        <body><button onclick="KvaKlava.close()">x</button>$body<script>$script</script></body></html>
    """.trimIndent()

    private fun found(html: String) = WidgetCheck.problems(html)
    private fun assertFinds(part: String, html: String) = found(html).let { assertTrue(it.any { p -> part in p }, "$part not in $it") }

    @Test fun `a correct widget has no problems`() = assertEquals(emptyList(), found(page()))

    @Test fun `the widgets that come with the app have no problems`() =
        listOf("napishi.html", "perevodchik.html", "ispravit.html", "strelki.html", "otvety.html", "kubik.html", "frazy.html").forEach {
            assertEquals(emptyList(), found(java.io.File("src/main/assets/widgets-starter/$it").readText()), it)
        }

    @Test fun `a missing title tag is found`() =
        assertFinds("kvaklava:title", "<html><body><button onclick=\"KvaKlava.close()\">x</button></body></html>")

    @Test fun `a widget that cannot be closed is found`() =
        assertFinds("KvaKlava.close", "<html><head><meta name=\"kvaklava:title\" content=\"T\"></head><body><button>x</button></body></html>")

    @Test fun `a call the keyboard does not have is found by its name`() =
        assertFinds("KvaKlava.paste does not exist", page(script = "KvaKlava.paste('x')"))

    @Test fun `every real call is known`() = assertEquals(emptyList(),
        // all but the line a button widget says: a widget with a page has no use for it, see the button's tests below
        found(page(script = WidgetCheck.BRIDGE.filter { it != "note" }.joinToString(";") { "KvaKlava.$it" }, head = "<meta name=\"kvaklava:needs\" content=\"internet, ai, microphone, text, clipboard, send, calendar\">")))

    @Test fun `the list of calls is the keyboard's own`() {
        val bridge = Class.forName("helium314.keyboard.widgets.WidgetBridge")
        val real = bridge.declaredMethods.filter { it.isAnnotationPresent(android.webkit.JavascriptInterface::class.java) }.map { it.name }.toSet()
        assertEquals(real, WidgetCheck.BRIDGE)
    }

    @Test fun `an unknown word in needs is found`() =
        assertFinds("\"camera\"", page(head = "<meta name=\"kvaklava:needs\" content=\"ai, camera\">"))

    @Test fun `a word the keyboard cannot give yet is found`() =
        assertFinds("\"location\"", page(head = "<meta name=\"kvaklava:needs\" content=\"location\">"))

    @Test fun `asking the model without the word ai is found`() = assertFinds("lacks the word ai", page(script = "kvaAsk('a','b')"))

    @Test fun `listening without the word microphone is found`() = assertFinds("lacks the word microphone", page(script = "kvaListen()"))

    @Test fun `reading the text without the word text is found`() = assertFinds("lacks the word text", page(script = "kvaText()"))

    @Test fun `reading the clipboard without its word is found`() = assertFinds("lacks the word clipboard", page(script = "kvaClipboard()"))

    @Test fun `sending without its word is found`() = assertFinds("lacks the word send", page(script = "kvaSend()"))

    @Test fun `the network without its word is found`() = assertFinds("lacks the word internet", page(script = "kvaGet('https://a.b')"))

    @Test fun `a helper with its word is fine`() =
        assertEquals(emptyList(), found(page(head = "<meta name=\"kvaklava:needs\" content=\"ai\">", script = "kvaAsk('a','b')")))

    @Test fun `the old internet tag still gives the network`() =
        assertEquals(emptyList(), found(page(head = "<meta name=\"kvaklava:internet\" content=\"yes\">", script = "kvaGet('https://a.b')")))

    @Test fun `localStorage is found`() = assertFinds("KvaKlava.save", page(script = "localStorage.setItem('a','b')"))

    @Test fun `fetch is found`() = assertFinds("kvaGet", page(script = "fetch('https://a.b').then(function(){})"))

    @Test fun `the keyboard's own fetch is not mistaken for it`() = assertEquals(emptyList(),
        found(page(head = "<meta name=\"kvaklava:needs\" content=\"internet\">", script = "KvaKlava.fetch('https://a.b','cb')")))

    @Test fun `an alert is found`() = assertFinds("alert", page(script = "alert('hi')"))

    @Test fun `a function of the page that only ends in alert is fine`() = assertEquals(emptyList(), found(page(script = "function showalert(){}; showalert()")))

    @Test fun `a text field is found`() = assertFinds("KvaKlava.typing", page(body = "<input id=\"q\" placeholder=\"…\">"))

    @Test fun `a textarea is found`() = assertFinds("KvaKlava.typing", page(body = "<textarea></textarea>"))

    @Test fun `a slider and a checkbox are fine`() =
        assertEquals(emptyList(), found(page(body = "<input type=\"range\" min=\"0\"><input type='checkbox'>")))

    @Test fun `an outside script is found`() = assertFinds("External", page(head = "<script src=\"https://cdn.example/x.js\"></script>"))

    @Test fun `an outside stylesheet is found`() = assertFinds("External", page(head = "<link rel=\"stylesheet\" href=\"https://cdn.example/x.css\">"))

    @Test fun `at most eight problems are reported`() =
        assertEquals(8, found(page(script = (1..20).joinToString(";") { "KvaKlava.nope$it()" })).size)

    // ---- a button widget ----

    private fun button(script: String) = """
        <!doctype html><html><head><meta name="kvaklava:title" content="T"><meta name="kvaklava:place" content="button"></head>
        <body><script>$script</script></body></html>
    """.trimIndent()

    @Test fun `a button widget that does its thing and closes has no problems`() =
        assertEquals(emptyList(), found(button("window.onKvaKlavaPress = function() { KvaKlava.insert('x'); KvaKlava.note('done'); KvaKlava.close() }")))

    @Test fun `a button widget with nothing to call on a press is found`() =
        assertFinds("onKvaKlavaPress", button("KvaKlava.insert('x'); KvaKlava.close()"))

    @Test fun `a button widget that never says it is done is found`() =
        assertFinds("KvaKlava.close", button("window.onKvaKlavaPress = function() { KvaKlava.insert('x') }"))

    @Test fun `a button widget asking for the keys is found`() =
        assertFinds("typing", button("window.onKvaKlavaPress = function() { KvaKlava.typing(true); KvaKlava.close() }"))

    @Test fun `a widget with a page that uses the button's line is found`() =
        assertFinds("KvaKlava.note", page(script = "KvaKlava.note('hi')"))
}
