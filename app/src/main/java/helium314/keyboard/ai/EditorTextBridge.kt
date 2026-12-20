// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

/** The piece of text an AI action works on: the selection, or everything around the cursor. */
data class EditorTarget(val text: String, val isSelection: Boolean, val before: Int, val after: Int)

/** Reads, replaces and restores text in the current field without ever losing what the user wrote. */
class EditorTextBridge(private val ops: EditorOps) {

    private data class UndoRecord(val inserted: String, val original: String)

    private var undoRecord: UndoRecord? = null

    fun readTarget(): EditorTarget {
        val selection = ops.selectedText()
        if (!selection.isNullOrEmpty()) {
            if (selection.length > 2 * WINDOW) throw AiException.TextTooLong()
            return EditorTarget(selection, isSelection = true, before = 0, after = 0)
        }
        val before = ops.textBeforeCursor(WINDOW) ?: throw AiException.NothingToEdit()
        val after = ops.textAfterCursor(WINDOW).orEmpty()
        // a full window means there is more text we did not see; editing a cut-off piece would mangle it
        if (before.length >= WINDOW || after.length >= WINDOW) throw AiException.TextTooLong()
        if ((before + after).isBlank()) throw AiException.NothingToEdit()
        return EditorTarget(before + after, isSelection = false, before = before.length, after = after.length)
    }

    /** @throws AiException.EditorChanged if the field no longer holds what [target] was read from */
    fun replace(target: EditorTarget, newText: String) {
        if (!stillMatches(target)) throw AiException.EditorChanged()
        ops.batch {
            // committing over a selection replaces it; otherwise the old text has to go first
            if (!target.isSelection) ops.deleteSurrounding(target.before, target.after)
            ops.commit(newText)
        }
        undoRecord = UndoRecord(inserted = newText, original = target.text)
    }

    /** @param spaced separate the text from a word it would otherwise stick to, as dictation needs */
    fun insert(text: String, spaced: Boolean = false) {
        val previous = if (spaced) ops.textBeforeCursor(1).orEmpty() else ""
        val needsSpace = previous.isNotEmpty() && !previous.last().isWhitespace() && !text.first().isWhitespace()
        val inserted = if (needsSpace) " $text" else text
        ops.commit(inserted)
        undoRecord = UndoRecord(inserted = inserted, original = "")
    }

    fun send(): Boolean {
        undoRecord = null
        return ops.performSend()
    }

    fun canUndo(): Boolean = undoRecord != null

    /** @return false, leaving the field untouched, when the text right before the cursor is no longer ours */
    fun undo(): Boolean {
        val record = undoRecord ?: return false
        undoRecord = null
        if (!ops.selectedText().isNullOrEmpty()) return false
        if (ops.textBeforeCursor(record.inserted.length) != record.inserted) return false
        ops.batch {
            ops.deleteSurrounding(record.inserted.length, 0)
            ops.commit(record.original)
        }
        return true
    }

    private fun stillMatches(target: EditorTarget): Boolean {
        if (target.isSelection) return ops.selectedText() == target.text
        if (!ops.selectedText().isNullOrEmpty()) return false
        // one extra character on each side reveals text that was added around the target
        val before = ops.textBeforeCursor(target.before + 1) ?: return false
        val after = ops.textAfterCursor(target.after + 1).orEmpty()
        return before + after == target.text && before.length == target.before
    }

    companion object {
        const val WINDOW = 4000
    }
}
