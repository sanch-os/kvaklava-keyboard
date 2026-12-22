// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import helium314.keyboard.ai.ModelRole
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WidgetMakerTest {
    private val page = "<!doctype html><html><head><meta name=\"kvaklava:title\" content=\"T\"></head><body></body></html>"

    private fun widget(title: String, user: Boolean) =
        KeyboardWidget("$title.html", title, "🧩", KeyboardWidget.Place.FULL, if (user) File("$title.html") else null)

    // ---- what the model answered ----

    @Test fun `a page is a file`() = assertEquals(WidgetMaker.Reply.File(page), WidgetMaker.reply(page))

    @Test fun `a page wrapped in a sentence and fences is still the file`() =
        assertEquals(WidgetMaker.Reply.File(page), WidgetMaker.reply("Here it is:\n```html\n$page\n```"))

    @Test fun `a line starting with CANNOT is a refusal in the model's words`() =
        assertEquals(WidgetMaker.Reply.Cannot("Виджет не видит чужие сообщения. Могу сделать ответы на скопированное."),
            WidgetMaker.reply("  cannot:  Виджет не видит чужие сообщения.\nМогу сделать ответы на скопированное. "))

    @Test fun `a line starting with ASK is a question`() =
        assertEquals(WidgetMaker.Reply.Ask("Что должен делать виджет?"), WidgetMaker.reply("ASK: Что должен делать виджет?"))

    @Test fun `a refusal with no words is nothing`() = assertEquals(WidgetMaker.Reply.Nothing, WidgetMaker.reply("CANNOT:  "))

    @Test fun `plain talk is nothing`() = assertEquals(WidgetMaker.Reply.Nothing, WidgetMaker.reply("Sure, I can help with that."))

    @Test fun `a refusal is cut to 300 characters and a question to 200`() {
        assertEquals(300, (WidgetMaker.reply("CANNOT: " + "я".repeat(900)) as WidgetMaker.Reply.Cannot).words.length)
        assertEquals(200, (WidgetMaker.reply("ASK: " + "я".repeat(900)) as WidgetMaker.Reply.Ask).question.length)
    }

    // ---- what the model is told ----

    @Test fun `the rules teach both one-line answers`() {
        val rules = WidgetMaker.systemFor(change = false, mayAsk = true)
        assertTrue("CANNOT:" in rules && "ASK:" in rules)
    }

    @Test fun `after an answer the model is told not to ask again`() {
        assertTrue("Do not ask again" in WidgetMaker.systemFor(change = false, mayAsk = false))
        assertTrue("Do not ask again" !in WidgetMaker.systemFor(change = false, mayAsk = true))
    }

    @Test fun `a change is told to keep the rest of the file`() =
        assertTrue("CHANGE an existing widget" in WidgetMaker.systemFor(change = true, mayAsk = true))

    @Test fun `the fix request carries the file and what was found`() {
        val user = WidgetMaker.fixUser(page, listOf("KvaKlava.paste does not exist.", "boom (line 3)"))
        assertTrue(page in user && "KvaKlava.paste does not exist." in user && "boom (line 3)" in user && "<problems>" in user)
    }

    @Test fun `the answer round carries the first words, the question and the answer`() {
        val user = WidgetMaker.answerUser("сделай виджет", "Какой?", "с котиками")
        assertTrue("сделай виджет" in user && "Какой?" in user && "с котиками" in user)
    }

    // ---- which model writes ----

    @Test fun `the smart model writes widgets when one is pinned`() =
        assertEquals("big", WidgetMaker.modelFor(mapOf(ModelRole.SMART to "big", ModelRole.FAST to "small"), "small"))

    @Test fun `without a smart model the frog's own model writes`() =
        assertEquals("small", WidgetMaker.modelFor(mapOf(ModelRole.FAST to "small"), "small"))

    @Test fun `a blank smart model does not count`() = assertEquals("small", WidgetMaker.modelFor(mapOf(ModelRole.SMART to "  "), "small"))

    // ---- which widget the words are about ----

    @Test fun `the person's open widget is the one`() {
        val cats = widget("Котики", user = true)
        assertEquals(cats, WidgetMaker.pick(listOf(widget("Погода", true), cats), cats, "сделай кнопки больше в виджете"))
    }

    @Test fun `an open built-in widget can be the one`() {
        val calc = widget("Калькулятор", user = false)
        assertEquals(calc, WidgetMaker.pick(listOf(calc), calc, "добавь в этот виджет проценты"))
    }

    @Test fun `with a copy of the open built-in, the copy is the one`() {
        val calc = widget("Калькулятор", user = false)
        val mine = widget("Калькулятор (мой)", user = true)
        assertEquals(mine, WidgetMaker.pick(listOf(calc, mine), calc, "добавь в этот виджет проценты"))
    }

    @Test fun `a built-in can be named`() {
        val calc = widget("Калькулятор", user = false)
        assertEquals(calc, WidgetMaker.pick(listOf(calc, widget("Котики", true)), null, "добавь в калькулятор проценты"))
    }

    @Test fun `between a built-in and the person's copy of it the copy wins`() {
        val calc = widget("Калькулятор", user = false)
        val mine = widget("Калькулятор (мой)", user = true)
        assertEquals(mine, WidgetMaker.pick(listOf(calc, mine), null, "поправь виджет калькулятор"))
    }

    @Test fun `a title in another case of the word still matches`() {
        val cats = widget("Котики", user = true)
        assertEquals(cats, WidgetMaker.pick(listOf(cats), null, "поправь виджет с котиками"))
    }

    @Test fun `no title in the words means no widget`() = assertNull(WidgetMaker.pick(listOf(widget("Котики", true)), null, "поправь виджет"))

    // ---- a widget asked by its name, without the word "виджет" ----

    @Test fun `add to the calculator names the calculator`() =
        assertTrue(WidgetMaker.namesWidget("Добавь в калькулятор проценты", listOf("Музыка", "Калькулятор")))

    @Test fun `the person's copy is named by the same word`() =
        assertTrue(WidgetMaker.namesWidget("убери из калькулятора скобки", listOf("Калькулятор (мой)")))

    @Test fun `a message that only mentions a widget's name is not a request`() =
        assertTrue(!WidgetMaker.namesWidget("привет, добавь в калькулятор проценты", listOf("Калькулятор")))

    @Test fun `a request without in or from before the name is not taken`() =
        assertTrue(!WidgetMaker.namesWidget("убери музыку", listOf("Музыка")))

    @Test fun `another word is not a widget's name`() =
        assertTrue(!WidgetMaker.namesWidget("добавь в календарь встречу", listOf("Калькулятор")))

    @Test fun `a short title is not enough to take the words`() =
        assertTrue(!WidgetMaker.namesWidget("добавь в да или нет", listOf("Да")))

    @Test fun `into the widget is heard in Russian`() = assertTrue(WidgetMaker.isChange("добавь в виджет калькулятор проценты"))

    // ---- a copy gets its own title ----

    @Test fun `the title tag is rewritten`() = assertEquals(
        "<meta name=\"kvaklava:title\" content=\"Калькулятор (мой)\">",
        WidgetMaker.withTitle("<meta name=\"kvaklava:title\" content=\"Калькулятор\">", "Калькулятор (мой)"))

    @Test fun `the title tag is rewritten with the attributes the other way round`() = assertEquals(
        "<meta content='A (мой)' name='kvaklava:title'>", WidgetMaker.withTitle("<meta content='A' name='kvaklava:title'>", "A (мой)"))

    @Test fun `a page without a title tag gets one`() =
        assertEquals("T2", KeyboardWidget.parse("x.html", WidgetMaker.withTitle("<html><head></head><body><button>x</button></body></html>", "T2"))!!.title)

    @Test fun `quotes in a title cannot break out of the tag`() =
        assertEquals("A", KeyboardWidget.parse("x.html", WidgetMaker.withTitle(page, "A\"><script>"))!!.title.take(1))

    // ---- which words are a request about a widget ----

    @Test fun `asking for a new widget is heard`() {
        for (words in listOf(
            "сделай виджет с курсом доллара", "Создай мне виджет для заметок", "придумай какой-нибудь виджет", "напиши виджет таймер",
            "собери виджет погоды", "добавь виджет с котиками", "make a widget that counts words", "Create widget for tips", "build me a widget",
        )) assertTrue(WidgetMaker.isCreate(words) && WidgetMaker.isAbout(words), words)
    }

    @Test fun `asking to change a widget is heard`() {
        for (words in listOf(
            "поправь виджет монетка, кнопки побольше", "измени этот виджет", "исправь в виджете цвет", "переделай виджет",
            "убери из виджета кнопку", "поменяй цвет в виджете", "fix the widget", "change this widget to dark", "добавь в виджет калькулятор проценты",
        )) assertTrue(WidgetMaker.isChange(words) && WidgetMaker.isAbout(words), words)
    }

    @Test fun `asking to put a widget back is heard`() {
        for (words in listOf(
            "верни виджет как был", "откати виджет монетка", "отмени изменения виджета", "виджет монетка верни назад",
            "undo the widget change", "revert the widget",
        )) assertTrue(WidgetMaker.isRevert(words) && WidgetMaker.isAbout(words), words)
    }

    @Test fun `ordinary dictation is not a request`() {
        for (words in listOf(
            "Привет, как дела?", "Я сделал домашку и иду гулять", "Купи хлеб и молоко", "Этот день был хорошим", "добавь меня в чат",
            "верни мне книгу завтра", "Make sure to call me back", "",
        )) assertTrue(!WidgetMaker.isAbout(words), words)
    }

    @Test fun `a new widget is not mistaken for putting one back`() =
        assertTrue(!WidgetMaker.isRevert("сделай виджет с курсом доллара") && !WidgetMaker.isCreate("верни виджет как был"))

    @Test fun `only the first 300 characters are listened to`() =
        assertTrue(!WidgetMaker.isAbout("о".repeat(300) + " сделай виджет"))

    /** A weakness on record, not a wish: a dictated message with a request verb and the word "виджет" near it is taken for a request. */
    @Test fun `a message that tells someone about a widget is still taken for a request`() =
        assertTrue(WidgetMaker.isAbout("Напиши Маше, что виджет погоды сломался"))

    // ---- any tag of the file ----

    @Test fun `a tag the page lacks is added to its head`() {
        val page = WidgetMaker.withMeta("<html><head></head><body><button>x</button></body></html>", "author", "Вася")
        assertEquals("Вася", KeyboardWidget.parse("x.html", page, java.io.File("x.html"))!!.author)
        assertTrue(page.indexOf("kvaklava:author") < page.indexOf("</head>"))
    }

    @Test fun `a tag the page has is changed in its place`() = assertEquals(
        "<meta name=\"kvaklava:version\" content=\"4\">", WidgetMaker.withMeta("<meta name=\"kvaklava:version\" content=\"3\">", "version", "4"))

    @Test fun `a tag's value cannot break out of its tag and reads back as it was`() {
        val page = WidgetMaker.withMeta("<html><head></head><body><button>x</button></body></html>", "author", "Вася & \"Ко\"><script>")
        assertTrue("<script>" !in page.substringBefore("</head>"))
        assertEquals("Вася & \"Ко\"><script>", KeyboardWidget.parse("x.html", page, java.io.File("x.html"))!!.author)
    }

    @Test fun `a fix of a widget just written keeps its version, a change asked by the person raises it`() {
        assertTrue("Keep kvaklava:version as it is" in WidgetMaker.fixSystem)
        assertTrue("raise kvaklava:version by one" in WidgetMaker.changeSystem.replace(Regex("\\s+"), " "))
    }
}
