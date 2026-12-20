// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinuousTranscriptTest {

    @Test fun `pieces are joined with single spaces`() {
        val t = ContinuousTranscript(now = 0)
        t.add(" привет ", 1_000)
        t.add("", 2_000)
        t.add("как дела", 3_000)
        assertEquals("привет как дела", t.text)
        assertEquals("привет как дела что", t.withPartial("что"))
    }

    @Test fun `a pause keeps listening`() {
        val t = ContinuousTranscript(now = 0)
        t.add("привет", 5_000)
        assertTrue(t.shouldContinue(stopping = false, now = 20_000))
    }

    @Test fun `thirty seconds of silence ends the recording`() {
        val t = ContinuousTranscript(now = 0)
        t.add("привет", 5_000)
        assertFalse(t.shouldContinue(stopping = false, now = 35_000))
    }

    @Test fun `speech resets the silence clock`() {
        val t = ContinuousTranscript(now = 0)
        t.heardSpeech(25_000)
        assertTrue(t.shouldContinue(stopping = false, now = 50_000))
    }

    @Test fun `the user finishing stops at once`() {
        assertFalse(ContinuousTranscript(now = 0).shouldContinue(stopping = true, now = 1))
    }

    @Test fun `before the first word the frog waits the long limit`() {
        assertEquals(30_000L, silenceLimitMs(pauseSeconds = 5, heardSpeech = false))
        val transcript = ContinuousTranscript(pauseSeconds = 5, now = 0)
        assertTrue(transcript.shouldContinue(stopping = false, now = 20_000))
    }

    @Test fun `after speech the chosen pause ends the recording`() {
        assertEquals(5_000L, silenceLimitMs(pauseSeconds = 5, heardSpeech = true))
        val transcript = ContinuousTranscript(pauseSeconds = 5, now = 0)
        transcript.add("hello", now = 1_000)
        assertTrue(transcript.shouldContinue(stopping = false, now = 5_500))
        assertFalse(transcript.shouldContinue(stopping = false, now = 6_100))
    }

    @Test fun `button only keeps the long limit`() =
        assertEquals(30_000L, silenceLimitMs(pauseSeconds = 0, heardSpeech = true))
}
