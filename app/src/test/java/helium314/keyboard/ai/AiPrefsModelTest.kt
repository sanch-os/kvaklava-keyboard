// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class AiPrefsModelTest {
    @Test fun `goes round the recent models`() {
        val recent = listOf("a", "b", "c")
        assertEquals("b", AiPrefs.nextModel("a", recent))
        assertEquals("a", AiPrefs.nextModel("c", recent))
    }

    @Test fun `a model that is not among the recent ones still has a next`() =
        assertEquals("a", AiPrefs.nextModel("typed-by-hand", listOf("a", "b")))

    @Test fun `nothing to switch to with one model`() {
        assertNull(AiPrefs.nextModel("a", listOf("a")))
        assertNull(AiPrefs.nextModel("a", emptyList()))
    }

    @Test fun `the number next to the frog stays short`() {
        assertEquals("0", shortCount(0))
        assertEquals("950", shortCount(950))
        assertEquals("1.2k", shortCount(1234))
        assertEquals("12k", shortCount(12_345))
    }

    @Test fun `only providers that transcribe are offered for voice`() {
        assertEquals(listOf("OpenAI", "Groq"), AiPrefs.voicePresets.map { it.name })
    }

    @Test fun `a missing transcription address is said in words`() {
        assertTrue(asTranscriptionError(AiException.Server(404, "Not found")) is AiException.NoTranscription)
        assertTrue(asTranscriptionError(AiException.Server(405, "")) is AiException.NoTranscription)
    }

    @Test fun `a wrong model name and other failures stay what they are`() {
        assertTrue(asTranscriptionError(AiException.Server(404, "The model `x` does not exist")) is AiException.Server)
        assertTrue(asTranscriptionError(AiException.Server(500, "boom")) is AiException.Server)
        assertTrue(asTranscriptionError(AiException.Unauthorized()) is AiException.Unauthorized)
    }

    @Test fun `voice through a provider without transcription is known not to work`() {
        val anthropic = config("https://api.anthropic.com/v1/")
        assertTrue(AiPrefs.voiceCannotWork(anthropic))
        assertFalse(AiPrefs.voiceCannotWork(anthropic.copy(sttMode = SttMode.SYSTEM)))
        assertFalse(AiPrefs.voiceCannotWork(anthropic.copy(sttBaseUrl = "https://api.groq.com/openai/v1")))
        assertFalse(AiPrefs.voiceCannotWork(config("https://api.openai.com/v1")))
    }

    @Test fun `a known voice provider offers its speech models`() {
        assertEquals("whisper-1", AiPrefs.speechModelChoices(config("https://api.openai.com/v1")).first())
        val groqVoice = config("https://api.anthropic.com/v1").copy(sttBaseUrl = "https://api.groq.com/openai/v1/")
        assertEquals(listOf("whisper-large-v3-turbo", "whisper-large-v3"), AiPrefs.speechModelChoices(groqVoice))
        assertTrue(AiPrefs.speechModelChoices(config("http://localhost:11434/v1")).isEmpty())
    }

    @Test fun `a speech model left over from another provider is not sent`() {
        val groq = config("https://api.groq.com/openai/v1") // the helper leaves "whisper-1" in it
        assertEquals("whisper-large-v3-turbo", AiPrefs.speechModel(groq))
        assertEquals("whisper-large-v3", AiPrefs.speechModel(groq.copy(sttModel = "whisper-large-v3")))
        // an unknown address keeps whatever was typed
        assertEquals("my-model", AiPrefs.speechModel(config("http://localhost:11434/v1").copy(sttModel = "my-model")))
    }

    @Test fun `a stale settings window does not undo a change made elsewhere`() {
        val opened = config("https://api.anthropic.com/v1")                  // what an old window still holds
        val stored = opened.copy(sttMode = SttMode.DEVICE, model = "newer")   // changed meanwhile in another window
        val saved = stored.withChanges(before = opened, after = opened.copy(autoSend = true))
        assertEquals(SttMode.DEVICE, saved.sttMode)
        assertEquals("newer", saved.model)
        assertTrue(saved.autoSend)
    }

    @Test fun `what the screen changed wins over what is stored`() {
        val opened = config("https://api.openai.com/v1")
        val stored = opened.copy(sttMode = SttMode.DEVICE)
        assertEquals(SttMode.SYSTEM, stored.withChanges(opened, opened.copy(sttMode = SttMode.SYSTEM)).sttMode)
    }

    private fun config(baseUrl: String) = AiConfig(baseUrl = baseUrl, apiKey = "k", model = "m", sttMode = SttMode.API,
        sttModel = "whisper-1", targetLanguage = "English", autoSend = false)
}
