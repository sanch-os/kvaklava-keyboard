// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveDictationTest {
    private class Field(var text: String) : EditorOps {
        override fun textBeforeCursor(max: Int): String = text.takeLast(max)
        override fun textAfterCursor(max: Int): String = ""
        override fun selectedText(): String? = null
        override fun deleteSurrounding(before: Int, after: Int) { text = text.dropLast(before) }
        override fun commit(text: String) { this.text += text }
        override fun performSend(): Boolean = false
        override fun batch(block: () -> Unit) = block()
    }

    @Test fun `words grow in an empty field and start with a capital`() {
        val field = Field("")
        val live = LiveDictation(field)
        live.show("привет")
        live.show("привет как")
        live.show("привет как дела")
        assertEquals("Привет как дела", field.text)
    }

    @Test fun `a corrected word replaces the earlier guess`() {
        val field = Field("")
        val live = LiveDictation(field)
        live.show("привет кот")
        live.show("привет как дела")
        assertEquals("Привет как дела", field.text)
    }

    @Test fun `continues a sentence with a space and no capital`() {
        val field = Field("Я думаю")
        LiveDictation(field).show("что да")
        assertEquals("Я думаю что да", field.text)
    }

    @Test fun `a new sentence after a full stop gets a capital`() {
        val field = Field("Да. ")
        LiveDictation(field).show("хорошо")
        assertEquals("Да. Хорошо", field.text)
    }

    @Test fun `stops touching the field once the user typed something`() {
        val field = Field("")
        val live = LiveDictation(field)
        live.show("привет")
        field.text += "!"
        live.show("привет как дела")
        assertEquals("Привет!", field.text)
    }

    @Test fun `silence changes nothing`() {
        val field = Field("abc")
        LiveDictation(field).show("  ")
        assertEquals("abc", field.text)
    }

    @Test fun `punctuated words replace the dictated ones`() {
        val field = Field("Я думаю")
        val live = LiveDictation(field)
        live.show("что да ты прав")
        assertEquals("что да ты прав", live.spoken)
        live.replaceSpoken("Что да, ты прав.")
        assertEquals("Я думаю что да, ты прав.", field.text)
    }

    @Test fun `punctuation does not touch a field the user has changed`() {
        val field = Field("")
        val live = LiveDictation(field)
        live.show("привет как дела")
        field.text += " ок"
        live.replaceSpoken("Привет, как дела?")
        assertEquals("Привет как дела ок", field.text)
    }

    @Test fun holdOverEmptyFieldDictates() {
        assertEquals(HoldAction.DICTATE, holdAction(fieldHasText = false, canRequest = true))
        assertEquals(HoldAction.DICTATE, holdAction(fieldHasText = false, canRequest = false))
    }

    @Test fun holdOverTextIsARequest() {
        assertEquals(HoldAction.REQUEST, holdAction(fieldHasText = true, canRequest = true))
    }

    @Test fun holdOverTextWithoutAKeyStillDictates() {
        assertEquals(HoldAction.DICTATE, holdAction(fieldHasText = true, canRequest = false))
    }
}
