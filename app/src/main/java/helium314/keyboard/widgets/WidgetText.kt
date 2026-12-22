// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the person's text, the cursor, the clipboard and "send" for a widget

package helium314.keyboard.widgets

import android.content.ClipboardManager
import android.view.inputmethod.EditorInfo
import helium314.keyboard.ai.AiException
import helium314.keyboard.ai.EditorTarget
import helium314.keyboard.ai.EditorTextBridge
import helium314.keyboard.ai.InputConnectionEditorOps
import helium314.keyboard.ai.canAutoSend
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.common.Constants
import org.json.JSONObject

/**
 * Whatever reads or changes what the person wrote. Reading is only for a widget the person allowed, only as an
 * answer to a tap, never in a password or incognito field; one reading allows one replacement, refused if the
 * text changed meanwhile; and after a replacement the keyboard itself offers the way back for half a minute.
 */
internal object WidgetText {
    /** What a widget read from the field, kept until it replaces it, the person moves to another field or the widget closes. */
    private class TextRead(val bridge: EditorTextBridge, val target: EditorTarget, val field: FieldId?)

    private val reads = mutableMapOf<KeyboardWidget, TextRead>()

    /** The last replacement a widget made, while the keyboard still offers the way back. */
    private class Replaced(val widget: KeyboardWidget, val bridge: EditorTextBridge, val field: FieldId?)

    private var replaced: Replaced? = null
    private val dropUndoLater = Runnable { dropUndo() }

    /** the widget whose replacement can still be taken back, for the sign */
    val changedBy: KeyboardWidget? get() = replaced?.widget

    /** A text read in one field is not replaced in another, and "as it was" belongs to the field it happened in. */
    fun onStartInput(now: FieldId?, restarting: Boolean) {
        reads.entries.removeAll { now == null || WidgetRules.fieldChanged(restarting, it.value.field, now) }
        replaced?.let { if (now == null || WidgetRules.fieldChanged(restarting, it.field, now)) dropUndo() }
    }

    fun onClosed(widget: KeyboardWidget) { reads.remove(widget) }

    fun onHidden() {
        reads.clear()
        dropUndo()
    }

    /** The keyboard built its views again: the old sign is gone with them. */
    fun reset() {
        reads.clear()
        replaced = null
        WidgetHost.main.removeCallbacks(dropUndoLater)
    }

    private fun answer(widget: KeyboardWidget, callback: String, ok: Boolean, error: String?, text: String? = null, selected: Boolean? = null) {
        val json = JSONObject().put("ok", ok).put("error", error ?: JSONObject.NULL)
        if (text != null) json.put("text", text)
        if (selected != null) json.put("selected", selected)
        WidgetHost.call(widget, callback, json.toString())
    }

    /** The selection, or the whole text of the field, for a widget the person allowed and just pressed a button in. */
    fun read(widget: KeyboardWidget, callback: String) {
        fun refuse(error: String) = answer(widget, callback, false, error, text = "", selected = false)
        val ime = WidgetHost.ime ?: return
        if (!WidgetHost.isOpen(widget)) return
        WidgetRules.readRefusal(WidgetPermission.TEXT, WidgetAccess.allowed(ime, widget, WidgetPermission.TEXT), WidgetHost.fieldKind(),
            WidgetHost.sinceTouch(widget))?.let { return refuse(it) }
        reads.remove(widget)
        ime.commitTypedForAi() // the word being typed lives in the keyboard until committed: the field must hold all the text
        val connection = ime.currentInputConnection ?: return refuse("no text")
        val bridge = EditorTextBridge(InputConnectionEditorOps(connection))
        val target = try { bridge.readTarget() } catch (e: AiException) { return refuse(if (e is AiException.TextTooLong) "text too long" else "no text") }
        reads[widget] = TextRead(bridge, target, WidgetHost.currentField())
        answer(widget, callback, true, null, text = target.text, selected = target.isSelection)
    }

    /** Puts [text] in place of what this widget read last; refused if the person changed the text meanwhile. */
    fun replace(widget: KeyboardWidget, text: String, callback: String) {
        fun refuse(error: String) = answer(widget, callback, false, error)
        if (!WidgetHost.isOpen(widget)) return
        val read = reads[widget]
        WidgetRules.replaceRefusal(read != null, WidgetHost.sinceAct(widget))?.let { return refuse(it) }
        if (text.length > WidgetRules.MAX_REPLACE) return refuse("text too long")
        reads.remove(widget) // one reading, one replacement
        try { read!!.bridge.replace(read.target, text) } catch (e: AiException) { return refuse("text changed") }
        replaced = Replaced(widget, read.bridge, read.field)
        WidgetHost.main.removeCallbacks(dropUndoLater)
        WidgetHost.main.postDelayed(dropUndoLater, WidgetRules.UNDO_OFFER_MS)
        WidgetHost.refreshSign()
        answer(widget, callback, true, null)
    }

