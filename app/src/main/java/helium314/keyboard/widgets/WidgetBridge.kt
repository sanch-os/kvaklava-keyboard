// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the object KvaKlava that a widget's page sees: the only door from a page to the keyboard and the phone

package helium314.keyboard.widgets

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.webkit.JavascriptInterface
import helium314.keyboard.ai.canAutoSend
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import org.json.JSONObject

/**
 * What a widget may do, all of it. Whatever reads, sends or costs (the network, the model, the microphone,
 * the field's text, the clipboard, "send") is there only for a widget the person allowed it, and the text
 * and the clipboard only as an answer to a tap. Calls arrive on a WebView thread, so each one checks what
 * the page handed it and hops to the main thread; the work is done by [WidgetKeys], [WidgetVoice],
 * [WidgetText] and [WidgetNet]. The list of these calls is kept in [WidgetApi], and a test holds the two equal.
 */
internal class WidgetBridge(private val widget: KeyboardWidget) {
    private val main get() = WidgetHost.main
    private val ime get() = WidgetHost.ime

    /** Types [text] where the person writes, while they are at the widget: a page left alone types nothing. */
    @JavascriptInterface
    fun insert(text: String) {
        if (text.length > WidgetRules.MAX_INSERT) return
        main.post { if (personIsHere()) ime?.onTextInput(text) }
    }

    /** The music's buttons and the volume, for the person at the widget only: no page turns the sound up by itself. */
    @JavascriptInterface
    fun media(action: String) {
        main.post { if (personIsHere()) mediaAction(action) }
    }

    /** The widget is open and the person did something with it lately; see [WidgetRules.mayActForPerson]. */
    private fun personIsHere() = WidgetHost.isOpen(widget) && WidgetRules.mayActForPerson(WidgetHost.sinceAct(widget))

    @JavascriptInterface
    fun close() {
        main.post { WidgetHost.close(widget) }
    }

    /** A short line from a button widget, which has no page to show it on; see [WidgetRules.mayNote]. */
    @JavascriptInterface
    fun note(text: String) {
        if (text.length > WidgetRules.MAX_NOTE) return
        main.post { WidgetHost.note(widget, text) }
    }

    /**
     * Opens a link in the app that handles it: a YouTube link in YouTube, a number in the dialer, an address in
     * the mail app, a place on the map ([WidgetRules.linkKind]). The widget itself still has no internet; and
     * only just after a tap on the widget. Nothing is called or sent: those apps show it, the person decides.
     */
    @JavascriptInterface
    fun open(url: String) {
        val kind = WidgetRules.linkKind(url) ?: return
        val uri = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return
        if (kind == WidgetRules.Link.WEB && !WidgetRules.mayOpenLink(url.length, uri.scheme, uri.host)) return
        val action = when (kind) {
            WidgetRules.Link.PHONE -> Intent.ACTION_DIAL
            WidgetRules.Link.SMS, WidgetRules.Link.MAIL -> Intent.ACTION_SENDTO
            else -> Intent.ACTION_VIEW
        }
        main.post {
            if (!WidgetHost.justTapped()) return@post
            WidgetHost.useLastTap() // one tap, one link
            val context = ime ?: return@post
            try {
                context.startActivity(Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: ActivityNotFoundException) {
                WidgetHost.say("Нечем открыть эту ссылку")
            }
        }
    }

    /** Opens the phone's photo picker; the photo the person picks goes into the message, never to the page. */
    @JavascriptInterface
    fun pickPhoto() = afterTap { WidgetPick.start(WidgetPick.Kind.PHOTO) }

    /** Opens the phone's contacts: the number or address of the one person picked goes into the message, never to the page. */
    @JavascriptInterface
    fun pickContact(kind: String) {
        val which = WidgetPick.contactKind(kind) ?: return
        afterTap { WidgetPick.start(which) }
    }

    /** «📍 Я тут»: the person's place goes into the message as a map link, never to the page. */
    @JavascriptInterface
    fun pickLocation() = afterTap { WidgetPick.start(WidgetPick.Kind.PLACE) }

    /** Reads a QR code from a picture the person picks; its text goes into the message, never to the page. */
    @JavascriptInterface
    fun scanQr() = afterTap { WidgetPick.start(WidgetPick.Kind.QR) }

    /** Sets a timer in the clock app; it rings with the keyboard closed. */
    @JavascriptInterface
    fun timer(seconds: Int, label: String) {
        if (!WidgetRules.timerOk(seconds)) return
        afterTap { WidgetCalendar.timer(seconds, label) }
    }

    /** Sets an alarm in the clock app, at a time of day. */
    @JavascriptInterface
    fun alarm(hour: Int, minute: Int, label: String) {
        if (!WidgetRules.alarmOk(hour, minute)) return
        afterTap { WidgetCalendar.alarm(hour, minute, label) }
    }

    /** Opens the calendar's form for a meeting ("2026-12-24T15:00"), which the person saves or not. */
    @JavascriptInterface
    fun addEvent(title: String, start: String, end: String) {
        val (begin, finish) = WidgetRules.eventTimes(start, end) ?: return
        afterTap { WidgetCalendar.addEvent(title, begin, finish) }
    }

    /** When the person is busy on one day ("2026-12-24"): [callback] gets {ok, busy:[{start, end}], error}. */
    @JavascriptInterface
    fun busy(date: String, callback: String) {
        if (!WidgetRules.isCallback(callback)) return
        main.post { WidgetCalendar.busy(widget, date, callback) }
    }

    /** Runs [action] on the main thread when the person has just tapped the widget; one tap, one action. */
    private fun afterTap(action: () -> Unit) {
        main.post {
            if (!WidgetHost.justTapped()) return@post
            WidgetHost.useLastTap()
            action()
        }
    }

    /** A few named strings that are still there the next time the widget opens. */
    @JavascriptInterface
    fun save(key: String, value: String): Boolean = ime?.let { WidgetAccess.save(it, widget, key, value) } ?: false

    @JavascriptInterface
    fun load(key: String): String = ime?.let { WidgetAccess.load(it, widget, key) } ?: ""

    /** Puts text on the clipboard, only right after a tap. Reading it is another call, with its own permission. */
    @JavascriptInterface
    fun copy(text: String) {
        if (text.length > WidgetRules.MAX_COPY || !WidgetHost.justTapped()) return
        main.post {
            ime?.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("", text))
        }
    }

