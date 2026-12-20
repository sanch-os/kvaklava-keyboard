// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection

/** The few operations the AI needs from the text field of another app; faked in tests. */
interface EditorOps {
    /** null when the app does not answer */
    fun textBeforeCursor(max: Int): String?
    fun textAfterCursor(max: Int): String?
    fun selectedText(): String?
    fun deleteSurrounding(before: Int, after: Int)
    fun commit(text: String)
    fun performSend(): Boolean
    fun batch(block: () -> Unit)
}

class InputConnectionEditorOps(private val connection: InputConnection) : EditorOps {
    override fun textBeforeCursor(max: Int): String? = connection.getTextBeforeCursor(max, 0)?.toString()
    override fun textAfterCursor(max: Int): String? = connection.getTextAfterCursor(max, 0)?.toString()
    override fun selectedText(): String? = connection.getSelectedText(0)?.toString()
    override fun deleteSurrounding(before: Int, after: Int) { connection.deleteSurroundingText(before, after) }
    override fun commit(text: String) { connection.commitText(text, 1) }
    override fun performSend(): Boolean = connection.performEditorAction(EditorInfo.IME_ACTION_SEND)

    override fun batch(block: () -> Unit) {
        connection.beginBatchEdit()
        try {
            block()
        } finally {
            connection.endBatchEdit()
        }
    }
}

/**
 * A keyboard cannot press another app's send button; it can only ask the field to run the
 * action the app declared. Fields that keep Enter for new lines opt out with NO_ENTER_ACTION.
 */
fun canAutoSend(imeOptions: Int): Boolean =
    imeOptions and EditorInfo.IME_MASK_ACTION == EditorInfo.IME_ACTION_SEND
            && imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0
