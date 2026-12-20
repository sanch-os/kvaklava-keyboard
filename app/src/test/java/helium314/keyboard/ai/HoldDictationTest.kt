// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.view.inputmethod.EditorInfo
import helium314.keyboard.ShadowInputMethodManager2
import helium314.keyboard.ShadowInputMethodService
import helium314.keyboard.ShadowLocaleManagerCompat
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.ShadowFacilitator2
import helium314.keyboard.latin.ShadowHandler
import helium314.keyboard.latin.ShadowKeyboardSwitcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class HoldDictationTest {
    private val field = FakeEditorOps("")
    private val speech = FakeSpeech()
    private var finished = 0
    private var failed = 0

    private fun hold(recognizer: FakeSpeech = speech) =
        HoldDictation.begin(recognizer, "ru-RU", LiveDictation(field), onFinished = { finished++ }, onFailed = { failed++ })

    @After fun letGo() = HoldDictation.cancel()

    @Test fun `words go into the field while the key is held`() {
        hold()
        speech.listener!!.onPartial("привет")
        assertEquals("Привет", field.text)
        assertTrue(HoldDictation.isRunning)
    }

    @Test fun `the last words are written when the recognizer finishes`() {
        hold()
        speech.listener!!.onFinal("привет как дела")
        assertEquals("Привет как дела", field.text)
        assertEquals(1, finished)
        assertFalse(HoldDictation.isRunning)
    }

    @Test fun `when the keyboard goes away the microphone is let go at once`() {
        hold()
        HoldDictation.cancel()
        assertTrue(speech.cancelled)
        assertFalse(HoldDictation.isRunning)
    }

    @Test fun `words that arrive after the keyboard went away are not written`() {
        hold()
        val late = speech.listener!!
        late.onPartial("привет")
        HoldDictation.cancel()
        late.onPartial("привет как дела")
        late.onFinal("привет как дела")
        assertEquals("Привет", field.text)
        assertEquals(0, finished)
    }

    @Test fun `an error that arrives after the keyboard went away is not shown`() {
        hold()
        val late = speech.listener!!
        HoldDictation.cancel()
        late.onError(AiException.Speech("the microphone was taken"))
        assertEquals(0, failed)
    }

    @Test fun `a hold that was cut off does not block the next one`() {
        hold()
        HoldDictation.cancel()
        val next = FakeSpeech()
        hold(next)
        next.listener!!.onPartial("снова")
        assertEquals("Снова", field.text)
    }
}

/** The keyboard itself ends the dictation, in the same two moments in which it closes the frog's screen. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [
    ShadowLocaleManagerCompat::class,
    ShadowInputMethodManager2::class,
    ShadowInputMethodService::class,
    ShadowKeyboardSwitcher::class,
    ShadowHandler::class,
    ShadowFacilitator2::class,
])
class HoldDictationKeyboardTest {
    private val latinIME = Robolectric.setupService(LatinIME::class.java)
    private val speech = FakeSpeech()

    private fun hold() = HoldDictation.begin(speech, "ru-RU", LiveDictation(FakeEditorOps("")), onFinished = {}, onFailed = {})

    @After fun letGo() = HoldDictation.cancel()

    @Test fun `hiding the keyboard ends a dictation that is still running`() {
        hold()
        latinIME.mHandler.onFinishInputView(true)
        assertTrue(speech.cancelled)
    }

    @Test fun `moving to another field ends it`() {
        hold()
        latinIME.mHandler.onStartInputView(EditorInfo(), false)
        assertTrue(speech.cancelled)
    }

    @Test fun `the same field starting over does not end it`() {
        // some apps restart the input after every change, also after the words the dictation has just written
        hold()
        latinIME.mHandler.onStartInputView(EditorInfo(), true)
        assertFalse(speech.cancelled)
    }
}
