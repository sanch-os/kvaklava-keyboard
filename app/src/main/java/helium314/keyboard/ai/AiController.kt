// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import helium314.keyboard.widgets.WidgetMaker as WidgetMakerWords

enum class WorkLabel { TRANSCRIBING, THINKING }

enum class WidgetNote { MADE, CHANGED, REVERTED }

sealed interface AiUiState {
    data object Idle : AiUiState
    data class Listening(val mode: VoiceMode, val partial: String) : AiUiState
    data class Working(val label: WorkLabel) : AiUiState
    /** [plain]: the words went in exactly as heard, because there is no key to ask a model with */
    data class Done(val canUndo: Boolean, val sent: Boolean, val plain: Boolean = false,
        /** the frog's croak in the language a translation went into */
        val croak: String? = null,
        /** KvaKlava widgets: the title of a widget the frog just made, changed or put back */
        val widget: String? = null, val widgetNote: WidgetNote = WidgetNote.MADE,
        /** the keyboard's check still found something wrong after the one fix */
        val widgetDoubt: Boolean = false,
        /** widgets left this month and a month's count; null when the plan has no limit */
        val widgetLeft: Pair<Int, Int>? = null,
        /** after going back: how many more steps back there are */
        val stepsBack: Int = 0,
        /** the one question the model asked before it can write the widget; the next words heard are the answer */
        val question: String? = null,
        /** why the model could not write the text: the words went in as heard all the same */
        val missed: AiException? = null) : AiUiState
    data class Failed(val error: AiException) : AiUiState
}

/**
 * Runs one AI action at a time and is the only code that starts network requests or recording.
 * Every entry point is called from the main thread by an explicit tap or pick of the user.
 */
