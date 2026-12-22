// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeBackend : AiBackend {
    var answer: String = "ANSWER"
    var failure: Exception? = null
    var gate: CompletableDeferred<Unit>? = null
    val prompts = mutableListOf<String>()

    override suspend fun complete(model: String, system: String, user: String): String {
        prompts += user
        gate?.await()
        failure?.let { throw it }
        return answer
    }

    override suspend fun transcribe(model: String, wav: ByteArray, language: String?): String = "unused"
}

class FakeSpeech : SpeechToText {
    var listener: SpeechToText.Listener? = null
    var languageTag: String? = null
    var stopped = false
    var cancelled = false
    var startFailure: Exception? = null

    override fun start(languageTag: String?, listener: SpeechToText.Listener) {
        startFailure?.let { throw it }
        this.languageTag = languageTag
        this.listener = listener
    }

    override fun stop() { stopped = true }
    override fun cancel() { cancelled = true }
}

class AiControllerTest {
    private val ops = FakeEditorOps("привет как дила")
    private val backend = FakeBackend()
    private val speech = FakeSpeech()
    private val states = mutableListOf<AiUiState>()
    private var config = AiConfig(
        baseUrl = "https://api.example.com/v1", apiKey = "k", model = "m", sttMode = SttMode.SYSTEM, sttModel = "",
        targetLanguage = "English", autoSend = false,
    )
    private var fieldCanSend = false
    private var micGranted = true
    private var connected = true
    private var subscription = false

    private val controller = AiController(CoroutineScope(Dispatchers.Unconfined), object : AiController.Env {
        override fun config() = config
        override fun bridge() = if (connected) EditorTextBridge(ops) else null
        override fun backend(config: AiConfig) = backend
        override fun speech(config: AiConfig, backend: AiBackend) = speech
        override fun canSend() = fieldCanSend
        override fun hasMicPermission() = micGranted
        override fun speechLanguageTag() = "ru-RU"
        override fun canAskModel(config: AiConfig) = subscription || super.canAskModel(config)
    }) { states += it }

    private fun failure() = (states.last() as AiUiState.Failed).error

    private fun emptyField() {
        ops.text = ""
        ops.selStart = 0
        ops.selEnd = 0
    }

    private fun say(text: String) = speech.listener!!.onFinal(text)

    // --- the field decides: text in it makes the speech an instruction, an empty field means dictation ---

    @Test fun `with text in the field a spoken translate request translates it and offers undo`() {
        backend.answer = "Hi, how are you?"
        controller.start()
        assertEquals(AiUiState.Listening(VoiceMode.EDIT, ""), states.last())
        say("переведи")
        assertTrue(backend.prompts[0].contains("translate into English"))
        assertTrue(backend.prompts[0].contains("<instruction>переведи</instruction>"))
        assertTrue(backend.prompts[0].contains("<text>привет как дила</text>"))
        assertEquals("Hi, how are you?", ops.text)
        controller.undo()
        assertEquals("привет как дила", ops.text)
        assertEquals(AiUiState.Idle, states.last())
    }

    @Test fun `with an empty field the speech is dictated`() {
        emptyField()
        backend.answer = "Увидимся завтра."
        controller.start()
        assertEquals(AiUiState.Listening(VoiceMode.INPUT, ""), states.last())
        say("увидимся завтра")
        assertTrue(backend.prompts[0].contains("<speech>увидимся завтра</speech>"))
        assertEquals("Увидимся завтра.", ops.text)
    }

    @Test fun `backend failure leaves the text alone`() {
        backend.failure = AiException.Unauthorized()
        controller.start()
        say("переведи")
        assertEquals("привет как дила", ops.text)
        assertTrue(failure() is AiException.Unauthorized)
    }

    // --- nothing unforeseen may close the keyboard ---

    @Test fun `a failure nobody foresaw is an error on the screen and the text stays`() {
        backend.failure = IllegalStateException("boom")
        controller.start()
        say("переведи")
        assertEquals("привет как дила", ops.text)
        assertTrue(failure() is AiException.Unexpected)
    }

