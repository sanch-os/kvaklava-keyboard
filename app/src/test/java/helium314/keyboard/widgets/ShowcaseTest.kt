// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import android.content.Context
import android.net.Uri
import helium314.keyboard.ai.HttpResponse
import helium314.keyboard.ai.HttpTransport
import helium314.keyboard.widgets.WidgetOrigin.Kind
import helium314.keyboard.widgets.WidgetOrigin.Origin
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Sending a widget to the showcase: who may, who the sender is, and what each answer of the server tells the person. */
@RunWith(RobolectricTestRunner::class)
class ShowcaseTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    // ---- the sender ----

    @Test fun `the sender is made once and kept`() {
        val first = Showcase.senderId(context)
        assertEquals(first, Showcase.senderId(context))
        assertTrue(Regex("^[A-Za-z0-9_-]{32}$").matches(first), first)
    }

    @Test fun `two phones get two senders`() {
        val first = Showcase.senderId(context)
        context.getSharedPreferences("kvaklava_showcase", Context.MODE_PRIVATE).edit().clear().commit()
        assertNotEquals(first, Showcase.senderId(context))
    }

    // ---- who may send ----

    @Test fun `only a widget the frog made on this phone may be sent`() {
        assertTrue(Showcase.maySend(Origin(Kind.FROG)))
        for (kind in listOf(Kind.APP, Kind.OUTSIDE, Kind.UNKNOWN, Kind.SHOWCASE)) assertFalse(Showcase.maySend(Origin(kind)), kind.name)
        assertFalse(Showcase.maySend(Origin(Kind.OUTSIDE, changedByFrog = true)), "someone else's widget the frog changed")
    }

    @Test fun `a widget from the showcase says so`() = assertEquals("из витрины", WidgetOrigin.label(Origin(Kind.SHOWCASE)))

    @Test fun `a build with no server has no showcase`() {
        assertNull(Showcase.base(""))
        assertEquals("http://10.0.2.2:8787", Showcase.base("http://10.0.2.2:8787/"))
    }

    // ---- the server's answers ----

    private class Fixed(val code: Int? = null) : HttpTransport {
        var url = ""
        var body = ""
        override fun post(url: String, headers: Map<String, String>, contentType: String, body: ByteArray): HttpResponse {
            this.url = url
            this.body = body.toString(Charsets.UTF_8)
            return HttpResponse(code ?: throw IOException("no network"), "{}")
        }
        override fun get(url: String, headers: Map<String, String>) = throw UnsupportedOperationException()
        override fun delete(url: String, headers: Map<String, String>) = throw UnsupportedOperationException()
    }

    private fun send(code: Int?) = ShowcaseClient(Fixed(code), "https://api.example").send("<html></html>", "sender-aaaaaaaaaaaaaaaa")

    @Test fun `the file and the sender go to the showcase address`() {
        val fake = Fixed(202)
        ShowcaseClient(fake, "https://api.example").send("<html>я</html>", "sender-aaaaaaaaaaaaaaaa")
        assertEquals("https://api.example/v1/showcase", fake.url)
        val sent = Json.parseToJsonElement(fake.body).jsonObject
        assertEquals("<html>я</html>", sent["file"]!!.jsonPrimitive.content)
        assertEquals("sender-aaaaaaaaaaaaaaaa", sent["sender"]!!.jsonPrimitive.content)
    }

    @Test fun `each answer tells the person what happened`() {
        val lines = listOf(202, 400, 413, 429, 503, 500, null).associateWith { Showcase.line(send(it)) }
        assertEquals("Отправлено. Появится после проверки", lines[202])
        assertEquals("Витрина не приняла файл", lines[400])
        assertEquals("Витрина не приняла файл: он больше 300 КБ", lines[413])
        assertEquals("На сегодня хватит: 3 виджета в день", lines[429])
        assertEquals("Витрина занята, попробуй завтра", lines[503])
        assertEquals("Витрина занята, попробуй завтра", lines[500])
        assertEquals("Нет интернета", lines[null])
    }

    @Test fun `the answers are the kinds the keyboard knows`() {
        assertEquals(SendResult.Sent, send(202))
        assertEquals(SendResult.TooMany, send(429))
        assertEquals(SendResult.Busy, send(503))
        assertEquals(SendResult.Offline, send(null))
        assertTrue(send(400) is SendResult.Refused)
    }

    // ---- the list ----

    private val goodIndex = """{"widgets":[
        {"id":1,"version":2,"title":"Кубик","icon":"🎲","description":"Бросает кубик","author":"Аня","needs":[]},
        {"id":4,"version":1,"title":"Погода","icon":"⛅","description":"","author":"","needs":["internet"]}]}"""

    @Test fun `a good list is read`() {
        val list = Showcase.parseIndex(goodIndex)!!
        assertEquals(listOf(1, 4), list.map { it.id })
        assertEquals(Showcase.Entry(1, 2, "Кубик", "🎲", "Бросает кубик", "Аня", emptyList()), list[0])
        assertEquals(listOf("internet"), list[1].needs)
    }

    @Test fun `a broken, huge or strange list is no list`() {
        assertNull(Showcase.parseIndex("<html>502 Bad Gateway</html>"))
        assertNull(Showcase.parseIndex("[]"))
        assertNull(Showcase.parseIndex("""{"widgets":{}}"""))
        assertNull(Showcase.parseIndex("""{"widgets":[""" + (1..501).joinToString(",") { """{"id":$it,"version":1,"title":"x"}""" } + "]}"))
        assertNull(Showcase.parseIndex("""{"widgets":[],"pad":"""" + "x".repeat(1_000_001) + "\"}"))
    }

    @Test fun `an entry that makes no sense is left out, and words are cleaned`() {
        val list = Showcase.parseIndex("""{"widgets":[{"id":"1","version":1,"title":"x"},{"id":2,"version":0,"title":"y"},
            {"id":3,"version":1,"title":""},{"id":5,"version":1,"title":" Длинное\nназвание ","icon":"🧩🧩🧩🧩🧩"}]}""")!!
        assertEquals(listOf(5), list.map { it.id })
        assertEquals("Длинное название", list[0].title)
    }

    // ---- links ----

    @Test fun `a showcase link gives the widget's number`() {
        assertEquals(12, Showcase.idFromLink(Uri.parse("https://kva-klava.xyz/vidzhety/12")))
        assertEquals(7, Showcase.idFromLink(Uri.parse("kvaklava://vidzhety/7")))
    }

    @Test fun `any other link gives nothing`() {
        for (link in listOf("https://evil.example/vidzhety/12", "http://kva-klava.xyz/vidzhety/12", "https://kva-klava.xyz/admin/vidzhety/12",
            "https://kva-klava.xyz/vidzhety/12/report", "https://kva-klava.xyz/vidzhety/abc", "https://kva-klava.xyz/vidzhety/0",
            "https://kva-klava.xyz.evil.example/vidzhety/12", "kvaklava://other/7", "content://x/vidzhety/1"))
            assertNull(Showcase.idFromLink(Uri.parse(link)), link)
    }

    // ---- updates ----

    private fun entry(id: Int, version: Int) = Showcase.Entry(id, version, "w$id", "🧩", "", "", emptyList())

    @Test fun `a higher version is an update, the same or lower is not`() =
        assertEquals(listOf(entry(1, 2)), Showcase.updates(mapOf(1 to 1, 2 to 3), listOf(entry(1, 2), entry(2, 3), entry(3, 5))))

    private fun page(title: String) = "<html><head><meta name=\"kvaklava:title\" content=\"$title\"></head><body>x</body></html>"

    @Test fun `only widgets that came from the showcase are checked for updates`() {
        val fromShowcase = KeyboardWidget.addUserWidget(context, "vitrina_1.html", page("Кубик").toByteArray())!!
        WidgetOrigin.setShowcase(context, fromShowcase)
        Showcase.remember(context, fromShowcase, entry(1, 2))
        val frog = KeyboardWidget.addUserWidget(context, "vitrina_9.html", page("Мой").toByteArray())!!
        Showcase.remember(context, frog, entry(9, 1))
        WidgetOrigin.setMade(context, frog)
        assertEquals(mapOf(1 to 2), Showcase.installed(context, KeyboardWidget.all(context)))
    }

    @Test fun `a widget changed since it came is said to be changed`() {
        val widget = KeyboardWidget.addUserWidget(context, "vitrina_3.html", page("Кубик").toByteArray())!!
        WidgetOrigin.setShowcase(context, widget)
        Showcase.remember(context, widget, entry(3, 1))
        assertFalse(Showcase.changed(context, widget))
        widget.userFile!!.writeText(page("Кубик!"))
        assertTrue(Showcase.changed(context, widget))
    }

    // ---- fetching ----

    private class Gets(val answers: Map<String, HttpResponse>) : HttpTransport {
        val posted = mutableListOf<Pair<String, String>>()
        override fun post(url: String, headers: Map<String, String>, contentType: String, body: ByteArray): HttpResponse {
            posted += url to body.toString(Charsets.UTF_8)
            return answers[url] ?: throw IOException("no network")
        }
        override fun get(url: String, headers: Map<String, String>) = answers[url] ?: throw IOException("no network")
        override fun delete(url: String, headers: Map<String, String>) = throw UnsupportedOperationException()
    }

    @Test fun `a file is taken only when the server gave it whole and small`() {
        val client = ShowcaseClient(Gets(mapOf(
            "https://a/v1/showcase/1.html" to HttpResponse(200, "<html>1</html>"),
            "https://a/v1/showcase/2.html" to HttpResponse(404, "{}"),
            "https://a/v1/showcase/3.html" to HttpResponse(200, "x".repeat(300_001)),
        )), "https://a")
        assertEquals("<html>1</html>", client.file(1))
        assertNull(client.file(2))
        assertNull(client.file(3))
        assertNull(client.file(4), "no network")
    }

    @Test fun `the list is fetched, and nothing when the server is away`() {
        assertEquals("{}", ShowcaseClient(Gets(mapOf("https://a/v1/showcase/index.json" to HttpResponse(200, "{}"))), "https://a").index())
        assertNull(ShowcaseClient(Gets(emptyMap()), "https://a").index())
        assertNull(ShowcaseClient(Gets(mapOf("https://a/v1/showcase/index.json" to HttpResponse(500, "{}"))), "https://a").index())
    }

    @Test fun `a complaint carries the widget's number and the sender`() {
        val fake = Gets(mapOf("https://a/v1/showcase/5/report" to HttpResponse(204, "")))
        assertTrue(ShowcaseClient(fake, "https://a").report(5, "sender-aaaaaaaaaaaaaaaa"))
        assertEquals("https://a/v1/showcase/5/report", fake.posted.single().first)
        assertTrue("sender-aaaaaaaaaaaaaaaa" in fake.posted.single().second)
        assertFalse(ShowcaseClient(Gets(emptyMap()), "https://a").report(5, "sender-aaaaaaaaaaaaaaaa"))
    }

    // ---- once a day, and words for the list ----

    @Test fun `the list is looked at once a day, and again when the clock went back`() {
        val now = 1_800_000_000_000L
        assertTrue(Showcase.due(0, now))
        assertFalse(Showcase.due(now - 3_600_000, now))
        assertTrue(Showcase.due(now - 25 * 3_600_000L, now))
        assertTrue(Showcase.due(now + 3_600_000, now))
    }

    @Test fun `a version the person put off is not offered again, a newer one is`() {
        val ups = listOf(entry(1, 2), entry(2, 5))
        assertEquals(listOf(entry(2, 5)), Showcase.notPutOff(ups, mapOf(1 to 2, 2 to 4)))
    }

    @Test fun `the list says what a widget will ask for, the internet first`() {
        assertEquals("Ничего не просит", Showcase.needsLine(emptyList()))
        assertEquals("⚠ Попросит: интернет, читать текст", Showcase.needsLine(listOf("text", "internet")))
        assertEquals("Попросит: читать текст, календарь", Showcase.needsLine(listOf("text", "calendar")))
    }
}
