// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The frog making a widget: the checks, the one fix, the refusal, the one question, the redo. */
class AiControllerWidgetTest {
    private class Call(val model: String, val system: String, val user: String, val image: ByteArray? = null)

    /** answers from a queue; an exception in the queue is thrown instead */
    private class QueueBackend : AiBackend {
        val answers = ArrayDeque<Any>()
        val calls = mutableListOf<Call>()

        override suspend fun complete(model: String, system: String, user: String): String {
            calls += Call(model, system, user)
            return when (val next = answers.removeFirst()) { is Exception -> throw next; else -> next as String }
        }

        override suspend fun transcribe(model: String, wav: ByteArray, language: String?): String = "unused"

        override suspend fun completeWithImage(model: String, system: String, user: String, image: ByteArray, type: String): String {
            calls += Call(model, system, user, image)
            return when (val next = answers.removeFirst()) { is Exception -> throw next; else -> next as String }
        }
    }

    private fun page(mark: String) = "<!doctype html><html><head><meta name=\"kvaklava:title\" content=\"T\"></head><body>$mark</body></html>"

    private val ops = FakeEditorOps("")
    private val backend = QueueBackend()
    private val speech = FakeSpeech()
    private val states = mutableListOf<AiUiState>()
    private val config = AiConfig(
        baseUrl = "https://api.example.com/v1", apiKey = "k", model = "small", sttMode = SttMode.SYSTEM, sttModel = "",
        targetLanguage = "English", autoSend = false,
    )

    /** what the keyboard's check says about each file, by a mark in it */
    private val broken = mutableMapOf<String, List<String>>()
    private val saved = mutableListOf<Pair<String, AiController.WidgetTarget?>>()
    private val savedDoubt = mutableListOf<Boolean>()
    private var blocked: AiException? = null
    private var smart: String? = null
    private var left: Pair<Int, Int>? = null
    private var toChange: AiController.WidgetTarget? = null
    private var stepsBack: Pair<String, Int>? = null
    private var picture: ByteArray? = null

    private val controller = AiController(CoroutineScope(Dispatchers.Unconfined), object : AiController.Env {
        override fun config() = config
        override fun bridge() = EditorTextBridge(ops)
        override fun backend(config: AiConfig) = backend
        override fun speech(config: AiConfig, backend: AiBackend) = speech
        override fun canSend() = false
        override fun hasMicPermission() = true
        override fun speechLanguageTag() = "ru-RU"
        override fun widgetBlocked(): AiException? = blocked
        override suspend fun checkWidget(html: String) = broken.entries.firstOrNull { it.key in html }?.value.orEmpty()
        override fun saveWidget(html: String, changed: AiController.WidgetTarget?, doubt: Boolean): String? {
            saved += html to changed
            savedDoubt += doubt
            return "T"
        }
        override fun widgetModel() = smart ?: config.model
        override fun widgetsLeft() = left
        override fun widgetToChange(words: String) = toChange
        override fun revertWidget(words: String) = stepsBack
        override fun namesWidget(words: String) = "калькулятор" in words
        override fun takeWidgetPicture() = picture?.let { it to "image/jpeg" }.also { picture = null }
    }) { states += it }

    private fun say(text: String) { controller.start(); speech.listener!!.onFinal(text) }
    private fun done() = states.last() as AiUiState.Done
    private fun failure() = (states.last() as AiUiState.Failed).error

    // --- a widget from a picture ---

    @Test fun `a picture picked for the frog goes with the next new widget, once`() {
        picture = byteArrayOf(7, 7)
        backend.answers += page("seen")
        say("сделай виджет как на картинке")
        assertEquals(listOf(7.toByte(), 7.toByte()), backend.calls.single().image?.toList())
        assertTrue("picture" in backend.calls.single().user)
        backend.answers += page("plain")
        say("сделай виджет с котиками")
        assertNull(backend.calls[1].image)
    }

    @Test fun `a model that refuses the picture is named as one that cannot see`() {
        picture = byteArrayOf(1)
        backend.answers += AiException.Server(400, "image input is not supported by this model")
        say("сделай виджет как на картинке")
        assertTrue(failure() is AiException.NoPictures)
    }

    @Test fun `a change of a widget leaves the picture for a new one`() {
        picture = byteArrayOf(1)
        toChange = AiController.WidgetTarget("t.html", page("old"))
        backend.answers += page("new")
        say("поправь виджет, кнопки крупнее")
        assertNull(backend.calls.single().image)
        assertTrue(picture != null)
    }

    // --- the check and the one fix ---

    @Test fun `a widget that passes the check costs one request`() {
        backend.answers += page("good")
        say("сделай виджет с котиками")
        assertEquals(1, backend.calls.size)
        assertEquals(listOf(page("good")), saved.map { it.first })
        assertFalse(done().widgetDoubt)
        assertEquals("T", done().widget)
    }