    @Test fun `a recognizer that cannot start is an error on the screen and lets the microphone go`() {
        speech.startFailure = SecurityException("not allowed")
        controller.start()
        assertTrue(failure() is AiException.Unexpected)
        assertTrue(speech.cancelled)
    }

    @Test fun `after a recognizer failed to start the next tap listens`() {
        speech.startFailure = SecurityException("not allowed")
        controller.start()
        speech.startFailure = null
        controller.start()
        assertEquals(AiUiState.Listening(VoiceMode.EDIT, ""), states.last())
    }

    @Test fun `a field that fails while the heard words are written is an error on the screen`() {
        config = config.copy(apiKey = "") // no key: the words go straight into the field
        emptyField()
        controller.start()
        ops.commitFailure = IllegalStateException("the app is gone")
        say("привет")
        assertTrue(failure() is AiException.Unexpected)
    }

    @Test fun `empty answer is an error, not an erased field`() {
        backend.answer = "  "
        controller.start()
        say("переведи")
        assertEquals("привет как дила", ops.text)
        assertTrue(failure() is AiException.BadResponse)
    }

    @Test fun `cancel during a request leaves the text alone`() {
        backend.gate = CompletableDeferred()
        controller.start()
        say("переведи")
        controller.cancel()
        backend.gate!!.complete(Unit)
        assertEquals("привет как дила", ops.text)
        assertEquals(AiUiState.Idle, states.last())
    }

    @Test fun `a second start while listening or working is ignored`() {
        backend.gate = CompletableDeferred()
        controller.start()
        controller.start()
        say("переведи")
        controller.start()
        assertEquals(1, backend.prompts.size)
        assertEquals(listOf(AiUiState.Listening(VoiceMode.EDIT, ""), AiUiState.Working(WorkLabel.THINKING)), states)
    }

    @Test fun `text typed while waiting is not overwritten`() {
        backend.gate = CompletableDeferred()
        controller.start()
        say("переведи")
        ops.type("!!")
        backend.gate!!.complete(Unit)
        assertEquals("привет как дила!!", ops.text)
        assertTrue(failure() is AiException.EditorChanged)
    }

    // --- instruction for the text in the field ---

    @Test fun `the spoken instruction is applied to the text in one request`() {
        backend.answer = "Hello, how are you?"
        controller.start()
        assertEquals("ru-RU", speech.languageTag)
        speech.listener!!.onPartial("сделай грамотнее")
        assertEquals(AiUiState.Listening(VoiceMode.EDIT, "сделай грамотнее"), states.last())
        say("сделай грамотнее и переведи на английский")
        assertEquals(1, backend.prompts.size)
        assertTrue(backend.prompts[0].contains("<instruction>сделай грамотнее и переведи на английский</instruction>"))
        assertTrue(backend.prompts[0].contains("<text>привет как дила</text>"))
        assertEquals("Hello, how are you?", ops.text)
        // a translation is answered with the croak of the language it went into
        assertEquals(AiUiState.Done(canUndo = true, sent = false, croak = "ribbit"), states.last())
    }

    @Test fun `an edited field is never sent by itself`() {
        config = config.copy(autoSend = true)
        fieldCanSend = true
        controller.start()
        say("сделай вежливее")
        assertEquals(0, ops.sendCalls)
    }

    // --- dictation into an empty field ---

    @Test fun `dictation sends the spoken words as speech and inserts the answer`() {
        emptyField()
        backend.answer = "Извини, опоздаю на десять минут."
        controller.start()
        say(" напиши вежливо что опоздаю на десять минут ")
        assertTrue(backend.prompts[0].contains("<speech>напиши вежливо что опоздаю на десять минут</speech>"))
        assertEquals("Извини, опоздаю на десять минут.", ops.text)
        assertEquals(AiUiState.Done(canUndo = true, sent = false), states.last())
        controller.undo()
        assertEquals("", ops.text)
    }

    // --- words for an empty field are never lost: without the model they go in as heard ---

