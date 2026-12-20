// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class WorkLabel { TRANSCRIBING, THINKING }

sealed interface AiUiState {
    data object Idle : AiUiState
    data class Listening(val mode: VoiceMode, val partial: String) : AiUiState
    data class Working(val label: WorkLabel) : AiUiState
    /** [plain]: the words went in exactly as heard, because there is no key to ask a model with */
    data class Done(val canUndo: Boolean, val sent: Boolean, val plain: Boolean = false,
        /** the frog's croak in the language a translation went into */
        val croak: String? = null) : AiUiState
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
    }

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
        // the same rule as the client's. Without a key no model can be asked, but the frog can still write
        // down what it hears, so a fresh install does something useful at the very first tap
        if (config.apiKey.isBlank() && !config.baseUrl.startsWith("http://")) return dictatePlain(bridge)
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
        val egg = FrogVoice.egg(transcript)
        if (config.frogMode && egg != null) {
            // the frog answers its secret words itself; no request leaves the phone
            bridge.insert(egg, spaced = true)
            undoBridge = bridge
            state = AiUiState.Done(canUndo = true, sent = false)
            return@listen
        }
        work(WorkLabel.THINKING) {
            val prompt = PromptBuilder.compose(transcript)
            insert(bridge, config, backend.complete(env.config().model, prompt.system, prompt.user))
        }
    }

    private fun instruct(config: AiConfig, bridge: EditorTextBridge, target: EditorTarget) =
        listen(VoiceMode.EDIT) { backend, instruction ->
            work(WorkLabel.THINKING) {
                val prompt = PromptBuilder.edit(instruction, target.text, config.targetLanguage)
                val result = replace(bridge, target, backend.complete(env.config().model, prompt.system, prompt.user))
                if (result is AiUiState.Done && config.frogMode)
                    result.copy(croak = FrogVoice.translationCroak(instruction, config.targetLanguage))
                else result
            }
        }

    /** The user is done talking; the recognizer delivers what it has. */
    fun stopListening() {
        if (state is AiUiState.Listening) speech?.stop()
    }

    fun undo() {
        if (busy) return
        val undone = undoBridge?.undo() ?: false
        undoBridge = null
        state = if (undone) AiUiState.Idle else AiUiState.Failed(AiException.EditorChanged())
    }

    /** Stops whatever is running and leaves the text alone; safe to call at any time. */
    fun cancel() {
        job?.cancel()
        job = null
        speech?.cancel()
        speech = null
        if (state !is AiUiState.Idle) state = AiUiState.Idle
    }

    fun dismissMessage() {
        if (!busy) state = AiUiState.Idle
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

    private fun insert(bridge: EditorTextBridge, config: AiConfig, raw: String): AiUiState {
        bridge.insert(cleaned(raw), spaced = true)
        val sent = config.autoSend && env.canSend() && bridge.send()
        undoBridge = bridge.takeUnless { sent }
        return AiUiState.Done(canUndo = !sent, sent = sent)
    }

    private fun cleaned(raw: String): String =
        PromptBuilder.cleanOutput(raw).ifEmpty { throw AiException.BadResponse("empty answer") }

    private fun work(label: WorkLabel, block: suspend () -> AiUiState) {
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
