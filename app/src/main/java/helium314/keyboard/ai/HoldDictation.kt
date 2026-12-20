// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Intent
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.settings.Settings
import java.io.File

/**
 * Puts the words into the field while they are being spoken: every new version of the heard text
 * replaces the previous one. Stops touching the field as soon as the text before the cursor is not ours any more.
 */
class LiveDictation(private val ops: EditorOps) {
    private var shown = ""
    private var lead: String? = null
    private var capital = false
    private var lost = false

    fun show(heard: String) {
        if (lost || heard.isBlank()) return
        if (lead == null) {
            // decided once, from what stands before the first word
            val before = ops.textBeforeCursor(40).orEmpty()
            lead = if (before.isEmpty() || before.last().isWhitespace()) "" else " "
            capital = before.trimEnd().lastOrNull().let { it == null || it in ".!?…\n" }
        }
        val words = heard.trim()
        val text = lead + if (capital) words.replaceFirstChar { it.uppercase() } else words
        if (text == shown) return
        if (shown.isNotEmpty() && ops.textBeforeCursor(shown.length) != shown) {
            lost = true // the user typed or moved the cursor: what is there stays as it is
            return
        }
        ops.batch {
            if (text.startsWith(shown)) ops.commit(text.substring(shown.length))
            else {
                ops.deleteSurrounding(shown.length, 0)
                ops.commit(text)
            }
        }
        shown = text
    }

    /** The words put into the field so far, without the space that may stand before them. */
    val spoken: String get() = shown.removePrefix(lead.orEmpty())

    /** Puts [better] in place of the words shown so far, unless the user has changed the text meanwhile. */
    fun replaceSpoken(better: String) {
        if (lost || shown.isEmpty() || better.isBlank()) return
        if (ops.textBeforeCursor(shown.length) != shown) {
            lost = true
            return
        }
        // in the middle of a sentence the first word stays small
        val text = lead.orEmpty() + if (capital) better.replaceFirstChar { it.uppercase() } else better.replaceFirstChar { it.lowercase() }
        if (text == shown) return
        ops.batch {
            ops.deleteSurrounding(shown.length, 0)
            ops.commit(text)
        }
        shown = text
    }
}

/** What holding the frog key does. */
enum class HoldAction { DICTATE, REQUEST }

/**
 * An empty field is filled by dictation on the phone. Text in the field makes the spoken words a request
 * about that text (change, add, translate), as with a tap; without a way to send a request it stays dictation.
 */
fun holdAction(fieldHasText: Boolean, canRequest: Boolean): HoldAction =
    if (fieldHasText && canRequest) HoldAction.REQUEST else HoldAction.DICTATE

/**
 * Holding the frog key over an empty field: plain dictation by the model on the phone. No request to a neural
 * network, no key and no network; the words go straight into the field and the recording ends when the key is let go.
 */
object HoldDictation {
    private var speech: SpeechToText? = null

    /** Decides for the field as it is now; a password field never gets a request. */
    fun action(ime: LatinIME): HoldAction {
        if (Settings.getValues().mInputAttributes.mIsPasswordField || !AiPrefs.isSupported()) return HoldAction.DICTATE
        // no speech model on the phone: the recording screen listens with whatever way is set up, so
        // holding the frog does something on a fresh install instead of asking for a download
        val store = SpeechModelStore(File(ime.filesDir, SPEECH_MODELS_DIR))
        val language = RichInputMethodManager.getInstance().currentSubtypeLocale.language
        if (!DeviceRecognizer.isSupported || SpeechModels.forLanguage(language, store::isInstalled) == null) return HoldAction.REQUEST
        val config = AiPrefs.load(ime)
        val canRequest = config.apiKey.isNotBlank() || config.baseUrl.startsWith("http://")
        if (!canRequest) return HoldAction.DICTATE
        ime.commitTypedForAi()
        val connection = ime.currentInputConnection ?: return HoldAction.DICTATE
        val hasText = try {
            EditorTextBridge(InputConnectionEditorOps(connection)).readTarget()
            true
        } catch (e: AiException.NothingToEdit) {
            false
        } catch (e: AiException) {
            true // too long to change: the request screen says so, instead of quietly adding words
        }
        return holdAction(hasText, canRequest)
    }