    @Test fun `dictation that cannot reach the model writes the words as heard`() {
        emptyField()
        backend.failure = AiException.Network(java.io.IOException("offline"))
        controller.start()
        say("увидимся завтра")
        assertEquals("увидимся завтра", ops.text)
        val done = states.last() as AiUiState.Done
        assertTrue(done.missed is AiException.Network)
        assertTrue(done.canUndo)
        controller.undo()
        assertEquals("", ops.text)
    }

    @Test fun `an empty answer to dictation also leaves the words as heard`() {
        emptyField()
        backend.answer = "  "
        controller.start()
        say("увидимся завтра")
        assertEquals("увидимся завтра", ops.text)
        assertTrue((states.last() as AiUiState.Done).missed is AiException.BadResponse)
    }

    @Test fun `words written as heard are never sent by themselves`() {
        config = config.copy(autoSend = true)
        fieldCanSend = true
        emptyField()
        backend.failure = AiException.Timeout()
        controller.start()
        say("увидимся завтра")
        assertEquals(0, ops.sendCalls)
        assertFalse((states.last() as AiUiState.Done).sent)
    }

    @Test fun `cancel during a dictation request writes nothing`() {
        emptyField()
        backend.gate = CompletableDeferred()
        controller.start()
        say("увидимся завтра")
        controller.cancel()
        backend.gate!!.complete(Unit)
        assertEquals("", ops.text)
        assertEquals(AiUiState.Idle, states.last())
    }

    @Test fun `the subscription's own refusal is not hidden by writing the words as heard`() {
        emptyField()
        backend.failure = AiException.Subscription(KvaProblem.KVA_OUT, 0)
        controller.start()
        say("увидимся завтра")
        assertEquals("", ops.text)
        assertTrue((states.last() as AiUiState.Failed).error is AiException.Subscription)
    }

    @Test fun `auto send fires only when enabled and the field supports it`() {
        config = config.copy(autoSend = true)
        emptyField()
        backend.answer = "раз"
        controller.start()
        say("раз")
        assertEquals(0, ops.sendCalls)
        assertEquals(AiUiState.Done(canUndo = true, sent = false), states.last())

        emptyField()
        fieldCanSend = true
        controller.start()
        say("два")
        assertEquals(1, ops.sendCalls)
        assertEquals(AiUiState.Done(canUndo = false, sent = true), states.last())
    }

    // --- before and while listening ---

    @Test fun `without an api key the frog writes down what it hears`() {
        config = config.copy(apiKey = "")
        emptyField()
        controller.start()
        assertEquals(AiUiState.Listening(VoiceMode.INPUT, ""), states.last())
        say("hello there")
        assertEquals(AiUiState.Done(canUndo = true, sent = false, plain = true), states.last())
    }

    @Test fun `without an api key text in the field is kept and the words are added`() {
        config = config.copy(apiKey = "")
        controller.start()
        assertEquals(AiUiState.Listening(VoiceMode.INPUT, ""), states.last())
    }

    @Test fun `without a key the model is still asked when the subscription can answer`() {
        config = config.copy(apiKey = "")
        subscription = true
        emptyField()
        backend.answer = "Увидимся завтра."
        controller.start()
        say("увидимся завтра")
        assertEquals(AiUiState.Done(canUndo = true, sent = false), states.last())
        assertEquals(1, backend.prompts.size)
        assertEquals("Увидимся завтра.", ops.text)
    }

    @Test fun `without a key the subscription also changes the text that is in the field`() {
        config = config.copy(apiKey = "")
        subscription = true
        backend.answer = "Привет, как дела?"
        controller.start()
        assertEquals(AiUiState.Listening(VoiceMode.EDIT, ""), states.last())
        say("исправь ошибки")
        assertEquals("Привет, как дела?", ops.text)
    }

    @Test fun `the last exchange is kept for a complaint and dropped at the next press`() {
        emptyField()
        backend.answer = "Увидимся завтра."
        assertNull(controller.lastExchange)
        controller.start()
        say("увидимся завтра")
        assertEquals("Увидимся завтра.", controller.lastExchange!!.answer)
        assertTrue(controller.lastExchange!!.request.contains("увидимся завтра"))
        controller.start()
        assertNull(controller.lastExchange)
    }

