// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import helium314.keyboard.ai.PhraseSegmenter.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhraseSegmenterTest {
    private val rate = 16_000
    private val segmenter = PhraseSegmenter(rate, gapMs = 1000, maxPhraseMs = 5000)

    /** 100 ms of a constant tone at [amplitude]. */
    private fun chunk(amplitude: Int): ByteArray {
        val samples = rate / 10
        return ByteArray(samples * 2).also {
            for (i in 0 until samples) {
                it[2 * i] = (amplitude and 0xff).toByte()
                it[2 * i + 1] = (amplitude shr 8).toByte()
            }
        }
    }

    private fun feed(amplitude: Int, chunks: Int): List<Event> =
        (1..chunks).map { chunk(amplitude).let { c -> segmenter.feed(c, c.size) } }

    @Test fun `silence alone never ends a phrase`() {
        assertTrue(feed(20, 100).all { it == Event.NONE })
        assertFalse(segmenter.phraseHasSpeech)
    }

    @Test fun `a pause after speech ends the phrase`() {
        feed(5000, 10)
        assertTrue(segmenter.phraseHasSpeech)
        val events = feed(20, 12)
        assertEquals(Event.PHRASE_END, events[9]) // 1000 ms of quiet
        assertEquals(Event.NONE, events[8])
    }

    @Test fun `a short breath between words does not cut the phrase`() {
        feed(5000, 10)
        assertTrue(feed(20, 5).all { it == Event.NONE })
        assertTrue(feed(5000, 10).all { it == Event.NONE })
    }

    @Test fun `a phrase that never pauses is cut at the maximum length`() {
        val events = feed(5000, 60)
        assertEquals(Event.PHRASE_END, events[49])
    }

    // the subscription's server takes pieces of up to 90 seconds and 4 MiB; nothing needs cutting for it
    @Test fun `with the usual settings speech without a pause is cut long before the 90th second`() {
        val usual = PhraseSegmenter(rate)
        val chunk = chunk(5000)
        val cutAt = (1..900).first { usual.feed(chunk, chunk.size) == Event.PHRASE_END }
        assertEquals(250, cutAt) // 25 seconds
        assertTrue(cutAt * chunk.size + 44 < 4 * 1024 * 1024)
    }

    @Test fun `the next phrase starts empty but quiet time keeps counting from the last speech`() {
        feed(5000, 10)
        feed(20, 10)
        segmenter.startNextPhrase()
        assertFalse(segmenter.phraseHasSpeech)
        assertEquals(1000.0, segmenter.quietMs, 1.0)
        feed(20, 20)
        assertEquals(3000.0, segmenter.quietMs, 1.0)
        feed(5000, 1)
        assertEquals(0.0, segmenter.quietMs, 0.0)
    }

    @Test fun `speech from the very first moment is heard`() {
        feed(5000, 1)
        assertTrue(segmenter.phraseHasSpeech)
    }

    @Test fun `a noisy room is not mistaken for speech`() {
        // steady hum at 600 is above the fixed floor, but the speaker is several times louder
        feed(600, 20)
        assertFalse(segmenter.phraseHasSpeech)
        feed(5000, 5)
        assertTrue(segmenter.phraseHasSpeech)
    }
}
