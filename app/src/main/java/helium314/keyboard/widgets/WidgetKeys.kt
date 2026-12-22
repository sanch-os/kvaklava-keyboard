// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the keyboard's own keys, lent to a widget the person types into

package helium314.keyboard.widgets

import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.common.Constants
import org.json.JSONObject

/**
 * While a widget has the keys, letters, backspace and enter go to its page instead of the app, and a sign above
 * the keys says so with a button that takes them back. The keyboard lends them only as an answer to the person
 * (see [WidgetRules.mayStartTyping]), never in a password field, and takes them back when the person moves to
 * another field.
 */
internal object WidgetKeys {
    /** the widget that has the keyboard's keys: letters go to it, not to the app, and the strip says so */
    var typing: KeyboardWidget? = null
        private set

    /** the field the person was in when a widget got the keys */
    private var typingField: FieldId? = null

    /** widgets the person took the keys back from; only a touch on the widget gives them to it again */
    private val takenBack = mutableSetOf<KeyboardWidget>()

    /** The page of [widget] asks for the keys ([on]) or gives them back. It hears the outcome through onKvaKlavaTyping. */
    fun request(widget: KeyboardWidget, on: Boolean) {
        if (!on) { if (typing == widget) stop(tookBack = false); return }
        if (typing == widget) return
        val may = WidgetRules.mayTakeKeys(widget.place) && WidgetHost.isOpen(widget) && WidgetRules.mayStartTyping(WidgetHost.fieldKind(), widget.place == KeyboardWidget.Place.FULL,
            WidgetHost.sinceTouch(widget), WidgetHost.sinceOpened(widget), widget in takenBack)
        if (may) start(widget) else WidgetHost.call(widget, "onKvaKlavaTyping", "false")
    }

    private fun start(widget: KeyboardWidget) {
        if (typing != null && typing != widget) stop(tookBack = false)
        typing = widget
        typingField = WidgetHost.currentField()
        takenBack -= widget
        WidgetHost.refreshSign()
        WidgetHost.call(widget, "onKvaKlavaTyping", "true")
    }

    fun stop(tookBack: Boolean) {
        val widget = typing ?: return
        typing = null
        if (tookBack) takenBack += widget
        WidgetHost.refreshSign()
        WidgetHost.call(widget, "onKvaKlavaTyping", "false")
    }

    /** The "Вернуть" button of the sign. */
    fun takeBack() = stop(tookBack = true)

    /** The person moved to another field: the keys are the app's again. */
    fun onStartInput(now: FieldId?, restarting: Boolean) {
        if (typing != null && (now == null || WidgetRules.fieldChanged(restarting, typingField, now))) stop(tookBack = false)
    }

    /** Opening a widget is the person's act: it may ask for the keys again. */
    fun onOpened(widget: KeyboardWidget) { takenBack -= widget }

    fun onClosed(widget: KeyboardWidget) { if (typing == widget) stop(tookBack = false) }

    /** The keyboard built its views again: the old pages are gone, nobody is told. */
    fun reset() {
        typing = null
        takenBack.clear()
    }

    /** A key of the keyboard, offered to the widget that has the keys. True when the widget took it. */
    fun captureKey(code: Int): Boolean {
        val widget = typing?.takeIf { WidgetHost.isOpen(it) }
        if (widget == null) {
            if (WidgetRules.changesText(code)) WidgetText.dropUndo() // the person types on: the text is theirs again
            return false
        }
        if (!WidgetRules.mayKeepTyping(WidgetHost.fieldKind())) { stop(tookBack = false); return false }
        val key = WidgetRules.keyFor(code) ?: return false
        sendKey(widget, key)
        if (code >= ' '.code) {
            // a letter typed with shift: the keys go back to small letters, as they do when typing into an app
            KeyboardSwitcher.getInstance().onEvent(Event.createSoftwareKeypressEvent(code, 0,
                Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false), 0, null)
        }
        return true
    }

    /** A key that types several characters at once (".com"), offered the same way. */
    fun captureText(text: String?): Boolean {
        val widget = typing?.takeIf { WidgetHost.isOpen(it) } ?: return false
        if (!WidgetRules.mayKeepTyping(WidgetHost.fieldKind())) { stop(tookBack = false); return false }
        if (text.isNullOrEmpty()) return false
        sendKey(widget, text)
        return true
    }

    private fun sendKey(widget: KeyboardWidget, key: String) {
        WidgetHost.didAct(widget)
        WidgetHost.call(widget, "onKvaKlavaKey", JSONObject.quote(key))
    }
}