    @Test fun `the exchange of an instruction holds the text it was about`() {
        backend.answer = "Привет, как дела?"
        controller.start()
        say("исправь ошибки")
        assertTrue(controller.lastExchange!!.request.contains("привет как дила"))
        assertEquals("Привет, как дела?", controller.lastExchange!!.answer)
    }

    @Test fun `the exchange does not outlive the message it belongs to`() {
        emptyField()
        controller.start()
        say("увидимся завтра")
        controller.dismissMessage()
        assertNull(controller.lastExchange)
        controller.start()
        say("ещё раз")
        controller.undo()
        assertNull(controller.lastExchange)
    }

    @Test fun `plain dictation and a failed request leave nothing to complain about`() {
        config = config.copy(apiKey = "")
        emptyField()
        controller.start()
        say("hello there")
        assertNull(controller.lastExchange)
        config = config.copy(apiKey = "k")
        backend.failure = AiException.Timeout()
        controller.start()
        say("hello again")
        assertTrue(states.last() is AiUiState.Failed)
        assertNull(controller.lastExchange)
    }

    @Test fun `a local server needs no api key`() {
        config = config.copy(apiKey = "", baseUrl = "http://localhost:11434/v1")
        emptyField()
        controller.start()
        assertEquals(AiUiState.Listening(VoiceMode.INPUT, ""), states.last())
    }

    // --- "Try again" on the frog's screen ---

    @Test fun `try again after a network error sends the same request without listening again`() {
        backend.failure = AiException.Network(IOException("down"))
        controller.start()
        say("переведи")
        assertTrue(failure() is AiException.Network)
        backend.failure = null
        backend.answer = "Hi"
        val recording = speech.listener
        controller.retry()
        assertEquals(2, backend.prompts.size)
        assertEquals(backend.prompts[0], backend.prompts[1])
        assertEquals("Hi", ops.text)
        assertSame("no new recording", recording, speech.listener)
        assertTrue(states.last() is AiUiState.Done)
    }

    @Test fun `try again after silence listens anew`() {
        controller.start()
        say("  ")
        controller.retry()
        assertEquals(AiUiState.Listening(VoiceMode.EDIT, ""), states.last())
    }

    @Test fun `only a slip of the network or of the voice is worth trying again`() {
        assertTrue(AiException.NoSpeech().retryable)
        assertTrue(AiException.Network(IOException()).retryable)
        assertTrue(AiException.Timeout().retryable)
        assertFalse(AiException.Unauthorized().retryable)
        assertFalse(AiException.NoApiKey().retryable)
        assertFalse(AiException.MicPermission().retryable)
        assertFalse(AiException.TextTooLong().retryable)
    }

    @Test fun `silence is reported as no speech`() {
        controller.start()
        say("  ")
        assertTrue(failure() is AiException.NoSpeech)
    }

    @Test fun `missing microphone permission is reported before listening`() {
        micGranted = false
        controller.start()
        assertTrue(failure() is AiException.MicPermission)
        assertEquals(null, speech.listener)
    }

    @Test fun `cancel while listening releases the recognizer and ignores late results`() {
        controller.start()
        val late = speech.listener!!
        controller.cancel()
        assertTrue(speech.cancelled)
        late.onFinal("поздно")
        assertEquals("привет как дила", ops.text)
        assertEquals(AiUiState.Idle, states.last())
    }

    @Test fun `stop listening asks the recognizer to finish`() {
        controller.start()
        controller.stopListening()
        assertTrue(speech.stopped)
    }

    @Test fun `no connected field is nothing to edit`() {
        connected = false
        controller.start()
        assertTrue(failure() is AiException.NothingToEdit)
    }

    @Test fun `croaking into an empty field gets a frog back without a request`() {
        emptyField()
        controller.start()
        say("ква-ква")
        assertEquals(0, backend.prompts.size)
        assertEquals("\uD83D\uDC38", ops.text)
        assertEquals(AiUiState.Done(canUndo = true, sent = false), states.last())
    }

    @Test fun `without frog mode a croak is dictation like any other`() {
        config = config.copy(frogMode = false)
        emptyField()
        controller.start()
        say("ква")
        assertEquals(1, backend.prompts.size)
    }
}
