// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import java.nio.ByteBuffer
import java.nio.ByteOrder

object WavEncoder {
    private const val HEADER_SIZE = 44

    /** Wraps raw 16-bit mono PCM in a WAV container. */
    fun encode(pcm16: ByteArray, sampleRate: Int): ByteArray {
        val channels = 1
        val bytesPerSample = 2
        return ByteBuffer.allocate(HEADER_SIZE + pcm16.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(HEADER_SIZE - 8 + pcm16.size)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // size of the format chunk
            putShort(1) // PCM
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(sampleRate * channels * bytesPerSample)
            putShort((channels * bytesPerSample).toShort())
            putShort((bytesPerSample * 8).toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcm16.size)
            put(pcm16)
        }.array()
    }
}
