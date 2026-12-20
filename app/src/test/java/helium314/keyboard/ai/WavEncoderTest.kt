// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavEncoderTest {
    @Test fun `header describes 16 bit mono pcm`() {
        val pcm = byteArrayOf(1, 2, 3, 4)
        val wav = WavEncoder.encode(pcm, 16_000)
        val header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(48, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals(40, header.getInt(4))
        assertEquals("WAVEfmt ", String(wav, 8, 8, Charsets.US_ASCII))
        assertEquals(1, header.getShort(20).toInt())
        assertEquals(1, header.getShort(22).toInt())
        assertEquals(16_000, header.getInt(24))
        assertEquals(32_000, header.getInt(28))
        assertEquals(2, header.getShort(32).toInt())
        assertEquals(16, header.getShort(34).toInt())
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
        assertEquals(4, header.getInt(40))
        assertArrayEquals(pcm, wav.copyOfRange(44, 48))
    }
}

class LoudnessTest {
    @org.junit.Test fun silenceIsZero() {
        org.junit.Assert.assertEquals(0f, loudnessOf(ShortArray(160), 160))
        org.junit.Assert.assertEquals(0f, loudnessOf(ShortArray(0), 0))
    }

    @org.junit.Test fun loudSpeechIsOne() {
        org.junit.Assert.assertEquals(1f, loudnessOf(ShortArray(160) { 20000 }, 160))
    }

    @org.junit.Test fun quietSpeechIsInBetween() {
        val level = loudnessOf(ShortArray(160) { 1000 }, 160) // about -30 dB
        org.junit.Assert.assertEquals(0.5f, level, 0.03f)
    }

    @org.junit.Test fun bytesAndSamplesAgree() {
        val samples = ShortArray(4) { (it * 3000 - 4000).toShort() }
        val bytes = ByteArray(8) { i -> (samples[i / 2].toInt() shr (8 * (i % 2))).toByte() }
        org.junit.Assert.assertEquals(loudnessOf(samples, 4), loudnessOfPcm16(bytes, 8), 0.0001f)
    }
}