    @Test fun `a widget that fails the check is sent back once with what was found`() {
        broken["bad"] = listOf("KvaKlava.paste does not exist.")
        backend.answers += page("bad")
        backend.answers += page("fixed")
        say("сделай виджет с котиками")
        assertEquals(2, backend.calls.size)
        assertTrue("KvaKlava.paste does not exist." in backend.calls[1].user && page("bad") in backend.calls[1].user)
        assertEquals(listOf(page("fixed")), saved.map { it.first })
        assertFalse(done().widgetDoubt)
        assertEquals(listOf(false), savedDoubt)
    }

    @Test fun `a fix that is still broken is kept and the person is told`() {
        broken["bad"] = listOf("boom")
        broken["worse"] = listOf("boom again")
        backend.answers += page("bad")
        backend.answers += page("worse")
        say("сделай виджет с котиками")
        assertEquals(2, backend.calls.size) // one fix, never a second
        assertEquals(listOf(page("worse")), saved.map { it.first })
        assertTrue(done().widgetDoubt)
        assertEquals(listOf(true), savedDoubt) // the bar above the widget says so too, after the frog's screen is gone
    }

    @Test fun `when the fix request fails the first file is kept`() {
        broken["bad"] = listOf("boom")
        backend.answers += page("bad")
        backend.answers += AiException.Network(RuntimeException("offline"))
        say("сделай виджет с котиками")
        assertEquals(listOf(page("bad")), saved.map { it.first })
        assertTrue(done().widgetDoubt)
    }

    @Test fun `when the fix request breaks in a way nobody planned for the first file is kept`() {
        broken["bad"] = listOf("boom")
        backend.answers += page("bad")
        backend.answers += IllegalStateException("surprise")
        say("сделай виджет с котиками")
        assertEquals(listOf(page("bad")), saved.map { it.first })
        assertTrue(done().widgetDoubt)
    }

    @Test fun `when the fix brings no file the first file is kept`() {
        broken["bad"] = listOf("boom")
        backend.answers += page("bad")
        backend.answers += "Sorry, I cannot fix that."
        say("сделай виджет с котиками")
        assertEquals(listOf(page("bad")), saved.map { it.first })
        assertTrue(done().widgetDoubt)
    }

    // --- an honest no ---

    @Test fun `what a widget cannot do is said in the model's words and nothing is saved`() {
        backend.answers += "CANNOT: Виджет не видит чужие сообщения. Могу сделать ответы на скопированное."
        say("сделай виджет, который читает мои уведомления")
        assertEquals("Виджет не видит чужие сообщения. Могу сделать ответы на скопированное.", (failure() as AiException.WidgetCannot).words)
        assertTrue(saved.isEmpty())
    }

    @Test fun `an answer that is neither a file nor a line of the two kinds is an error`() {
        backend.answers += "Sure!"
        say("сделай виджет с котиками")
        assertTrue(failure() is AiException.BadResponse)
    }

    // --- one question ---

    @Test fun `an unclear request gets one question and nothing is saved yet`() {
        backend.answers += "ASK: Что должен делать виджет?"
        say("сделай виджет")
        assertEquals("Что должен делать виджет?", done().question)
        assertNull(done().widget)
        assertTrue(saved.isEmpty())
    }

    @Test fun `the answer goes to the model with the first words and the question, and it may not ask again`() {
        backend.answers += "ASK: Что должен делать виджет?"
        backend.answers += page("cats")
        say("сделай виджет")
        say("пусть показывает котиков")
        val second = backend.calls[1]
        assertTrue("сделай виджет" in second.user && "Что должен делать виджет?" in second.user && "пусть показывает котиков" in second.user)
        assertTrue("Do not ask again" in second.system)
        assertEquals(listOf(page("cats")), saved.map { it.first })
    }

    @Test fun `a second question is an error, not a loop`() {
        backend.answers += "ASK: Что должен делать виджет?"
        backend.answers += "ASK: А какого цвета?"
        say("сделай виджет")
        say("с котиками")
        assertTrue(failure() is AiException.BadResponse)
        assertEquals(2, backend.calls.size)
    }

    @Test fun `a question nobody answered is forgotten when the frog is closed`() {
        backend.answers += "ASK: Что должен делать виджет?"
        backend.answers += "Привет, как дела?"
        say("сделай виджет")
        controller.cancel()
        say("привет как дела")
        assertEquals("Привет, как дела?", ops.text) // ordinary dictation: the words went into the field
        assertTrue(saved.isEmpty())
    }

    @Test fun `the question about a change keeps the widget it was about`() {
        toChange = AiController.WidgetTarget("cats.html", page("old"))
        backend.answers += "ASK: Что поменять?"
        backend.answers += page("new")
        say("поправь виджет котики")
        toChange = null
        say("кнопки побольше")
        assertTrue(page("old") in backend.calls[1].user)
        assertEquals("cats.html", saved.single().second?.file)
    }

