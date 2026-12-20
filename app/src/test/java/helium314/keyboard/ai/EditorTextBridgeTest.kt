// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** A text field in memory: a string with a selection range, cursor = collapsed selection. */
class FakeEditorOps(var text: String = "", var selStart: Int = text.length, var selEnd: Int = selStart) : EditorOps {
    var sendCalls = 0
    var sendResult = true
    var responds = true
    var commitFailure: RuntimeException? = null

    override fun textBeforeCursor(max: Int): String? =
        if (!responds) null else text.substring(maxOf(0, selStart - max), selStart)

    override fun textAfterCursor(max: Int): String? =
        if (!responds) null else text.substring(selEnd, minOf(text.length, selEnd + max))

    override fun selectedText(): String? = if (selStart == selEnd) null else text.substring(selStart, selEnd)

    override fun deleteSurrounding(before: Int, after: Int) {
        val start = maxOf(0, selStart - before)
        val end = minOf(text.length, selEnd + after)
        text = text.substring(0, start) + text.substring(selStart, selEnd) + text.substring(end)
        selEnd = start + (selEnd - selStart)
        selStart = start
    }

    override fun commit(text: String) {
        commitFailure?.let { throw it }
        this.text = this.text.substring(0, selStart) + text + this.text.substring(selEnd)
        selStart += text.length
        selEnd = selStart
    }

    override fun performSend(): Boolean {
        sendCalls++
        return sendResult
    }

    override fun batch(block: () -> Unit) = block()

    fun type(typed: String) = commit(typed)
}

class EditorTextBridgeTest {

    private inline fun <reified T : AiException> assertFails(block: () -> Unit) {
        try {
            block()
        } catch (e: AiException) {
            assertTrue("expected ${T::class.simpleName}, got $e", e is T)
            return
        }
        fail("expected ${T::class.simpleName}")
    }

    @Test fun `selection is the target and only it is replaced`() {
        val ops = FakeEditorOps("hello wrold bye", selStart = 6, selEnd = 11)
        val bridge = EditorTextBridge(ops)
        val target = bridge.readTarget()
        assertEquals("wrold", target.text)
        assertTrue(target.isSelection)
        bridge.replace(target, "world")
        assertEquals("hello world bye", ops.text)
    }

    @Test fun `without selection the whole text around the cursor is the target`() {
        val ops = FakeEditorOps("привет как дила", selStart = 6)
        val bridge = EditorTextBridge(ops)
        val target = bridge.readTarget()
        assertEquals("привет как дила", target.text)
        assertFalse(target.isSelection)
        bridge.replace(target, "Привет, как дела?")
        assertEquals("Привет, как дела?", ops.text)
        assertEquals(ops.text.length, ops.selStart)
    }

    @Test fun `empty or blank field has nothing to edit`() {
        assertFails<AiException.NothingToEdit> { EditorTextBridge(FakeEditorOps("")).readTarget() }
        assertFails<AiException.NothingToEdit> { EditorTextBridge(FakeEditorOps("  \n")).readTarget() }
        assertFails<AiException.NothingToEdit> { EditorTextBridge(FakeEditorOps("abc").apply { responds = false }).readTarget() }
    }

    @Test fun `text longer than the window is refused`() {
        val long = "a".repeat(EditorTextBridge.WINDOW)
        assertFails<AiException.TextTooLong> { EditorTextBridge(FakeEditorOps(long)).readTarget() }
        assertFails<AiException.TextTooLong> { EditorTextBridge(FakeEditorOps(long, selStart = 0)).readTarget() }
    }

    @Test fun `text changed while waiting is not overwritten`() {
        val ops = FakeEditorOps("first draft")
        val bridge = EditorTextBridge(ops)
        val target = bridge.readTarget()
        ops.type(" and more")
        assertFails<AiException.EditorChanged> { bridge.replace(target, "First draft.") }
        assertEquals("first draft and more", ops.text)
    }

    @Test fun `text added in front while waiting is not overwritten`() {
        val ops = FakeEditorOps("draft")
        val bridge = EditorTextBridge(ops)
        val target = bridge.readTarget()
        ops.text = "new draft"
        ops.selStart = ops.text.length
        ops.selEnd = ops.selStart
        assertFails<AiException.EditorChanged> { bridge.replace(target, "Draft.") }
        assertEquals("new draft", ops.text)
    }

    @Test fun `undo restores the original text`() {
        val ops = FakeEditorOps("привет как дила")
        val bridge = EditorTextBridge(ops)
        bridge.replace(bridge.readTarget(), "Привет, как дела?")
        assertTrue(bridge.canUndo())
        assertTrue(bridge.undo())
        assertEquals("привет как дила", ops.text)
        assertFalse(bridge.canUndo())
    }

    @Test fun `undo after the user typed more is refused and leaves the text alone`() {
        val ops = FakeEditorOps("helo")
        val bridge = EditorTextBridge(ops)
        bridge.replace(bridge.readTarget(), "Hello")
        ops.type("!")
        assertFalse(bridge.undo())
        assertEquals("Hello!", ops.text)
    }

    @Test fun `insert goes to the cursor and can be undone`() {
        val ops = FakeEditorOps("ab", selStart = 1)
        val bridge = EditorTextBridge(ops)
        bridge.insert("X")
        assertEquals("aXb", ops.text)
        assertTrue(bridge.undo())
        assertEquals("ab", ops.text)
    }

    @Test fun `send clears undo`() {
        val ops = FakeEditorOps("")
        val bridge = EditorTextBridge(ops)
        bridge.insert("hi")
        assertTrue(bridge.send())
        assertEquals(1, ops.sendCalls)
        assertFalse(bridge.canUndo())
    }

    @Test fun `auto send only where the field declares a send action`() {
        assertTrue(canAutoSend(EditorInfo.IME_ACTION_SEND))
        assertFalse(canAutoSend(EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION))
        assertFalse(canAutoSend(EditorInfo.IME_ACTION_DONE))
        assertFalse(canAutoSend(EditorInfo.IME_ACTION_NONE))
        assertFalse(canAutoSend(EditorInfo.IME_ACTION_UNSPECIFIED))
    }
}
