// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import android.content.Context
import helium314.keyboard.widgets.WidgetIncoming.Kind
import helium314.keyboard.widgets.WidgetIncoming.Line
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the person is shown about a widget file before it is added. */
@RunWith(RobolectricTestRunner::class)
class WidgetIncomingTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private fun page(head: String) = "<html><head>$head</head><body><button onclick=\"KvaKlava.close()\">x</button></body></html>"
    private fun widget(head: String) = KeyboardWidget.parse("x.html", page(head), java.io.File("x.html"))!!
    private val trust = Line("Виджет — это программа. Добавляй, если доверяешь тому, кто прислал.")

    @Test fun `a file that says everything about itself`() = assertEquals(
        listOf(
            Line("Что делает (так написано в файле): «Считает чаевые»"),
            Line("Автор (так написано в файле): Вася · версия 3"),
            Line("Открывается полоской над буквами."),
            Line("Просит: интернет, нейросеть. Спросим, когда откроешь."),
            trust,
        ),
        WidgetIncoming.lines(widget("""<meta name="kvaklava:title" content="Чаевые"><meta name="kvaklava:about" content="Считает чаевые">
            <meta name="kvaklava:author" content="Вася"><meta name="kvaklava:version" content="3"><meta name="kvaklava:place" content="strip">
            <meta name="kvaklava:needs" content="ai, internet">"""), replaces = null, problems = 0))

    @Test fun `a file that says nothing about itself`() = assertEquals(
        listOf(Line("Что делает — в файле не написано."), Line("Автор не указан."), Line("Открывается на месте клавиш."), Line("Ничего не просит."), trust),
        WidgetIncoming.lines(widget(""), replaces = null, problems = 0))

    @Test fun `a version without an author is still shown`() =
        assertEquals(Line("Автор не указан · версия 2"), WidgetIncoming.lines(widget("""<meta name="kvaklava:version" content="2">"""), null, 0)[1])

    @Test fun `each place is said in words`() = assertEquals(
        listOf("Открывается на месте клавиш.", "Открывается столбиком сбоку от букв.", "Открывается полоской над буквами.",
            "Это кнопка в верхней полоске: одно нажатие — одно действие."),
        listOf("full", "side", "strip", "button").map { WidgetIncoming.lines(widget("""<meta name="kvaklava:place" content="$it">"""), null, 0)[2].text })

    @Test fun `what could leave the phone if everything is allowed is said in red`() {
        val lines = WidgetIncoming.lines(widget("""<meta name="kvaklava:needs" content="internet, text, microphone">"""), null, 0)
        assertEquals(
            listOf(Line("Если разрешишь всё: сможет отправить в интернет то, что ты пишешь.", Kind.WARN),
                Line("Если разрешишь всё: сможет отправить в интернет то, что ты говоришь.", Kind.WARN)),
            lines.filter { it.kind == Kind.WARN })
    }

    @Test fun `a file that takes the place of a widget the person has says so in red`() = assertTrue(
        Line("Заменит твой виджет «Фразы». Его память и разрешения пропадут.", Kind.WARN) in WidgetIncoming.lines(widget(""), replaces = "Фразы", problems = 0))

    @Test fun `a file that would stand beside a widget of the same name says so`() {
        val line = Line("У тебя уже есть виджет с таким названием. Этот встанет рядом.")
        assertTrue(line in WidgetIncoming.lines(widget(""), replaces = null, problems = 0, sameTitle = true))
        assertTrue(line !in WidgetIncoming.lines(widget(""), replaces = "x", problems = 0, sameTitle = true)) // it takes that one's place instead
        assertTrue(line !in WidgetIncoming.lines(widget(""), replaces = null, problems = 0))
    }

    @Test fun `a widget of the same name is found by its title, not its file`() {
        KeyboardWidget.addUserWidget(context, "in-title-file.html", page("""<meta name="kvaklava:title" content="Одно Имя">""").toByteArray())
        assertTrue(WidgetIncoming.sameTitle(context, " одно имя "))
        assertTrue(!WidgetIncoming.sameTitle(context, "Другое имя"))
    }

    @Test fun `remarks of the check are counted in red`() = assertTrue(
        Line("Проверка нашла замечания: 2. Виджет может работать не полностью.", Kind.WARN) in WidgetIncoming.lines(widget(""), null, problems = 2))

    @Test fun `the last line is always about trust`() =
        assertEquals(trust, WidgetIncoming.lines(widget("""<meta name="kvaklava:needs" content="internet, text">"""), "A", 3).last())

    @Test fun `what is said after adding`() {
        assertEquals("Виджет «Чаевые» добавлен. Нажми «+» в клавиатуре.", WidgetIncoming.done(widget("""<meta name="kvaklava:title" content="Чаевые">""")))
        assertEquals("Кнопка «Дата» добавлена. Её значок — в верхней полоске клавиатуры.",
            WidgetIncoming.done(widget("""<meta name="kvaklava:title" content="Дата"><meta name="kvaklava:place" content="button">""")))
    }

    // ---- reading the file without keeping it ----

    @Test fun `a file is read without being kept`() {
        val w = WidgetIncoming.read(context, "in-read.html", page("""<meta name="kvaklava:title" content="Читаю">""").toByteArray())!!
        assertEquals("Читаю", w.title)
        assertTrue(KeyboardWidget.all(context).none { it.title == "Читаю" })
    }

    @Test fun `what is not a page, or is too large, is no widget`() {
        assertNull(WidgetIncoming.read(context, "a.html", "just words".toByteArray()))
        assertNull(WidgetIncoming.read(context, "a.html", ("<html><body><div>" + "x".repeat(1_000_001)).toByteArray()))
    }

    @Test fun `the widget a file would take the place of is named`() {
        assertNull(WidgetIncoming.replaces(context, "in-new.html"))
        KeyboardWidget.addUserWidget(context, "in-old.html", page("""<meta name="kvaklava:title" content="Старый">""").toByteArray())
        assertEquals("Старый", WidgetIncoming.replaces(context, "in-old.html"))
        assertEquals("Старый", WidgetIncoming.replaces(context, "in-old.htm")) // kept under the same name
    }
}