    // --- which model ---

    @Test fun `the smart model writes the widget and fixes it`() {
        smart = "big"
        broken["bad"] = listOf("boom")
        backend.answers += page("bad")
        backend.answers += page("fixed")
        say("сделай виджет с котиками")
        assertEquals(listOf("big", "big"), backend.calls.map { it.model })
    }

    @Test fun `ordinary dictation stays on the frog's own model`() {
        smart = "big"
        backend.answers += "Привет!"
        say("привет")
        assertEquals(listOf("small"), backend.calls.map { it.model })
    }

    // --- redo from the bar above a new widget ---

    @Test fun `after redo the words are a change to that widget whatever they say`() {
        backend.answers += page("bigger")
        controller.start()
        controller.redoNext(AiController.WidgetTarget("cats.html", page("old")))
        speech.listener!!.onFinal("кнопки побольше")
        assertTrue(page("old") in backend.calls.single().user && "кнопки побольше" in backend.calls.single().user)
        assertTrue("CHANGE an existing widget" in backend.calls.single().system)
        assertEquals("cats.html", saved.single().second?.file)
        assertEquals(WidgetNote.CHANGED, done().widgetNote)
    }

    @Test fun `a redo that was closed does not turn the next words into a change`() {
        backend.answers += "Привет!"
        controller.start()
        controller.redoNext(AiController.WidgetTarget("cats.html", page("old")))
        controller.cancel()
        say("привет")
        assertTrue(saved.isEmpty())
        assertEquals("Привет!", ops.text)
    }

    @Test fun `a redo nobody spoke does not catch the next recording`() {
        backend.answers += "Привет!"
        controller.start()
        controller.redoNext(AiController.WidgetTarget("cats.html", page("old")))
        speech.listener!!.onError(AiException.NoSpeech())
        say("привет")
        assertTrue(saved.isEmpty())
        assertEquals("Привет!", ops.text)
    }

    @Test fun `redo is only taken while the frog listens`() {
        controller.redoNext(AiController.WidgetTarget("cats.html", page("old")))
        assertFalse(controller.isRedo)
    }

    // --- built-in, steps back, what is left ---

    @Test fun `a changed built-in is reported as a new widget of the person`() {
        toChange = AiController.WidgetTarget("calculator.html", page("calc"), builtIn = true)
        backend.answers += page("calc with percent")
        say("добавь в виджет калькулятор проценты")
        assertTrue(saved.single().second!!.builtIn)
        assertEquals(WidgetNote.MADE, done().widgetNote)
    }

    @Test fun `a widget asked by its name alone is changed, without the word widget`() {
        toChange = AiController.WidgetTarget("calculator.html", page("calc"), builtIn = true)
        backend.answers += page("calc with percent")
        say("добавь в калькулятор проценты")
        assertTrue(page("calc") in backend.calls.single().user)
        assertEquals("calculator.html", saved.single().second?.file)
    }

    // without the word "виджет" the same words may be a message: a person with no widget plan must get their text
    @Test fun `a widget's name alone is ordinary dictation for someone who cannot make widgets`() {
        blocked = AiException.NeedsPlan(usedUp = false)
        toChange = AiController.WidgetTarget("calculator.html", page("calc"), builtIn = true)
        backend.answers += "Добавь в калькулятор проценты."
        say("добавь в калькулятор проценты")
        assertEquals("Добавь в калькулятор проценты.", ops.text)
        assertTrue(saved.isEmpty())
    }

    @Test fun `the word widget still gets the plan's answer from someone who cannot make widgets`() {
        blocked = AiException.NeedsPlan(usedUp = false)
        say("сделай виджет с котиками")
        assertTrue(failure() is AiException.NeedsPlan)
    }

    @Test fun `going back says how many steps are left`() {
        stepsBack = "Котики" to 3
        say("верни виджет как был")
        assertEquals(3, done().stepsBack)
        assertEquals(WidgetNote.REVERTED, done().widgetNote)
        assertTrue(backend.calls.isEmpty())
    }

    @Test fun `going back in a widget that has no older version says so`() {
        toChange = AiController.WidgetTarget("cats.html", page("old"))
        say("верни виджет как был")
        assertTrue(failure() is AiException.NoOlderWidget)
    }

    @Test fun `going back with no widget meant asks which one`() {
        say("верни виджет как был")
        assertTrue(failure() is AiException.NoWidget)
    }

    @Test fun `what is left of the plan is shown with the new widget`() {
        left = 3 to 5
        backend.answers += page("good")
        say("сделай виджет с котиками")
        assertEquals(3 to 5, done().widgetLeft)
    }
}