    /** Puts back what the last replacement took away. False, with the field left alone, when the text is no longer the widget's. */
    fun undo(): Boolean {
        val record = replaced ?: return false
        dropUndo()
        WidgetHost.ime?.commitTypedForAi()
        return record.bridge.undo()
    }

    /** Takes [widget]'s last replacement back, from its own "as it was" button: [callback] gets {ok, error}. */
    fun undo(widget: KeyboardWidget, callback: String) {
        val error = when {
            replaced?.widget != widget -> "nothing to undo"
            WidgetHost.sinceAct(widget) !in 0..WidgetRules.ACT_WINDOW_MS -> "tap the widget first"
            undo() -> null
            else -> "text changed"
        }
        answer(widget, callback, error == null, error)
    }

    /** The way back is over: the person typed on, sent the message, or half a minute passed. */
    fun dropUndo() {
        if (replaced == null) return
        replaced = null
        WidgetHost.main.removeCallbacks(dropUndoLater)
        WidgetHost.refreshSign()
    }

    /** A cursor word from a widget's button, through the keyboard's own keys; "delete_word" is the one it has no key for. */
    fun cursor(widget: KeyboardWidget, action: String) {
        val ime = WidgetHost.ime ?: return
        if (!WidgetHost.isOpen(widget) || !WidgetRules.mayMoveCursor(WidgetHost.fingerOn(widget), WidgetHost.sinceTouch(widget))) return
        if (action == "delete_word") return deleteWord(ime)
        val code = WidgetRules.cursorCode(action) ?: return
        ime.onCodeInput(code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
    }

    /** Deletes the selection, or the word before the cursor with the spaces after it. The text stays in the keyboard. */
    private fun deleteWord(ime: LatinIME) {
        ime.commitTypedForAi()
        val connection = ime.currentInputConnection ?: return
        dropUndo()
        if (!connection.getSelectedText(0).isNullOrEmpty()) { connection.commitText("", 1); return }
        val count = WidgetRules.wordBefore(connection.getTextBeforeCursor(200, 0)?.toString().orEmpty())
        if (count > 0) connection.deleteSurroundingText(count, 0)
    }

    /** Presses the field's own "send", once for one tap, where the field has such an action. */
    fun send(widget: KeyboardWidget, callback: String) {
        val ime = WidgetHost.ime ?: return
        if (!WidgetHost.isOpen(widget)) return
        val canSend = ime.currentInputEditorInfo?.let { canAutoSend(it.imeOptions) } ?: false
        WidgetRules.sendRefusal(WidgetAccess.allowed(ime, widget, WidgetPermission.SEND), canSend, WidgetHost.sinceTouch(widget))
            ?.let { return answer(widget, callback, false, it) }
        WidgetHost.useTap(widget) // one tap, one message
        ime.commitTypedForAi()
        reads.remove(widget)
        dropUndo() // what is sent cannot be put back
        val sent = ime.currentInputConnection?.performEditorAction(EditorInfo.IME_ACTION_SEND) ?: false
        answer(widget, callback, sent, if (sent) null else "failed")
    }

    /** What is on the clipboard, as plain text, for a widget the person allowed and just pressed a button in. */
    fun clipboard(widget: KeyboardWidget, callback: String) {
        fun refuse(error: String) = answer(widget, callback, false, error, text = "")
        val ime = WidgetHost.ime ?: return
        if (!WidgetHost.isOpen(widget)) return
        WidgetRules.readRefusal(WidgetPermission.CLIPBOARD, WidgetAccess.allowed(ime, widget, WidgetPermission.CLIPBOARD), WidgetHost.fieldKind(),
            WidgetHost.sinceTouch(widget))?.let { return refuse(it) }
        val clip = try { ime.getSystemService(ClipboardManager::class.java)?.primaryClip } catch (e: SecurityException) { null }
        // a password manager marks what it copies; that is not for a widget
        if (clip?.description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return refuse("secret")
        // only text that is itself on the clipboard: an address of a file or a picture is not followed
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return refuse("nothing copied")
        answer(widget, callback, true, null, text = text.take(WidgetRules.MAX_CLIP))
    }
}