    @JavascriptInterface
    fun vibrate() {
        main.post { if (personIsHere()) WidgetHost.page(widget)?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
    }

    /**
     * Asks for the keyboard's keys: while on, letters, backspace and enter go to the page's onKvaKlavaKey(key)
     * instead of the app, and the strip shows a sign with a button that takes them back. The keyboard agrees
     * only as an answer to the person: they just opened the widget or just touched it (see [WidgetRules]).
     * Never in a password field, and not for a widget that covers the keys. The page hears the outcome, and
     * every later change, through onKvaKlavaTyping(true|false).
     */
    @JavascriptInterface
    fun typing(on: Boolean) {
        main.post { WidgetKeys.request(widget, on) }
    }

    /**
     * Asks the model the frog uses, with the person's own key: [callback] gets {ok, text, error}.
     * Only for a widget the person allowed it, only soon after they did something with it, and only so many
     * times a minute and a day: every answer costs them a request.
     */
    @JavascriptInterface
    fun ask(prompt: String, system: String, callback: String) {
        if (!WidgetRules.isCallback(callback)) return
        WidgetNet.ask(widget, prompt.trim(), system, callback)
    }

    /**
     * Opens the microphone for this widget, from a tap on it: [callback] gets {ok, partial: true, text} while
     * the person speaks and {ok, partial: false, text, error} once at the end. The recognizer is the one the
     * person chose for the frog. A red sign with "Стоп" stays above the keys meanwhile.
     */
    @JavascriptInterface
    fun listen(callback: String) {
        if (!WidgetRules.isCallback(callback)) return
        main.post { WidgetVoice.listen(widget, callback) }
    }

    /** Ends the listening this widget started; the words heard so far still arrive. */
    @JavascriptInterface
    fun stopListening() {
        main.post { WidgetVoice.stopListening(widget) }
    }

    /**
     * Reads [text] aloud with the phone's own voice, in [language] ("en", "de-DE"; "" for the phone's usual
     * one), soon after the person did something with the widget. A new text replaces the one being read.
     */
    @JavascriptInterface
    fun speak(text: String, language: String) {
        val words = text.trim().take(WidgetRules.MAX_SPEAK)
        if (words.isEmpty()) return
        main.post { WidgetVoice.speak(widget, words, language) }
    }

    @JavascriptInterface
    fun stopSpeaking() {
        main.post { WidgetVoice.stopSpeaking(widget) }
    }

    /**
     * The selected text, or the whole text of the field: [callback] gets {ok, text, selected, error}. Only
     * for a widget allowed to read text, only right after a tap on it, never in a password or incognito field.
     */
    @JavascriptInterface
    fun readText(callback: String) {
        if (!WidgetRules.isCallback(callback)) return
        main.post { WidgetText.read(widget, callback) }
    }

    /**
     * Puts [text] in place of what readText gave this widget last: [callback] gets {ok, error}. Refused when
     * the person changed the text meanwhile. The keyboard then offers "Как было" on its own sign.
     */
    @JavascriptInterface
    fun replaceText(text: String, callback: String) {
        if (!WidgetRules.isCallback(callback)) return
        main.post { WidgetText.replace(widget, text, callback) }
    }

    /**
     * Moves the cursor or the selection: "left", "right", "word_left", "word_right", "start", "end",
     * "select_all", "delete_word". Works while a finger is on the widget or just left it, so a held button
     * can repeat. Nothing is read, so nothing is asked.
     */
    @JavascriptInterface
    fun cursor(action: String) {
        main.post { WidgetText.cursor(widget, action) }
    }

    /**
     * Presses the field's own "send": [callback] gets {ok, error}. Only for a widget allowed to send, only
     * right after a tap, once per tap, and only where the field has a send action.
     */
    @JavascriptInterface
    fun send(callback: String) {
        if (!WidgetRules.isCallback(callback)) return
        main.post { WidgetText.send(widget, callback) }
    }

    /**
     * The text on the clipboard: [callback] gets {ok, text, error}. Only for a widget allowed to read it,
     * only right after a tap on it, never in a password or incognito field.
     */
    @JavascriptInterface
    fun readClipboard(callback: String) {
        if (!WidgetRules.isCallback(callback)) return
        main.post { WidgetText.clipboard(widget, callback) }
    }

    /**
     * Where the person is typing, as JSON: app ("messenger", "mail", "browser", "other"), kind ("text",
     * "multiline", "number", "phone", "email", "url", "password"), action ("send", "search", "go", "next",
     * "done", "none"), canSend, incognito. The kind of app only: never its name.
     */
    @JavascriptInterface
    fun field(): String {
        val info = ime?.currentInputEditorInfo
        val kind = WidgetHost.fieldKind()
        return JSONObject()
            .put("app", WidgetField.appKind(info?.packageName))
            .put("kind", if (kind.password) "password" else WidgetField.textKind(info?.inputType ?: 0))
            .put("action", WidgetField.action(info?.imeOptions ?: 0))
            .put("canSend", info?.let { canAutoSend(it.imeOptions) } ?: false)
            .put("incognito", kind.incognito)
            .toString()
    }

    /** Takes this widget's last replacement back, from its own "as it was" button: [callback] gets {ok, error}. */
    @JavascriptInterface
    fun undoReplace(callback: String) {
        if (!WidgetRules.isCallback(callback)) return
        main.post { WidgetText.undo(widget, callback) }
    }

    /** true when the person allowed this widget the internet */
    @JavascriptInterface
    fun online(): Boolean = ime?.let { WidgetAccess.online(it, widget) } ?: false

    /**
     * Reads a web address for an allowed widget and hands the text to the page's function [callback] as
     * {ok, status, text, error}. Done by the keyboard, not the page, so any public address answers.
     */
    @JavascriptInterface
    fun fetch(url: String, callback: String) {
        if (!WidgetRules.isCallback(callback)) return
        WidgetNet.fetch(widget, url, callback)
    }

    /**
     * Puts a picture or a GIF into the message, the way the clipboard's pictures go in. [src] is a data: address
     * (a drawing made in the widget) or, for an allowed widget, an https address. Only right after a tap.
     */
    @JavascriptInterface
    fun insertImage(src: String) = WidgetNet.insertImage(widget, src)

    /** Keyboard colours as JSON, so a widget can look like the keyboard it lives in. */
    @JavascriptInterface
    fun theme(): String {
        val colors = Settings.getValues().mColors
        fun hex(type: ColorType) = String.format("#%06X", colors.get(type) and 0xFFFFFF)
        return JSONObject()
            .put("background", hex(ColorType.MAIN_BACKGROUND))
            .put("key", hex(ColorType.KEY_BACKGROUND))
            .put("keyText", hex(ColorType.KEY_TEXT))
            .put("functionalKey", hex(ColorType.FUNCTIONAL_KEY_BACKGROUND))
            .put("accent", hex(ColorType.ACTION_KEY_BACKGROUND))
            .put("accentText", String.format("#%06X", WidgetRules.readableOn(
                colors.get(ColorType.ACTION_KEY_BACKGROUND) and 0xFFFFFF, colors.get(ColorType.ACTION_KEY_ICON) and 0xFFFFFF)))
            .toString()
    }

    private fun mediaAction(action: String) {
        val audio = ime?.getSystemService(AudioManager::class.java) ?: return
        fun key(code: Int) {
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        when (action) {
            "play_pause" -> key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            "next" -> key(KeyEvent.KEYCODE_MEDIA_NEXT)
            "previous" -> key(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            "volume_up" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            "volume_down" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
        }
    }
}
