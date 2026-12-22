// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelSceneTest {
    // the recognizer sends the words heard so far several times a second; the frog must not start over each time
    @Test fun `more heard words are the same scene, a new state is a new one`() {
        assertEquals(AiUiState.Listening(VoiceMode.EDIT, "").scene(), AiUiState.Listening(VoiceMode.EDIT, "переведи").scene())
        assertNotEquals(AiUiState.Working(WorkLabel.TRANSCRIBING).scene(), AiUiState.Working(WorkLabel.THINKING).scene())
        assertEquals(AiUiState.Failed(AiException.Network(IOException())).scene(),
            AiUiState.Failed(AiException.Network(IOException())).scene())
        assertNotEquals(AiUiState.Failed(AiException.Network(IOException())).scene(),
            AiUiState.Failed(AiException.NoSpeech()).scene())
    }

    // the screen can be taller than the keys, and the keyboard grows with it; it must not bob with every new word
    @Test fun `the screen grows when it must and does not shrink back while it is open`() {
        assertEquals(340, heldHeight(needed = 300, held = 340, offered = 1000, exact = false))
        assertEquals(360, heldHeight(needed = 360, held = 340, offered = 1000, exact = false))
        // never past the room it is offered
        assertEquals(320, heldHeight(needed = 300, held = 340, offered = 320, exact = false))
        // a height it is given exactly is taken as it is
        assertEquals(300, heldHeight(needed = 300, held = 340, offered = 300, exact = true))
    }

    // the model list can take most of the screen; once the frog is back, the keyboard must not stay that tall
    @Test fun `after the model list the frog screen goes back to its own height`() {
        val hold = HeightHold()
        assertEquals(900, hold.measure(width = 1080, needed = 900, offered = 2000, exact = false))
        hold.release()
        assertEquals(300, hold.measure(width = 1080, needed = 300, offered = 2000, exact = false))
        // and without a release it holds, as before
        assertEquals(300, hold.measure(width = 1080, needed = 280, offered = 2000, exact = false))
    }

    @Test fun `a turned phone starts the height afresh`() {
        val hold = HeightHold()
        hold.measure(width = 1080, needed = 500, offered = 2000, exact = false)
        assertEquals(300, hold.measure(width = 2400, needed = 300, offered = 1000, exact = false))
    }

    // an error ends with what to do, so it is shown whole; words still being heard keep to three lines
    @Test fun `an error or a result may take six lines, words being heard three`() {
        assertEquals(6, statusLines(AiUiState.Failed(AiException.NoSpeech())))
        assertEquals(6, statusLines(AiUiState.Working(WorkLabel.THINKING)))
        assertEquals(3, statusLines(AiUiState.Listening(VoiceMode.INPUT, "привет")))
    }

    // a long dictation must keep showing the newest words, not freeze on the first three lines
    @Test fun `a long dictation shows its newest words`() {
        assertEquals("короткая фраза", heardTail("короткая фраза", max = 40))
        val heard = (1..60).joinToString(" ") { "слово$it" }
        val shown = heardTail(heard, max = 40)
        assertTrue(shown, shown.length <= 40)
        assertTrue(shown, shown.startsWith("…"))
        assertTrue(shown, shown.endsWith("слово60"))
        // cut at a word, never in the middle of one
        assertTrue(shown, shown.removePrefix("…").split(' ').all { it in heard.split(' ') })
    }

    // "Remove animations" means a still frame: the mouth does not flap while the model works
    @Test fun `the frog croaks while it works only with animations on`() {
        assertTrue(croaksWhileWorking(animations = true))
        assertFalse(croaksWhileWorking(animations = false))
    }
}