class AiController(
    private val scope: CoroutineScope,
    private val env: Env,
    private val onState: (AiUiState) -> Unit,
) {
    /** how loud the user is while listening, 0..1; only for the picture */
    var onLevel: (Float) -> Unit = {}

    /** Everything the controller needs from the keyboard; faked in tests. */
    interface Env {
        fun config(): AiConfig
        /** null when no text field is connected */
        fun bridge(): EditorTextBridge?
        fun backend(config: AiConfig): AiBackend
        fun speech(config: AiConfig, backend: AiBackend): SpeechToText
        fun canSend(): Boolean
        fun hasMicPermission(): Boolean
        fun speechLanguageTag(): String?
        /** KvaKlava widgets: why no widget may be made now, or null when it may */
        fun widgetBlocked(): AiException? = AiException.NeedsPlan(usedUp = false)
        /**
         * Keeps a widget the model wrote: a new one, a change over the person's widget [changed], or the person's
         * copy of a built-in one. [doubt]: the keyboard's check still found something wrong with it. Its title, or
         * null when the file is no widget.
         */
        fun saveWidget(html: String, changed: WidgetTarget? = null, doubt: Boolean = false): String? = null
        /** the widget the words are about: the open one, or one they name */
        fun widgetToChange(words: String): WidgetTarget? = null
        /** goes one step back in that widget's history; its title and how many steps are left, or null when there is none */
        fun revertWidget(words: String): Pair<String, Int>? = null
        /** the words open with a change and name one of the widgets, as in "добавь в калькулятор проценты" */
        fun namesWidget(words: String): Boolean = false
        /** what is wrong with a widget the model wrote, as sentences for the model; empty when it runs clean */
        suspend fun checkWidget(html: String): List<String> = emptyList()
        /** the model that writes widgets: the one pinned to "Умная" when there is one */
        fun widgetModel(): String = config().model
        /** widgets left this month and a month's count, after the last save; null when the plan has no limit */
        fun widgetsLeft(): Pair<Int, Int>? = null
        /** the frog's named commands, as data for the model's request (empty when none) */
        fun frogCommands(): String = ""
        /** a picture the person picked for the frog's next new widget, with its type; taken once */
        fun takeWidgetPicture(): Pair<ByteArray, String>? = null
        /** Somebody can be asked to change the text: the person's own model, or the subscription. */
        fun canAskModel(config: AiConfig): Boolean = config.hasOwnModel
    }

    /** A widget the frog is to change: its file name, its page, and whether it is one of the app's own. */
    data class WidgetTarget(val file: String, val html: String, val builtIn: Boolean = false)

    /** The model's one question, waiting for the person's answer. */
    private class Asked(val words: String, val question: String, val target: WidgetTarget?, val picture: Pair<ByteArray, String>? = null)

    private var asked: Asked? = null
    private var redo: WidgetTarget? = null

    /** the words being heard now are a change to a widget just made: the person pressed "Переделать" */
    val isRedo: Boolean get() = redo != null

    /** While the frog listens: whatever is said next is a change to [target]. Ignored when nothing is being heard. */
    fun redoNext(target: WidgetTarget) {
        if (state is AiUiState.Listening) redo = target
    }

    /** What the model was asked and what it answered. */
    data class Exchange(val request: String, val answer: String)

    /**
     * The exchange behind the message now on screen, for "report this answer". It is the person's text, so it
     * is dropped as soon as that message goes: at the next press, at an undo, when the message is dismissed.
     */
    var lastExchange: Exchange? = null
        private set

    var state: AiUiState = AiUiState.Idle
        private set(value) {
            field = value
            onState(value)
        }

    private var job: Job? = null
    private var speech: SpeechToText? = null
    private var undoBridge: EditorTextBridge? = null

    private val busy get() = state is AiUiState.Working || state is AiUiState.Listening

    /**
     * The field decides what the speech means: text in it makes the words an instruction for that text
     * (a spoken "translate" is just one more instruction), an empty field means dictation.
     */
    fun start() {
        if (busy) return
        redo = null // a "Переделать" nobody spoke (silence, an error) must not catch this recording
        lastExchange = null
        lastWork = null
        try {
            begin()
        } catch (e: Exception) {
            // settings that cannot be read, a recognizer that will not start: an error to show, never a closed
            // keyboard. The microphone must not stay half open behind it
            val broken = speech
            speech = null
            try { broken?.cancel() } catch (ignored: Exception) { }
            fail(e.asAiException())
        }
    }

    private fun begin() {
        val config = env.config()
        val bridge = env.bridge() ?: return fail(AiException.NothingToEdit())
        // With nobody to ask the frog can still write down what it hears, so a fresh install does something
        // useful at the very first tap
        if (!env.canAskModel(config)) return dictatePlain(bridge)
        val target = try {
            bridge.readTarget()
        } catch (e: AiException.NothingToEdit) {
            null
        } catch (e: AiException) {
            return fail(e)
        }
        if (target == null) dictate(config, bridge) else instruct(config, bridge, target)
    }

    /** The words go into the field as the recognizer heard them, after whatever is already there. */
    private fun dictatePlain(bridge: EditorTextBridge) = listen(VoiceMode.INPUT) { _, transcript ->
        bridge.insert(FrogVoice.egg(transcript)?.takeIf { env.config().frogMode } ?: transcript, spaced = true)
        undoBridge = bridge
        state = AiUiState.Done(canUndo = true, sent = false, plain = true)
    }

    private fun dictate(config: AiConfig, bridge: EditorTextBridge) = listen(VoiceMode.INPUT) { backend, transcript ->
        if (widgetWork(backend, transcript)) return@listen
        val egg = FrogVoice.egg(transcript)
        if (config.frogMode && egg != null) {
            // the frog answers its secret words itself; no request leaves the phone
            bridge.insert(egg, spaced = true)
            undoBridge = bridge
            state = AiUiState.Done(canUndo = true, sent = false)
            return@listen
        }
        work(WorkLabel.THINKING) {
            val prompt = PromptBuilder.compose(transcript, env.frogCommands())
            val answer = try {
                cleaned(ask(backend, prompt))
            } catch (e: AiException.Subscription) {
                throw e // the subscription's own refusal keeps its screen and its button
            } catch (e: Exception) {
                // the words were meant for the field, so they are not lost with the model: they go in as heard.
                // A cancelled run is thrown on by asAiException and writes nothing
                return@work asHeard(bridge, transcript, e.asAiException())
            }
            insert(bridge, config, answer)
        }
    }

    private fun instruct(config: AiConfig, bridge: EditorTextBridge, target: EditorTarget) =
        listen(VoiceMode.EDIT) { backend, instruction ->
            if (widgetWork(backend, instruction)) return@listen
            work(WorkLabel.THINKING) {
                val prompt = PromptBuilder.edit(instruction, target.text, config.targetLanguage, env.frogCommands())
                val result = replace(bridge, target, ask(backend, prompt))
                if (result is AiUiState.Done && config.frogMode)
                    result.copy(croak = FrogVoice.translationCroak(instruction, config.targetLanguage))
                else result
            }
        }

    /**
     * KvaKlava widgets: vibe-coding in the frog. The words asked for a widget: the model writes the file,
     * the keyboard keeps it, and the text in the field is left alone.
     */
    private fun widgetWork(backend: AiBackend, words: String): Boolean {
        val answered = asked.also { asked = null }
        val redoing = redo.also { redo = null }
        val follows = answered != null || redoing != null // the words continue a widget already being talked about
        // without the word "виджет" the same words may be a message being dictated: they are taken for a widget
        // only from someone who can make one, so nobody without a plan loses their text to "нужна подписка"
        val named = !follows && !WidgetMakerWords.isAbout(words) && env.widgetBlocked() == null && env.namesWidget(words)
        if (!follows && !named) {
            if (!WidgetMakerWords.isAbout(words)) return false
            if (WidgetMakerWords.isRevert(words)) {
                val back = env.revertWidget(words)
                // a widget that is there but was never changed is not "which widget?"
                state = if (back == null) AiUiState.Failed(if (env.widgetToChange(words) != null) AiException.NoOlderWidget() else AiException.NoWidget())
                    else AiUiState.Done(canUndo = false, sent = false, widget = back.first, widgetNote = WidgetNote.REVERTED, stepsBack = back.second)
                return true
            }
        }
        val target = answered?.target ?: redoing ?: if (named || WidgetMakerWords.isChange(words)) env.widgetToChange(words) else null
        // "добавь виджет с погодой" names none of the person's widgets: it asks for a new one
        if (!follows && target == null && !WidgetMakerWords.isCreate(words)) { fail(AiException.NoWidget()); return true }
        env.widgetBlocked()?.let { fail(it); return true }
        work(WorkLabel.THINKING) {
            val model = env.widgetModel()
            val said = if (answered == null) WidgetMakerWords.user(words) else WidgetMakerWords.answerUser(answered.words, answered.question, words)
            // a picture belongs to a new widget: a change keeps it waiting for one
            val picture = if (target != null) null else answered?.picture ?: env.takeWidgetPicture()
            val system = WidgetMakerWords.systemFor(change = target != null, mayAsk = answered == null)
            val raw = when {
                picture != null -> try {
                    backend.completeWithImage(model, system, WidgetMakerWords.withPicture(said), picture.first, picture.second)
                } catch (e: AiException.Server) {
                    // a service says "no" to a picture with a 400 or a 422; other refusals keep their own words
                    throw if (e.code == 400 || e.code == 422) AiException.NoPictures() else e
                }
                target == null -> backend.complete(model, system, said)
                else -> backend.complete(model, system, WidgetMakerWords.changeUser(said, target.html))
            }
            when (val reply = WidgetMakerWords.reply(raw)) {
                is WidgetMakerWords.Reply.Cannot -> throw AiException.WidgetCannot(reply.words)
                is WidgetMakerWords.Reply.Ask -> {
                    if (answered != null) throw AiException.BadResponse("asked twice") // one question, never a talk
                    asked = Asked(words, reply.question, target, picture)
                    AiUiState.Done(canUndo = false, sent = false, question = reply.question)
                }
                is WidgetMakerWords.Reply.Nothing -> throw AiException.BadResponse("not a widget")
                is WidgetMakerWords.Reply.File -> {
                    val (html, problems) = checkedOnce(backend, model, reply.html)
                    val title = env.saveWidget(html, target, problems.isNotEmpty()) ?: throw AiException.BadResponse("not a widget")
                    AiUiState.Done(canUndo = false, sent = false, widget = title,
                        widgetNote = if (target == null || target.builtIn) WidgetNote.MADE else WidgetNote.CHANGED,
                        widgetDoubt = problems.isNotEmpty(), widgetLeft = env.widgetsLeft())
                }
            }
        }
        return true
    }

    /**
     * The keyboard tries the widget before the person sees it. What it finds goes back to the model once; a fix
     * that fails or brings no file leaves the first file, because a widget with a flaw is more than no widget.
     * Returns the file to keep and what is still wrong with it.
     */
    private suspend fun checkedOnce(backend: AiBackend, model: String, first: String): Pair<String, List<String>> {
        val problems = env.checkWidget(first)
        if (problems.isEmpty()) return first to problems
        val fixed = try {
            WidgetMakerWords.reply(backend.complete(model, WidgetMakerWords.fixSystem, WidgetMakerWords.fixUser(first, problems)))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e // the person closed the frog: nothing is kept
        } catch (e: Exception) {
            null // whatever went wrong with the second request, the first file is still a widget
        }
        return if (fixed is WidgetMakerWords.Reply.File) fixed.html to env.checkWidget(fixed.html) else first to problems
    }

    private suspend fun ask(backend: AiBackend, prompt: Prompt): String =
        backend.complete(env.config().model, prompt.system, prompt.user).also { lastExchange = Exchange(prompt.user, it) }

    /** The user is done talking; the recognizer delivers what it has. */
    fun stopListening() {
        if (state is AiUiState.Listening) speech?.stop()
    }

    fun undo() {
        if (busy) return
        val undone = undoBridge?.undo() ?: false
        undoBridge = null
        lastExchange = null
        state = if (undone) AiUiState.Idle else AiUiState.Failed(AiException.EditorChanged())
    }

    /**
     * "Try again": a request that the network or the clock let down goes out once more as it was, without a new
     * recording. After anything else, silence above all, the frog simply listens anew.
     */
    fun retry() {
        if (busy) return
        val again = lastWork
        val error = (state as? AiUiState.Failed)?.error
        if (again != null && (error is AiException.Network || error is AiException.Timeout)) work(again.first, again.second)
        else start()
    }

    /** Stops whatever is running and leaves the text alone; safe to call at any time. */
    fun cancel() {
        job?.cancel()
        job = null
        lastWork = null
        speech?.cancel()
        speech = null
        // the screen is gone: a question nobody answered and a redo nobody spoke must not catch the next dictation
        asked = null
        redo = null
        lastExchange = null
        if (state !is AiUiState.Idle) state = AiUiState.Idle
    }

    fun dismissMessage() {
        if (busy) return
        lastExchange = null
        state = AiUiState.Idle
    }

    private fun fail(error: AiException) {
        state = AiUiState.Failed(error)
    }

    private fun listen(mode: VoiceMode, onText: (AiBackend, String) -> Unit) {
        if (!env.hasMicPermission()) return fail(AiException.MicPermission())
        val config = env.config()
        val backend = env.backend(config)
        val recognizer = env.speech(config, backend).also { speech = it }
        state = AiUiState.Listening(mode, "")
        recognizer.start(env.speechLanguageTag(), object : SpeechToText.Listener {
            // late callbacks from a cancelled recognizer must not touch the current state
            private val current get() = speech === recognizer

            override fun onPartial(text: String) {
                if (current && state is AiUiState.Listening) state = AiUiState.Listening(mode, text)
            }

            override fun onLevel(level: Float) {
                if (current && state is AiUiState.Listening) this@AiController.onLevel(level)
            }

            override fun onProcessing() {
                if (current && state is AiUiState.Listening) state = AiUiState.Working(WorkLabel.TRANSCRIBING)
            }

            override fun onFinal(text: String) {
                if (!current) return
                speech = null
                if (text.isBlank()) state = AiUiState.Failed(AiException.NoSpeech())
                else try {
                    onText(backend, text.trim())
                } catch (e: Exception) {
                    fail(e.asAiException())
                }
            }

            override fun onError(error: AiException) {
                if (!current) return
                speech = null
                state = AiUiState.Failed(error)
            }
        })
    }

    private fun replace(bridge: EditorTextBridge, target: EditorTarget, raw: String): AiUiState {
        bridge.replace(target, cleaned(raw))
        undoBridge = bridge
        return AiUiState.Done(canUndo = true, sent = false)
    }

    private fun asHeard(bridge: EditorTextBridge, transcript: String, missed: AiException): AiUiState {
        bridge.insert(transcript, spaced = true)
        undoBridge = bridge
        return AiUiState.Done(canUndo = true, sent = false, plain = true, missed = missed)
    }

    private fun insert(bridge: EditorTextBridge, config: AiConfig, text: String): AiUiState {
        bridge.insert(text, spaced = true)
        val sent = config.autoSend && env.canSend() && bridge.send()
        undoBridge = bridge.takeUnless { sent }
        return AiUiState.Done(canUndo = !sent, sent = sent)
    }

    private fun cleaned(raw: String): String =
        PromptBuilder.cleanOutput(raw).ifEmpty { throw AiException.BadResponse("empty answer") }

    /** the request last sent, kept for "Try again" until the next start */
    private var lastWork: Pair<WorkLabel, suspend () -> AiUiState>? = null

    private fun work(label: WorkLabel, block: suspend () -> AiUiState) {
        lastWork = label to block
        state = AiUiState.Working(label)
        job = scope.launch {
            state = try {
                block()
            } catch (e: Exception) {
                AiUiState.Failed(e.asAiException()) // a cancelled run is thrown on by it
            }
        }
    }
}
