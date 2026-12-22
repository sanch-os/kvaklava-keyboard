// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the microphone and the phone's voice for a widget

package helium314.keyboard.widgets

import android.content.Intent
import android.speech.tts.TextToSpeech
import helium314.keyboard.ai.AiException
import helium314.keyboard.ai.AiPrefs
import helium314.keyboard.ai.HoldDictation
import helium314.keyboard.ai.MicPermissionActivity
import helium314.keyboard.ai.OpenAiCompatibleClient
import helium314.keyboard.ai.SpeechToText
import helium314.keyboard.ai.UrlConnectionTransport
import helium314.keyboard.ai.speechFor
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.RichInputMethodManager
import org.json.JSONObject
import java.util.Locale

/**
 * Listening: one widget at a time, from a tap on it, with a red sign and "Стоп" above the keys meanwhile; it
 * ends when the person leaves the field, closes the widget or hides the keyboard. Reading aloud needs no
 * permission and stops the same way.
 */
internal object WidgetVoice {
    // ---- the microphone ----

    /** The widget the microphone is open for, the recognizer, the page's function to tell, and the field it began in. */
    private class Listening(val widget: KeyboardWidget, val speech: SpeechToText, val callback: String, val field: FieldId?)

    private var listening: Listening? = null

    val isListening: Boolean get() = listening != null

    /** the widget the microphone is open for, for the sign */
    val heardFor: KeyboardWidget? get() = listening?.widget

    /** Lets the microphone go at once; the page is told it was stopped and gets no words. */
    fun cancelListening() {
        val session = listening ?: return
        listening = null
        session.speech.cancel()
        WidgetHost.refreshSign()
        heard(session.widget, session.callback, ok = false, partial = false, text = "", error = "stopped")
    }

    /** The "Стоп" button of the sign: the words heard so far still arrive. */
    fun stopFromSign() { listening?.speech?.stop() }

    /** Ends the listening [widget] started; the words heard so far still arrive. */
    fun stopListening(widget: KeyboardWidget) { listening?.takeIf { it.widget == widget }?.speech?.stop() }

    /** Words said for one field are not for the next one. */
    fun onStartInput(now: FieldId?, restarting: Boolean) {
        val heard = listening
        if (heard != null && (now == null || WidgetRules.fieldChanged(restarting, heard.field, now))) cancelListening()
    }

    fun onClosed(widget: KeyboardWidget) {
        if (listening?.widget == widget) cancelListening()
        if (speaking == widget) stopSpeaking()
    }

    private fun heard(widget: KeyboardWidget, callback: String, ok: Boolean, partial: Boolean, text: String, error: String?) =
        WidgetHost.call(widget, callback, JSONObject().put("ok", ok).put("partial", partial).put("text", text).put("error", error ?: JSONObject.NULL).toString())

    /**
     * Opens the microphone for [widget]: [callback] gets {ok, partial: true, text} while the person speaks and
     * {ok, partial: false, text, error} once at the end. The recognizer is the one the person chose for the frog.
     */
    fun listen(widget: KeyboardWidget, callback: String) {
        fun refuse(error: String) = heard(widget, callback, ok = false, partial = false, text = "", error = error)
        val ime = WidgetHost.ime ?: return
        if (!WidgetHost.isOpen(widget)) return
        if (!WidgetAccess.allowed(ime, widget, WidgetPermission.MICROPHONE)) return refuse("no microphone permission")
        if (!WidgetRules.mayListen(WidgetHost.fieldKind(), WidgetHost.sinceTouch(widget))) return refuse("tap the widget first")
        if (listening != null || HoldDictation.isRunning || KeyboardSwitcher.getInstance().isShowingAiPanel) return refuse("busy")
        if (!MicPermissionActivity.hasMicPermission(ime)) {
            ime.startActivity(Intent(ime, MicPermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return refuse("allow the microphone and tap again")
        }
        val config = AiPrefs.load(ime)
        val backend = OpenAiCompatibleClient(config.baseUrl, config.apiKey, UrlConnectionTransport()) { input, output -> AiPrefs.addUsage(ime, input, output) }
        val session = Listening(widget, speechFor(ime, config, backend), callback, WidgetHost.currentField())
        stopSpeaking() // or the microphone hears the phone's own voice
        listening = session
        WidgetHost.refreshSign()
        session.speech.start(RichInputMethodManager.getInstance().currentSubtypeLocale.toLanguageTag(), object : SpeechToText.Listener {
            // a recognizer that was cut off may still deliver words; they belong to a moment that is gone
            private val current get() = listening === session

            override fun onPartial(text: String) {
                if (current) heard(widget, callback, ok = true, partial = true, text = text, error = null)
            }
            override fun onProcessing() = Unit
            override fun onFinal(text: String) {
                if (!current) return
                listening = null
                WidgetHost.didAct(widget) // what the person said is their act: the widget may ask the model about it
                WidgetHost.refreshSign()
                heard(widget, callback, ok = true, partial = false, text = text, error = null)
            }
            override fun onError(error: AiException) {
                if (!current) return
                listening = null
                WidgetHost.refreshSign()
                heard(widget, callback, ok = false, partial = false, text = "", error = if (error is AiException.NoSpeech) "no speech" else "failed")
            }
        })
    }

    // ---- reading aloud ----

    /** The phone's own voice, made on the first use; [voiceReady] once it answered that it can speak. */
    private var voice: TextToSpeech? = null
    private var voiceReady = false
    /** text and language waiting for the voice to get ready */
    private var waitingToSpeak: Pair<String, String>? = null
    private var speaking: KeyboardWidget? = null

    /**
     * Reads [text] aloud in [language], soon after the person did something with [widget]. A new text replaces
     * the one being read.
     */
    fun speak(widget: KeyboardWidget, text: String, language: String) {
        val ime = WidgetHost.ime ?: return
        if (!WidgetHost.isOpen(widget) || !WidgetRules.maySpeak(WidgetHost.sinceAct(widget))) return
        speaking = widget
        val engine = voice
        if (engine != null && voiceReady) return say(engine, text, language)
        waitingToSpeak = text to language
        if (engine != null) return // still getting ready: the newest text is the one it will say
        voice = TextToSpeech(ime.applicationContext) { status ->
            WidgetHost.main.post {
                voiceReady = status == TextToSpeech.SUCCESS
                val waiting = waitingToSpeak
                waitingToSpeak = null
                val ready = voice
                if (!voiceReady) { ready?.shutdown(); voice = null } // no voice on this phone: try again next time
                else if (waiting != null && ready != null) say(ready, waiting.first, waiting.second)
            }
        }
    }

    /** [language] is a tag such as "en" or "de-DE"; empty, or one the phone has no voice for, means the phone's usual voice. */
    private fun say(engine: TextToSpeech, text: String, language: String) {
        val locale = language.trim().takeIf { it.isNotEmpty() }?.let { Locale.forLanguageTag(it) }
        if (locale != null && engine.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) engine.language = locale
        else engine.defaultVoice?.let { engine.voice = it }
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "kvaklava-widget")
    }

    /** Ends reading aloud; also when the frog or hold-to-dictate opens the microphone, which would hear it. */
    fun stopSpeaking() {
        waitingToSpeak = null
        speaking = null
        if (voiceReady) voice?.stop()
    }

    /** The page's own stop: only the widget that is being read can end it. */
    fun stopSpeaking(widget: KeyboardWidget) { if (speaking == widget) stopSpeaking() }
}