    val isRunning: Boolean get() = speech != null

    /** @return false when nothing was started; the reason is shown to the user */
    fun start(ime: LatinIME): Boolean {
        if (speech != null) return false
        val switcher = KeyboardSwitcher.getInstance()
        fun say(text: Int): Boolean {
            switcher.showToast(ime.getString(text), true)
            return false
        }
        if (switcher.isShowingAiPanel) return false
        if (Settings.getValues().mInputAttributes.mIsPasswordField) return say(R.string.ai_password_field)
        val store = SpeechModelStore(File(ime.filesDir, SPEECH_MODELS_DIR))
        val language = RichInputMethodManager.getInstance().currentSubtypeLocale.language
        val model = SpeechModels.forLanguage(language, store::isInstalled).takeIf { DeviceRecognizer.isSupported }
            ?: return say(R.string.ai_hold_needs_model)
        if (!MicPermissionActivity.hasMicPermission(ime)) {
            ime.startActivity(Intent(ime, MicPermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        val connection = ime.currentInputConnection ?: return false
        ime.commitTypedForAi() // the word being typed has to be in the field before anything is added after it
        val plain = InputConnectionEditorOps(connection)
        // between two updates the keyboard may mark the last word as "being composed" to offer suggestions;
        // a commit would then replace that word instead of adding after it, so the mark is dropped first
        val live = LiveDictation(object : EditorOps by plain {
            override fun batch(block: () -> Unit) = plain.batch {
                connection.finishComposingText()
                block()
            }
        })
        begin(
            DeviceSpeechToText(store.dir(model), model, pauseSeconds = 0),
            RichInputMethodManager.getInstance().currentSubtypeLocale.toLanguageTag(), live,
            onFinished = { punctuateOnPhone(ime, live) },
            onFailed = { switcher.showToast(ime.getString(R.string.ai_hold_failed), true) },
        )
        return true
    }

    /** The part of [start] that needs no phone: [recognizer] writes into [live] until it finishes or is cut off. */
    internal fun begin(recognizer: SpeechToText, languageTag: String?, live: LiveDictation, onFinished: () -> Unit, onFailed: () -> Unit) {
        speech = recognizer
        recognizer.start(languageTag, object : SpeechToText.Listener {
            // a recognizer that was cut off may still deliver words; they belong to a field that is gone
            private val current get() = speech === recognizer

            override fun onPartial(text: String) {
                if (current) live.show(text)
            }
            override fun onProcessing() = Unit
            override fun onFinal(text: String) {
                if (!current) return
                speech = null
                live.show(text)
                onFinished()
            }
            override fun onError(error: AiException) {
                if (!current) return
                speech = null
                if (error !is AiException.NoSpeech) onFailed()
            }
        })
    }

    /**
     * The keyboard went away or another field took over while the key was still held: the microphone is let go
     * at once and nothing more is written. Letting the key go is [stop]; this is for when that never arrives.
     */
    fun cancel() {
        val running = speech ?: return
        speech = null
        running.cancel()
    }

    /** The key was let go: the words heard so far stay, the last ones are added in a moment. */
    fun stop() {
        speech?.stop()
    }

    /**
     * The words are in the field already; if the user has the language model on the phone, it adds punctuation
     * and capitals a few seconds later. Its answer is used only when it changed no word.
     */
    private fun punctuateOnPhone(ime: LatinIME, live: LiveDictation) {
        if (!LocalLlm.isSupported || !LocalLlm.punctuatesAfterHold(ime)) return
        val model = LlmModels.QWEN_1_5B
        val store = LlmModelStore(File(ime.filesDir, LLM_MODELS_DIR))
        if (!store.isInstalled(model)) return
        val spoken = live.spoken
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        Thread({
            val better = LocalPunctuation.punctuate(spoken) { LocalLlm.generate(ime, store.file(model), it) }
            if (better != spoken) main.post { live.replaceSpoken(better) }
        }, "kva-local-llm").start()
    }
}
